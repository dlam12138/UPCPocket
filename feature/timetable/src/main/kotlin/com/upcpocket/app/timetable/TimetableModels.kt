package com.upcpocket.app.timetable

import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

val TIMETABLE_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

object LocalDateIsoSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("LocalDateIso", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: LocalDate) {
        encoder.encodeString(value.format(DateTimeFormatter.ISO_LOCAL_DATE))
    }

    override fun deserialize(decoder: Decoder): LocalDate =
        LocalDate.parse(decoder.decodeString(), DateTimeFormatter.ISO_LOCAL_DATE)
}

@Serializable
data class TimetableTerm(
    val year: String,
    val term: String,
    @Serializable(with = LocalDateIsoSerializer::class) val startDay: LocalDate,
    val totalWeeks: Int,
    val id: String? = null,
    val label: String,
) {
    init {
        require(year.isNotBlank() && term.isNotBlank()) { "学期标识为空" }
        require(totalWeeks in 1..30) { "教学周数超出 1–30" }
        require(label.isNotBlank()) { "学期标签为空" }
    }
}

@Serializable
data class TimetableIndex(
    val terms: List<TimetableTerm>,
    val currentYear: String? = null,
    val currentTerm: String? = null,
    val currentWeek: Int? = null,
    val currentWeekdays: List<@Serializable(with = LocalDateIsoSerializer::class) LocalDate>? = null,
    val currentWeekday: Int? = null,
    val compatibility: List<TimetableCompatibility> = emptyList(),
) {
    fun find(year: String, term: String): TimetableTerm? =
        terms.firstOrNull { it.year == year && it.term == term }

    fun current(): TimetableTerm? {
        val year = currentYear ?: return null
        val term = currentTerm ?: return null
        return find(year, term)
    }
}

/**
 * 一段连续节次的课程。
 *
 * 源协议对非连续节次会拆成多条会议，但 [sourcePeriods] 保留完整的原始
 * 节次列表；单双周只保留源 `weeks`/`weekType`，不另做推断。
 */
@Serializable
data class TimetableMeeting(
    val courseName: String,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val periods: List<Int>,
    val sourcePeriods: List<Int>,
    val weeks: List<Int>,
    val weekLabel: String,
    val teacher: String? = null,
    val location: String? = null,
    val courseId: String? = null,
    val weekType: String? = null,
    val order: Int? = null,
    val totalLength: Int? = null,
    val lessons: String? = null,
    val courseTime: String? = null,
    val sectionsSource: String,
    val credit: String? = null,
    val courseType: String? = null,
    val courseHour: String? = null,
    val examType: String? = null,
    @Serializable(with = LocalDateIsoSerializer::class) val date: LocalDate,
) {
    init {
        require(courseName.isNotBlank()) { "课程名不能为空" }
        require(weekday in 1..7) { "ISO weekday 必须在 1–7" }
        require(periods.isNotEmpty() && periods == (startPeriod..endPeriod).toList()) {
            "展示节次必须连续"
        }
        require(sourcePeriods.containsAll(periods)) { "原始节次必须包含展示节次" }
        require(periods.all { it in 1..14 }) { "节次超出 1–14" }
        require(weeks.isNotEmpty()) { "课程周次不能为空" }
        require(date.dayOfWeek.value == weekday) { "课程日期与 ISO weekday 不一致" }
    }

    val instanceId: String
        get() {
            val key = listOf(
                courseId.orEmpty(),
                courseName,
                date.toString(),
                "$startPeriod-$endPeriod",
                order?.toString().orEmpty(),
                teacher.orEmpty(),
                location.orEmpty(),
            ).joinToString("|")
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(16)
        }

    /** 仅用于详情：完整原始节次，不把拆分后的区间当成原始事实。 */
    fun sourcePeriodsLabel(): String = sourcePeriods.joinToString("、") { "第${it}节" }
}

data class TimetableMeetingSelection(
    val courseId: String?,
    val instanceId: String,
    val accountEpoch: Long,
)

