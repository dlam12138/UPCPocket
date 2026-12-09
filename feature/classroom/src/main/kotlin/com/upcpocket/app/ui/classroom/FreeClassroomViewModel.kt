package com.upcpocket.app.ui.classroom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.upcpocket.app.data.classroom.AllFreeClassroomPreferredCampus
import com.upcpocket.app.data.classroom.ClassroomPeriodGroup
import com.upcpocket.app.data.classroom.ClassroomQueryMode
import com.upcpocket.app.data.classroom.FreeClassroomCampus
import com.upcpocket.app.data.classroom.FreeClassroomCampusStore
import com.upcpocket.app.data.classroom.FreeClassroomPreferredCampus
import com.upcpocket.app.data.classroom.FreeClassroomQuery
import com.upcpocket.app.data.classroom.FreeClassroomRepository
import com.upcpocket.app.data.classroom.FreeClassroomResult
import com.upcpocket.app.data.classroom.FreeClassroomRoom
import com.upcpocket.app.data.classroom.NoOpFreeClassroomCampusStore
import com.upcpocket.app.data.classroom.applyPeriodDrag
import com.upcpocket.app.data.classroom.matches
import com.upcpocket.app.data.classroom.periodRange
import com.upcpocket.app.data.classroom.toggleGroup
import com.upcpocket.app.data.classroom.togglePeriod
import com.upcpocket.app.platform.diagnostics.DiagnosticAction
import com.upcpocket.app.platform.diagnostics.DiagnosticModule
import com.upcpocket.app.platform.diagnostics.DiagnosticReason
import com.upcpocket.app.platform.diagnostics.DiagnosticResult
import com.upcpocket.app.platform.diagnostics.Diagnostics
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CLASSROOM_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

/**
 * 空闲教室页状态。
 *
 * 每次真正进入页面都从上海时区今天、上午和“全部教学楼”开始，只恢复常用校区或
 * 上次校区；读取完成后才发一次初始查询，不会先用默认校区查一遍再换校区。
 *
 * 设置里选了单一常用校区时，本次进入直接使用该校区，页内临时切换不写回共用偏好，
 * 也不覆盖本模块原有的“上次校区”记录；常用校区为“全部校区”时才沿用旧记录。
 *
 * 页面直选楼栋或节次会自动查询。同一查询键已有成功结果或正在查询时不重复发请求。
 * 未选节次时只展示本次进入后按校区取得的全部教室目录。页面没有后台轮询。
 *
 * “今天”固定按学校所在时区（Asia/Shanghai）计算，不跟随设备时区漂移。筛选变化会
 * 取消在途请求并递增代次；旧响应即使晚到也不能覆盖新筛选。
 */
