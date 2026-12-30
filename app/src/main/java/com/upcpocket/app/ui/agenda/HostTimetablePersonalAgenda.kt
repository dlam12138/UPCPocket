package com.upcpocket.app.ui.agenda

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.ui.components.CampusSheetOrigin
import com.upcpocket.app.timetable.TimetableAgendaEntry
import com.upcpocket.app.timetable.TimetableAgendaState
import com.upcpocket.app.timetable.TimetableAgendaWindow
import com.upcpocket.app.timetable.TimetablePersonalAgenda
import com.upcpocket.app.todo.PersonalSchedule
import com.upcpocket.app.todo.PersonalScheduleStore
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * 把待办插件的本机日程存储适配成课表模块的最小只读视图。
 *
 * 只做窗口订阅与新建/编辑转发；课表模块不感知待办数据库、Room 或学校账号。
 * 读取中、读取失败与真正空列表分别保留，不把失败折叠成空结果。
 */
@Composable
fun rememberTimetablePersonalAgenda(
    store: PersonalScheduleStore?,
    openCreate: (LocalDate) -> Unit,
    openEdit: (String) -> Unit,
): TimetablePersonalAgenda? = rememberTimetablePersonalAgenda(
    store = store,
    openCreate = openCreate,
    openEdit = openEdit,
    openCreateWithOrigin = { date, _ -> openCreate(date) },
    openEditWithOrigin = { id, _ -> openEdit(id) },
)

@Composable
fun rememberTimetablePersonalAgenda(
    store: PersonalScheduleStore?,
    openCreate: (LocalDate) -> Unit,
    openEdit: (String) -> Unit,
    openCreateWithOrigin: (LocalDate, CampusSheetOrigin?) -> Unit,
    openEditWithOrigin: (String, CampusSheetOrigin?) -> Unit,
    openCreateScheduleWithOrigin: ((LocalDate, CampusSheetOrigin?) -> Unit)? = null,
    openCreateTodoWithOrigin: ((LocalDate, CampusSheetOrigin?) -> Unit)? = null,
    openCreateHomeworkWithOrigin: ((LocalDate, CampusSheetOrigin?) -> Unit)? = null,
): TimetablePersonalAgenda? {
    if (store == null) return null
    val latestCreate by rememberUpdatedState(openCreate)
    val latestEdit by rememberUpdatedState(openEdit)
    val latestCreateWithOrigin by rememberUpdatedState(openCreateWithOrigin)
    val latestEditWithOrigin by rememberUpdatedState(openEditWithOrigin)
    val latestCreateSchedule by rememberUpdatedState(openCreateScheduleWithOrigin)
    val latestCreateTodo by rememberUpdatedState(openCreateTodoWithOrigin)
    val latestCreateHomework by rememberUpdatedState(openCreateHomeworkWithOrigin)
    val unifiedEnabled = openCreateScheduleWithOrigin != null && openCreateTodoWithOrigin != null
    val homeworkEnabled = openCreateHomeworkWithOrigin != null
    return remember(store, unifiedEnabled, homeworkEnabled) {
        val cachedReady = ConcurrentHashMap<TimetableAgendaWindow, TimetableAgendaState.Ready>()
        object : TimetablePersonalAgenda {
            override fun cachedWindowState(window: TimetableAgendaWindow): TimetableAgendaState? =
                cachedReady[window]

            @Composable
            override fun windowState(window: TimetableAgendaWindow): TimetableAgendaState {
                val cached = cachedReady[window]
                val stateFlow: Flow<TimetableAgendaState> = remember(store, window) {
                    val initial = cachedReady[window]
                    store.observeWindow(window.fromInclusive, window.untilExclusive)
                        .map<List<PersonalSchedule>, TimetableAgendaState> { schedules ->
                            TimetableAgendaState.Ready(
                                schedules.map(PersonalSchedule::toAgendaEntry),
                            ).also { ready ->
                                cachedReady[window] = ready
                            }
                        }
                        .let { flow ->
                            if (initial == null) {
                                flow.onStart { emit(TimetableAgendaState.Loading) }
                            } else {
                                flow
                            }
                        }
                        .catch { error ->
                            if (error is CancellationException) throw error
                            cachedReady.remove(window)
                            emit(TimetableAgendaState.Failed)
                        }
                        .distinctUntilChanged()
                }
                val state by stateFlow.collectAsStateWithLifecycle(
                    initialValue = cached ?: TimetableAgendaState.Loading,
                )
                return state
            }

            override fun openCreate(date: LocalDate) = latestCreate(date)

            override fun openEdit(id: String) = latestEdit(id)

            override fun openCreate(date: LocalDate, origin: CampusSheetOrigin?) =
                latestCreateWithOrigin(date, origin)

            override fun openEdit(id: String, origin: CampusSheetOrigin?) =
                latestEditWithOrigin(id, origin)

            override val supportsUnifiedCreate: Boolean get() = unifiedEnabled

            override val supportsHomeworkCreate: Boolean get() = homeworkEnabled

            override fun openCreateSchedule(date: LocalDate, origin: CampusSheetOrigin?) {
                val handler = latestCreateSchedule
                if (handler != null) handler(date, origin) else latestCreateWithOrigin(date, origin)
            }

            override fun openCreateTodo(date: LocalDate, origin: CampusSheetOrigin?) {
                val handler = latestCreateTodo
                if (handler != null) handler(date, origin) else latestCreateWithOrigin(date, origin)
            }

            override fun openCreateHomework(date: LocalDate, origin: CampusSheetOrigin?) {
                latestCreateHomework?.invoke(date, origin)
            }
        }
    }
}

private fun PersonalSchedule.toAgendaEntry(): TimetableAgendaEntry = TimetableAgendaEntry(
    id = id,
    title = title,
    startAt = startAt,
    endAt = endAt,
    location = location,
)