internal fun TimetableMeeting.selection(accountEpoch: Long): TimetableMeetingSelection =
    TimetableMeetingSelection(
        courseId = courseId,
        instanceId = instanceId,
        accountEpoch = accountEpoch,
    )

internal fun resolveMeetingSelection(
    selection: TimetableMeetingSelection?,
    accountEpoch: Long,
    meetings: List<TimetableMeeting>,
): TimetableMeeting? {
    val selected = selection?.takeIf { it.accountEpoch == accountEpoch } ?: return null
    return meetings.firstOrNull {
        it.courseId == selected.courseId && it.instanceId == selected.instanceId
    }
}

/**
 * 已接受的源数据兼容差异。只记录规则，不保存课程字段值。
 *
 * 这些差异都不改变课程归属：日期与节次保留已缓存记录。
 */
@Serializable
enum class TimetableCompatibility {
    WEEKDAY_IGNORED,
    ORDER_IGNORED,
    TOTAL_LENGTH_IGNORED,
    CELL_START_IGNORED,
    INTEGRAL_FLOAT_ACCEPTED,
    DUPLICATE_PERIODS_DEDUPED,
    INDEX_TERM_SKIPPED,
    INDEX_CURRENT_IGNORED,
}

@Serializable
data class TimetableWeek(
    val term: TimetableTerm,
    val week: Int,
    val dates: List<@Serializable(with = LocalDateIsoSerializer::class) LocalDate>,
    val meetings: List<TimetableMeeting>,
    val fetchedAtEpochMillis: Long,
    val complete: Boolean = true,
    val compatibility: List<TimetableCompatibility> = emptyList(),
    val credentialGeneration: Long? = null,
) {
    init {
        require(week in 1..term.totalWeeks) { "教学周超出学期范围" }
        require(dates.size == 7) { "教学周必须恰好 7 天" }
        require(dates.zipWithNext().all { (a, b) -> a.plusDays(1) == b }) { "教学周日期不连续" }
        require(meetings.all { it.weeks.contains(week) }) {
            "课程周次不包含当前教学周"
        }
    }

    val isEmpty: Boolean get() = complete && meetings.isEmpty()
}

/** UI 需要区分的真实状态；不能把未查询或失败显示成空课表。 */
enum class TimetableConnection {
    LOADING,
    NOT_CONFIGURED,
    BLOCKED_BY_CLEANUP,
    IDLE,
    CONNECTING,
    CONNECTED,
    INTERACTION_REQUIRED,
    AUTH_FAILED,
    NETWORK_UNAVAILABLE,
    PROTOCOL_ERROR,
    SESSION_EXPIRED,
    DEGRADED_CACHE,
}

enum class TimetableWeekState {
    NOT_QUERIED,
    LOADING,
    READY,
    EMPTY,
    CACHED,
    ERROR,
}

/** 首页今日课程的本机缓存状态，与课表页当前查看的周互不依赖。 */
enum class TimetableTodayState {
    ACCOUNT_RESTORING,
    ACCOUNT_REQUIRED,
    ACCOUNT_BLOCKED,
    READING_CACHE,
    NOT_SYNCED,
    OUTSIDE_TERM,
    READY,
    EMPTY,
    READ_ERROR,
}

/** 首页今日课程状态独立于周查询，避免只读缓存恢复触发宿主的周组件观察器。 */
data class TimetableTodayUiState(
    val accountEpoch: Long = 0,
    val accountSavedUnverified: Boolean = false,
    val accountBlocked: Boolean = true,
    val today: LocalDate? = null,
    val todayMeetings: List<TimetableMeeting> = emptyList(),
    val todayCourseColorSlots: Map<String, Int> = emptyMap(),
    val todayState: TimetableTodayState = TimetableTodayState.ACCOUNT_RESTORING,
    val todayMessage: String? = "正在恢复学校账号。",
    val todayLoaded: Boolean = false,
    val todayFetchedAtEpochMillis: Long? = null,
)