internal class FreeClassroomViewModel(
    private val repository: FreeClassroomRepository,
    private val campusStore: FreeClassroomCampusStore = NoOpFreeClassroomCampusStore,
    private val preferredCampus: FreeClassroomPreferredCampus = AllFreeClassroomPreferredCampus,
    private val clock: Clock = Clock.system(CLASSROOM_ZONE),
    private val periodTapDebounceMs: Long = DEFAULT_PERIOD_TAP_DEBOUNCE_MS,
) : ViewModel() {

    var campus by mutableStateOf(FreeClassroomCampus.TANGDAOWAN)
        private set
    var date by mutableStateOf(LocalDate.now(clock))
        private set
    var building by mutableStateOf("全部")
        private set
    var periods by mutableStateOf(ClassroomPeriodGroup.MORNING.periods)
        private set
    var mode by mutableStateOf(ClassroomQueryMode.PRESET)
        private set

    var result by mutableStateOf<FreeClassroomResult?>(null)
        private set
    data class ClassroomDirectory(val buildings: List<String>, val rooms: List<FreeClassroomRoom>, val fetchedAt: java.time.Instant)

    private val directories = mutableStateMapOf<FreeClassroomCampus, ClassroomDirectory>()
    val directory: ClassroomDirectory? get() = directories[campus]
    val availableBuildings: List<String> get() = directory?.buildings ?: listOf("全部")
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    val isPublicUnavailable: Boolean get() = error == "公开版不提供在线教室查询"

    /**
     * 读取上次校区期间禁用筛选。
     *
     * 这样页面不会先用默认校区发请求，等本地校区恢复后又发一次。
     */
    var restoringCampus by mutableStateOf(true)
        private set

    /** 防止迟到的旧请求覆盖新请求；筛选变化会取消在途请求并递增代次。 */
    private var requestSeq = 0
    private var searchJob: Job? = null
    private var debounceJob: Job? = null
    private var activeQuery: FreeClassroomQuery? = null
    private var lastSuccessfulQuery: FreeClassroomQuery? = null

    /**
     * 本次进入由常用校区锁定的校区；null 表示“全部校区”，继续沿用上次校区记录。
     * 只在初始化时读取一次，离页重入会重新读取。
     */
    private var preferredCampusForVisit: FreeClassroomCampus? = null

    init {
        viewModelScope.launch {
            val preferred = try {
                preferredCampus.read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            preferredCampusForVisit = preferred
            val saved = if (preferred == null) {
                try {
                    campusStore.read()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            if (preferred != null) campus = preferred else if (saved != null) campus = saved
            restoringCampus = false
            autoSearch()
        }
    }

    fun today(): LocalDate = LocalDate.now(clock)

    fun currentQuery(): FreeClassroomQuery? {
        if (periods.isEmpty()) return null
        return FreeClassroomQuery(campus, date, building, periods)
    }

    /** 筛选一变，旧请求就不再属于当前页面；迟到结果不得写回。 */
    private fun invalidateInFlight() {
        if (searchJob != null) {
            Diagnostics.record(
                module = DiagnosticModule.CLASSROOM,
                action = DiagnosticAction.QUERY_CHANGED,
                result = DiagnosticResult.CANCELLED,
                reason = DiagnosticReason.FILTER_CHANGED,
            )
        }
        requestSeq++
        debounceJob?.cancel()
        debounceJob = null
        searchJob?.cancel()
        searchJob = null
        activeQuery = null
        loading = false
    }

    fun chooseCampus(value: FreeClassroomCampus) {
        if (restoringCampus || campus == value) return
        invalidateInFlight()
        campus = value
        building = "全部"
        error = null
        if (preferredCampusForVisit == null) persistCampus(value)
        if (mode == ClassroomQueryMode.PRESET || periods.isEmpty()) autoSearch()
    }

    fun chooseDate(value: LocalDate) {
        if (restoringCampus || date == value) return
        if (periods.isNotEmpty()) invalidateInFlight()
        date = value
        error = null
        if (mode == ClassroomQueryMode.PRESET) autoSearch()
    }

    fun moveDate(days: Long) = chooseDate(date.plusDays(days))

    fun chooseBuilding(value: String) {
        if (restoringCampus || building == value) return
        invalidateInFlight()
        building = value
        error = null
        // 教学楼选择保持手动查询；“查询全部”和底部查询按钮都走显式 search()。
    }

    /**
     * 主界面内联教学楼标签点选：切楼栋后直接按当前有效条件自动查询。
     */
    fun selectBuildingInline(value: String) {
        val normalized = value.takeIf(String::isNotBlank) ?: "全部"
        if (restoringCampus || building == normalized) return
        if (periods.isNotEmpty()) invalidateInFlight()
        building = normalized
        error = null
        if (mode == ClassroomQueryMode.PRESET) autoSearch()
    }

    /**
     * 主界面内联单点切换单节：保持连选时的防抖合并，短时间内连续点多节只发一次请求。
     */
    fun togglePeriodInline(period: Int) {
        if (restoringCampus) return
        val next = togglePeriod(periods, period)
        if (next == periods) return
        updateInlinePeriods(next)
        if (next.isEmpty()) autoSearch() else scheduleDebouncedAutoSearch()
    }

    /**
     * 主界面内联划选（支持批量加选与批量取消）：松手时是一次完整手势，
     * 结果非空立即去重查询，结果为空则保持未选状态供浏览全部教室目录。
     */
    fun commitPeriodDragInline(base: Set<Int>, anchor: Int, end: Int) {
        if (restoringCampus) return
        val next = applyPeriodDrag(base, anchor, end)
        if (next == periods && mode == ClassroomQueryMode.PRESET) {
            autoSearch()
            return
        }
        updateInlinePeriods(next)
        autoSearch()
    }

    /**
     * 主界面内联长按滑动连选：松手时是一次完整区间选择，立即触发去重查询。
     */
    fun selectPeriodRangeInline(anchor: Int, end: Int) {
        if (restoringCampus) return
        val next = periodRange(anchor, end)
        if (next == periods && mode == ClassroomQueryMode.PRESET) {
            autoSearch()
            return
        }
        updateInlinePeriods(next)
        autoSearch()
    }

    /** 清空所选节次。已有本校区目录时直接展示，否则加载目录。 */
    fun clearPeriodsInline() {
        if (restoringCampus || periods.isEmpty()) return
        updateInlinePeriods(emptySet())
        autoSearch()
    }

    private fun updateInlinePeriods(next: Set<Int>) {
        // 在途全楼栋查询已包含所需目录。清空选中节次时可继续等这份目录。
        val needsInFlightDirectory = next.isEmpty() && directory == null && activeQuery?.building == "全部"
        if (!needsInFlightDirectory) invalidateInFlight()
        mode = ClassroomQueryMode.PRESET
        periods = next
        error = null
    }

    /**
     * 原子应用详细筛选草稿。
     *
     * 楼栋选择和自选节次都只改变条件，不触发查询。楼栋单独变化保留当前模式；
     * 节次变化或用户明确确认自选节次时切入自选模式，即使集合恰好与当前预设相同。
     */
    fun applyFilters(
        buildingValue: String,
        periodValues: Set<Int>,
        customPeriodsExplicitlySelected: Boolean = false,
    ) {
        if (restoringCampus) return
        val normalizedPeriods = periodValues.filter { it in 1..13 }.toSet()
        val normalizedBuilding = buildingValue.takeIf(String::isNotBlank) ?: "全部"
        val buildingChanged = building != normalizedBuilding
        val periodsChanged = periods != normalizedPeriods
        val enterCustomMode = periodsChanged || customPeriodsExplicitlySelected
        if (!buildingChanged && !periodsChanged && (!enterCustomMode || mode == ClassroomQueryMode.CUSTOM)) return

        if (buildingChanged || periodsChanged) invalidateInFlight()
        building = normalizedBuilding
        periods = normalizedPeriods
        if (enterCustomMode) mode = ClassroomQueryMode.CUSTOM
        if (buildingChanged || periodsChanged) error = null
    }

    /**
     * 点击上午/下午/晚上等快捷组。
     *
     * 预设模式下按原有规则叠加/取消整组；自定义模式下点击快捷组表示切回预设，
     * 直接采用该组，随后恢复自动查询。
     */
    fun choosePreset(group: ClassroomPeriodGroup) {
        if (restoringCampus) return
        val next = if (mode == ClassroomQueryMode.CUSTOM) {
            group.periods
        } else {
            toggleGroup(periods, group)
        }
        updateInlinePeriods(next)
        autoSearch()
    }

    /** 自选节次只更新条件，不自动查询；切回预设后由 [choosePreset] 恢复自动查询。 */
    fun applyPeriods(value: Set<Int>) {
        if (restoringCampus) return
        invalidateInFlight()
        mode = ClassroomQueryMode.CUSTOM
        periods = value.filter { it in 1..13 }.toSet()
        error = null
    }

    /** 手动查询/重试始终按当前条件发一次请求，即使已有同一键的结果。 */
    fun search() {
        if (restoringCampus) return
        debounceJob?.cancel()
        debounceJob = null
        dispatch(currentQuery() ?: directoryQuery())
    }

    private fun scheduleDebouncedAutoSearch() {
        debounceJob?.cancel()
        if (periodTapDebounceMs <= 0L) {
            autoSearch()
            return
        }
        debounceJob = viewModelScope.launch {
            delay(periodTapDebounceMs)
            debounceJob = null
            autoSearch()
        }
    }

    /**
     * 自动查询：同一有效查询键正在请求或已有成功结果时不重复发请求。
     * 失败后没有成功结果，再次触发或被用户手动重试时会重新请求。
     */
    private fun autoSearch() {
        val query = currentQuery()
        if (query == null) {
            if (directory == null && activeQuery == null) {
                dispatch(directoryQuery())
            }
            return
        }
        if (query == activeQuery) return
        if (query == lastSuccessfulQuery && result?.query == query) return
        dispatch(query)
    }

    // 学校接口要求非空节次。目录使用其单独返回的 d.all，忽略所选节次的空闲交集。
    private fun directoryQuery() = FreeClassroomQuery(campus, date, periods = ClassroomPeriodGroup.MORNING.periods)

    private fun dispatch(query: FreeClassroomQuery) {
        // 允许新查询取代旧查询；旧 job 的结果不会写回。
        searchJob?.cancel()
        val id = ++requestSeq
        activeQuery = query
        val operationId = Diagnostics.newOperationId()
        val started = System.currentTimeMillis()
        Diagnostics.record(
            module = DiagnosticModule.CLASSROOM,
            action = DiagnosticAction.QUERY_START,
            result = DiagnosticResult.PENDING,
            operationId = operationId,
        )
        loading = true
        error = null
        searchJob = viewModelScope.launch {
            try {
                val fresh = repository.query(query)
                if (!fresh.matches(query)) {
                    throw IOException("学校返回结果与查询条件不一致，请稍后重试")
                }
                if (id == requestSeq) {
                    if (fresh.query.building == "全部") {
                        directories[fresh.query.campus] = ClassroomDirectory(fresh.buildings, fresh.rooms, fresh.fetchedAt)
                    }
                    if (currentQuery() == query) {
                        result = fresh
                        lastSuccessfulQuery = fresh.query
                    }
                    val duration = (System.currentTimeMillis() - started).coerceAtLeast(0)
                    Diagnostics.record(
                        module = DiagnosticModule.CLASSROOM,
                        action = DiagnosticAction.QUERY_COMPLETE,
                        result = DiagnosticResult.OK,
                        reason = if (fresh.rooms.isEmpty()) {
                            DiagnosticReason.EMPTY
                        } else {
                            null
                        },
                        durationMs = duration,
                        operationId = operationId,
                    )
                } else {
                    Diagnostics.record(
                        module = DiagnosticModule.CLASSROOM,
                        action = DiagnosticAction.STALE_RESULT,
                        result = DiagnosticResult.SKIPPED,
                        reason = DiagnosticReason.STALE,
                        operationId = operationId,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: UnknownHostException) {
                if (id == requestSeq) {
                    error = "无法连接学校服务，请检查网络后重试"
                    recordQueryFailure(
                        operationId,
                        started,
                        DiagnosticReason.NETWORK,
                        null,
                    )
                }
            } catch (_: SocketTimeoutException) {
                if (id == requestSeq) {
                    error = "学校服务响应超时，请稍后重试"
                    recordQueryFailure(
                        operationId,
                        started,
                        DiagnosticReason.NETWORK,
                        null,
                        DiagnosticResult.TIMEOUT,
                    )
                }
            } catch (_: SocketException) {
                if (id == requestSeq) {
                    error = "无法连接学校服务，请检查网络后重试"
                    recordQueryFailure(
                        operationId,
                        started,
                        DiagnosticReason.NETWORK,
                        null,
                    )
                }
            } catch (failed: IOException) {
                if (id == requestSeq) {
                    error = failed.classroomMessage()
                    recordQueryFailure(
                        operationId,
                        started,
                        failed.classroomReason(),
                        null,
                    )
                }
            } catch (failed: Exception) {
                if (id == requestSeq) {
                    error = "学校查询暂未完成，请稍后重试"
                    recordQueryFailure(
                        operationId,
                        started,
                        DiagnosticReason.UNKNOWN,
                        failed,
                    )
                }
            } finally {
                if (id == requestSeq) {
                    loading = false
                    searchJob = null
                    activeQuery = null
                }
            }
        }
    }

    /**
     * 校区写入使用 NonCancellable：用户选完立即返回时，页面销毁不应丢掉这次偏好。
     * 写入失败只影响下次默认校区，不影响本次查询。
     */
    private fun persistCampus(value: FreeClassroomCampus) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                runCatching { campusStore.write(value) }
            }
        }
    }

    private fun recordQueryFailure(
        operationId: String,
        started: Long,
        reason: DiagnosticReason,
        failure: Throwable?,
        result: DiagnosticResult = DiagnosticResult.FAIL,
    ) {
        val duration = (System.currentTimeMillis() - started).coerceAtLeast(0)
        if (failure == null) {
            Diagnostics.record(
                module = DiagnosticModule.CLASSROOM,
                action = DiagnosticAction.QUERY_FAIL,
                result = result,
                reason = reason,
                durationMs = duration,
                operationId = operationId,
            )
        } else {
            Diagnostics.recordException(
                module = DiagnosticModule.CLASSROOM,
                action = DiagnosticAction.QUERY_FAIL,
                result = result,
                reason = reason,
                failure = failure,
                durationMs = duration,
                operationId = operationId,
            )
        }
    }

    companion object {
        internal const val DEFAULT_PERIOD_TAP_DEBOUNCE_MS = 350L
    }
}

private fun IOException.classroomMessage(): String = when (message) {
    "该接口已闭源，公开版不提供在线教室查询。" -> "公开版不提供在线教室查询"
    "学校服务暂时不可用，请稍后重试" -> "学校服务暂时不可用，请稍后重试"
    "学校响应过大，请稍后重试" -> "学校响应过大，请稍后重试"
    "学校未返回有效查询结果，请稍后重试" -> "学校未返回有效结果，请稍后重试"
    "学校返回格式已变化，请稍后重试" -> "学校结果格式暂不可确认，请稍后重试"
    "学校返回结果与查询条件不一致，请稍后重试" -> "学校返回结果与查询条件不一致，请重试"
    "请选择教学楼" -> "请选择教学楼"
    "请选择 1–13 节中的至少一节" -> "请选择 1–13 节中的至少一节"
    else -> "学校结果暂不可确认，请稍后重试"
}

private fun IOException.classroomReason(): DiagnosticReason = when (message) {
    "学校服务暂时不可用，请稍后重试" -> DiagnosticReason.HTTP
    "学校响应过大，请稍后重试",
    "学校未返回有效查询结果，请稍后重试",
    "学校返回格式已变化，请稍后重试",
    "学校返回结果与查询条件不一致，请稍后重试" -> DiagnosticReason.SCHEMA
    else -> DiagnosticReason.SCHEMA
}