/** 首页七日缓存中单个日期的真实状态；课程只来自完整成功并覆盖该日的缓存周。 */
enum class TimetableHomeDayStatus {
    ACCOUNT_RESTORING,
    ACCOUNT_REQUIRED,
    ACCOUNT_BLOCKED,
    READING_CACHE,
    NOT_SYNCED,
    OUTSIDE_TERM,
    READY,
    EMPTY,
    READ_ERROR,
}

data class TimetableHomeDayState(
    val date: LocalDate,
    val status: TimetableHomeDayStatus,
    val meetings: List<TimetableMeeting> = emptyList(),
    val fetchedAtEpochMillis: Long? = null,
    val courseColorSlots: Map<String, Int> = emptyMap(),
) {
    init {
        val officialMeetings = meetings.filterNot { it.isCustom }
        val customMeetings = meetings.filter { it.isCustom }
        require(officialMeetings.isEmpty() || status == TimetableHomeDayStatus.READY) {
            "未确认有课的日期不能携带官方课程"
        }
        require(status != TimetableHomeDayStatus.READY || meetings.isNotEmpty()) {
            "已确认有课的日期必须携带课程"
        }
        require((status == TimetableHomeDayStatus.READY || status == TimetableHomeDayStatus.EMPTY) ==
            (fetchedAtEpochMillis != null)
        ) { "只有完整成功缓存日期才有查询时间" }
        require(
            status !in setOf(
                TimetableHomeDayStatus.ACCOUNT_RESTORING,
                TimetableHomeDayStatus.ACCOUNT_BLOCKED,
                TimetableHomeDayStatus.READING_CACHE,
            ) || customMeetings.isEmpty(),
        ) { "账号恢复/清理/读取中不能携带自建课程" }
        require(meetings.all { it.date == date }) { "课程日期与首页日期不一致" }
    }
}

/** 首页连续的上海周一至周日窗口；不包含课表页的教学周选择状态。 */
data class TimetableHomeWeekSnapshot(
    val anchorDate: LocalDate,
    val accountEpoch: Long,
    val days: List<TimetableHomeDayState>,
    /** 仅服务从当前账号绑定读取的缓存快照；无账号状态没有缓存所有权。 */
    internal val cacheReadGeneration: Long? = null,
    /** 与服务缓存代次一致，用于缓存写入后立刻从 UI 撤下过期内容。 */
    internal val cacheRevision: Long? = null,
) {
    val weekStart: LocalDate get() = timetableHomeWeekStart(anchorDate)
    internal val isAccountBoundCacheRead: Boolean get() = cacheReadGeneration != null

    init {
        require(days.size == 7) { "首页缓存窗口必须恰好包含七天" }
        require(anchorDate in weekStart..weekStart.plusDays(6))
        require(days.withIndex().all { (index, day) ->
            day.date == weekStart.plusDays(index.toLong())
        }) { "首页日期必须按上海日期连续排列" }
        if (cacheReadGeneration == null) {
            require(days.all {
                it.status in setOf(
                    TimetableHomeDayStatus.ACCOUNT_RESTORING,
                    TimetableHomeDayStatus.ACCOUNT_REQUIRED,
                    TimetableHomeDayStatus.ACCOUNT_BLOCKED,
                )
            }) { "未绑定账号的首页快照不能包含缓存读取结果" }
            require(days.all { it.status == days.first().status }) {
                "无账号的七日状态必须一致"
            }
        }
        require((cacheReadGeneration == null) == (cacheRevision == null)) {
            "首页缓存版本必须同时带有读取代次和缓存代次"
        }
    }

    fun day(date: LocalDate): TimetableHomeDayState? = days.firstOrNull { it.date == date }
}

internal fun isHomeWeekSnapshotUsable(
    snapshot: TimetableHomeWeekSnapshot,
    anchorDate: LocalDate,
    accountEpoch: Long,
    cacheRevision: Long,
    accountState: TimetableTodayState,
    isCurrentAccountSnapshot: (TimetableHomeWeekSnapshot) -> Boolean,
): Boolean {
    if (snapshot.anchorDate != anchorDate || snapshot.accountEpoch != accountEpoch) return false
    if (snapshot.isAccountBoundCacheRead) {
        return snapshot.cacheRevision == cacheRevision && isCurrentAccountSnapshot(snapshot)
    }
    return when (snapshot.days.first().status) {
        TimetableHomeDayStatus.ACCOUNT_RESTORING ->
            accountState == TimetableTodayState.ACCOUNT_RESTORING
        TimetableHomeDayStatus.ACCOUNT_REQUIRED ->
            accountState == TimetableTodayState.ACCOUNT_REQUIRED
        TimetableHomeDayStatus.ACCOUNT_BLOCKED ->
            accountState == TimetableTodayState.ACCOUNT_BLOCKED
        else -> false
    }
}

/**
 * 同账号、同上海日期在切回主界面重读或缓存刷新期间暂时保留已有快照，避免
 * 读取中撤回内容引起整张卡片塌陷与视觉抽搐；账号切换、阻塞或清理仍立即撤下。
 */
internal fun canRetainHomeWeekSnapshotDuringRefresh(
    snapshot: TimetableHomeWeekSnapshot,
    anchorDate: LocalDate,
    accountEpoch: Long,
    accountSavedUnverified: Boolean,
    accountBlocked: Boolean,
    accountState: TimetableTodayState,
): Boolean = snapshot.isAccountBoundCacheRead &&
    snapshot.anchorDate == anchorDate &&
    snapshot.accountEpoch == accountEpoch &&
    accountSavedUnverified &&
    !accountBlocked &&
    accountState != TimetableTodayState.ACCOUNT_RESTORING &&
    accountState != TimetableTodayState.ACCOUNT_REQUIRED &&
    accountState != TimetableTodayState.ACCOUNT_BLOCKED

internal fun timetableHomeWeekStart(anchorDate: LocalDate): LocalDate =
    anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

internal fun timetableHomeWeekDates(anchorDate: LocalDate): List<LocalDate> {
    val start = timetableHomeWeekStart(anchorDate)
    return (0L..6L).map(start::plusDays)
}

data class TimetableUiState(
    val accountStatusLabel: String = "",
    val accountEpoch: Long = 0,
    val maskedAccount: String? = null,
    val accountSavedUnverified: Boolean = false,
    val connection: TimetableConnection = TimetableConnection.LOADING,
    val terms: List<TimetableTerm> = emptyList(),
    val selectedYear: String? = null,
    val selectedTerm: String? = null,
    val selectedWeek: Int? = null,
    val weekDates: List<LocalDate> = emptyList(),
    val meetings: List<TimetableMeeting> = emptyList(),
    /** 由账号/学期配色注册表分配；key 是课程号或课程名。 */
    val courseColorSlots: Map<String, Int> = emptyMap(),
    val weekState: TimetableWeekState = TimetableWeekState.NOT_QUERIED,
    val weekFetchedAtEpochMillis: Long? = null,
    val message: String? = null,
    val interactionUrl: String? = null,
    val isBusy: Boolean = false,
    val canRetry: Boolean = false,
    val accountBlocked: Boolean = false,
    val builtInTerms: List<TimetableTerm> = emptyList(),
    val customCourses: List<CustomTimetableCourse> = emptyList(),
    val customConflicts: List<TimetableCourseConflict> = emptyList(),
    val hasCustomOnlyWeek: Boolean = false,
) {
    val availableTerms: List<TimetableTerm>
        get() = mergeTimetableTerms(terms, builtInTerms)

    val selectedTermOrNull: TimetableTerm?
        get() {
            val year = selectedYear ?: return null
            val term = selectedTerm ?: return null
            return availableTerms.firstOrNull { it.year == year && it.term == term }
        }

    val selectedWeekEmpty: Boolean
        get() = weekState == TimetableWeekState.EMPTY

    val hasWeekData: Boolean
        get() = weekState == TimetableWeekState.READY ||
            weekState == TimetableWeekState.EMPTY ||
            weekState == TimetableWeekState.CACHED
}
