package com.upcpocket.app.todo

import com.upcpocket.app.todo.data.TodoImportance
import com.upcpocket.app.todo.data.TodoMoveDirection
import com.upcpocket.app.todo.data.TodoOrderDao
import com.upcpocket.app.todo.data.TodoOrderStateEntity
import com.upcpocket.app.todo.data.TodoRepository
import com.upcpocket.app.todo.data.TodoSortMode
import com.upcpocket.app.todo.data.TodoTask
import com.upcpocket.app.todo.data.TodoTaskDao
import com.upcpocket.app.todo.data.TodoTaskEntity
import com.upcpocket.app.todo.data.TodoTaskOrderEntity
import com.upcpocket.app.todo.data.TodoWidgetSnapshotResult
import com.upcpocket.app.todo.reminder.TodoReminderAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Service 级副作用/并发回归。Room 由可控的 DAO 替代，Alarm/通知只记录调用，
 * 以便验证“旧 revision 完全无副作用”和“串行后最终状态符合当前持久状态”。
 */
class TodoServiceTest {

    @Test
    fun `stale complete snooze and alarm do not cancel the current revision`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt)
        assertTrue(harness.service.edit(task.id, "A2", reminderAt))
        val current = harness.repository.byId(task.id)!!
        assertEquals(2, current.revision)

        val scheduledBefore = harness.scheduler.scheduled[task.id]
        harness.notifier.active[task.id] = current.revision
        val cancelBefore = harness.scheduler.cancelCalls
        val notifierCancelBefore = harness.notifier.cancelCalls
        val postsBefore = harness.notifier.posts

        harness.service.onActionComplete(task.id, current.revision - 1)
        harness.service.onActionSnooze(task.id, current.revision - 1)
        harness.service.onAlarm(task.id, current.revision - 1, reminderAt + 1)

        assertEquals(scheduledBefore, harness.scheduler.scheduled[task.id])
        assertEquals(current.revision, harness.notifier.active[task.id])
        assertEquals(cancelBefore, harness.scheduler.cancelCalls)
        assertEquals(notifierCancelBefore, harness.notifier.cancelCalls)
        assertEquals(postsBefore, harness.notifier.posts)
        assertFalse(harness.repository.byId(task.id)!!.completed)
    }

    @Test
    fun `current complete cancels only its current schedule and notification`() = runTest {
        val harness = Harness()
        val task = harness.service.add("A", harness.now + 60_000)
        val revision = harness.repository.byId(task.id)!!.revision
        harness.notifier.active[task.id] = revision

        harness.service.onActionComplete(task.id, revision)

        assertTrue(harness.repository.byId(task.id)!!.completed)
        assertNull(harness.scheduler.scheduled[task.id])
        assertNull(harness.notifier.active[task.id])
    }

    @Test
    fun `concurrent completion writes once and revision guarded undo restores reminders`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt)
        val revision = harness.repository.byId(task.id)!!.revision

        val results = coroutineScope {
            listOf(
                async { harness.service.setCompletedIfRevision(task.id, revision, true) },
                async { harness.service.setCompletedIfRevision(task.id, revision, true) },
            ).map { it.await() }
        }

        val completed = results.single { it != null }!!
        assertEquals(2, harness.repository.byId(task.id)!!.revision)
        assertNull(harness.scheduler.scheduled[task.id])
        val reopened = harness.service.setCompletedIfRevision(
            task.id,
            completed.revision,
            false,
        )!!
        assertFalse(reopened.completed)
        assertNull(harness.service.setCompletedIfRevision(task.id, completed.revision, false))
        val current = harness.repository.byId(task.id)!!
        assertEquals(reminderAt, current.reminderAt)
        assertEquals(current.revision, harness.scheduler.scheduled[task.id]?.revision)
    }

    @Test
    fun `started completion and undo finish reminder coordination after caller cancellation`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt)
        val initialRevision = harness.repository.byId(task.id)!!.revision

        val (completeReadStarted, releaseCompleteRead) = harness.dao.pauseNextById()
        val completing = async {
            harness.service.setCompletedIfRevision(task.id, initialRevision, true)
        }
        completeReadStarted.await()
        completing.cancel()
        releaseCompleteRead.complete(Unit)
        assertTrue(runCatching { completing.await() }.exceptionOrNull() is CancellationException)

        val completed = harness.repository.byId(task.id)!!
        assertTrue(completed.completed)
        assertNull(harness.scheduler.scheduled[task.id])
        assertNull(harness.notifier.active[task.id])

        val (undoReadStarted, releaseUndoRead) = harness.dao.pauseNextById()
        val undoing = async {
            harness.service.setCompletedIfRevision(task.id, completed.revision, false)
        }
        undoReadStarted.await()
        undoing.cancel()
        releaseUndoRead.complete(Unit)
        assertTrue(runCatching { undoing.await() }.exceptionOrNull() is CancellationException)

        val reopened = harness.repository.byId(task.id)!!
        assertFalse(reopened.completed)
        assertEquals(reminderAt, reopened.reminderAt)
        assertEquals(reopened.revision, harness.scheduler.scheduled[task.id]?.revision)
        assertEquals(reminderAt, harness.scheduler.scheduled[task.id]?.atMillis)
        assertNull(harness.notifier.active[task.id])
    }

    @Test
    fun `completion undo cannot overwrite edits or resurrect deleted task`() = runTest {
        val harness = Harness()
        val task = harness.service.add("A", harness.now + 60_000)
        val completed = harness.service.setCompletedIfRevision(
            task.id,
            harness.repository.byId(task.id)!!.revision,
            true,
        )!!
        harness.service.edit(task.id, "B", task.reminderAt)

        assertNull(harness.service.setCompletedIfRevision(task.id, completed.revision, false))
        assertEquals("B", harness.repository.byId(task.id)!!.title)

        val current = harness.repository.byId(task.id)!!
        harness.service.delete(task.id)
        assertNull(harness.service.setCompletedIfRevision(task.id, current.revision, false))
        assertNull(harness.repository.byId(task.id))
    }

    @Test
    fun `early matched alarm rebuilds the current schedule without notifying`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt)
        val revision = harness.repository.byId(task.id)!!.revision

        harness.service.onAlarm(task.id, revision, harness.now + 1_000)

        assertEquals(revision, harness.scheduler.scheduled[task.id]?.revision)
        assertEquals(0, harness.notifier.posts)
        assertNull(harness.repository.byId(task.id)!!.reminderFiredAt)
    }

    @Test
    fun `reconcile snapshot cannot overwrite a concurrent edit schedule`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt)
        harness.dao.allGate = CompletableDeferred()

        coroutineScope {
            val reconcile = async { harness.service.reconcileAll() }
            yield()
            val edit = async { harness.service.edit(task.id, "B", reminderAt) }
            yield()
            harness.dao.allGate!!.complete(Unit)
            reconcile.await()
            edit.await()
        }

        val current = harness.repository.byId(task.id)!!
        assertEquals(2, current.revision)
        assertEquals(current.revision, harness.scheduler.scheduled[task.id]?.revision)
    }

    @Test
    fun `alarm and completion serialize to a completed task with no live notification`() = runTest {
        val harness = Harness()
        repeat(20) { index ->
            val reminderAt = harness.now + 1_000 + index
            val task = harness.service.add("A$index", reminderAt)
            val revision = harness.repository.byId(task.id)!!.revision
            harness.notifier.active.clear()

            coroutineScope {
                val alarm = async {
                    harness.service.onAlarm(task.id, revision, reminderAt + 1)
                }
                val complete = async {
                    harness.service.setCompleted(task.id, true)
                }
                alarm.await()
                complete.await()
            }

            assertTrue(harness.repository.byId(task.id)!!.completed)
            assertFalse(harness.notifier.active.containsKey(task.id))
        }
    }

    @Test
    fun `failed post rolls back fired state and a later reconcile posts once`() = runTest {
        val harness = Harness()
        harness.notifier.result = false
        val task = harness.service.add("A", harness.now - 1_000)
        val afterFailure = harness.repository.byId(task.id)!!
        assertNull(afterFailure.reminderFiredAt)
        assertFalse(harness.notifier.active.containsKey(task.id))
        assertEquals(1, harness.notifier.posts)
        assertEquals(0, harness.notifier.successfulPosts)
        assertEquals(3, harness.taskChanges)

        harness.notifier.result = true
        harness.service.reconcileAll()
        assertTrue(harness.notifier.active.containsKey(task.id))
        assertEquals(2, harness.notifier.posts)
        assertEquals(1, harness.notifier.successfulPosts)
        assertEquals(1, harness.notifier.active.size)
        assertEquals(5, harness.taskChanges)

        harness.service.reconcileAll()
        assertEquals(2, harness.notifier.posts)
        assertEquals(1, harness.notifier.successfulPosts)
        assertEquals(1, harness.notifier.active.size)
        assertEquals(5, harness.taskChanges)
    }

    @Test
    fun `successful persisted changes publish refresh and stale or rejected edits do not`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt = reminderAt, dueAt = 10_000)
        assertEquals(1, harness.taskChanges)

        assertTrue(harness.service.edit(task.id, "B", reminderAt = reminderAt, dueAt = 20_000))
        assertEquals(2, harness.taskChanges)
        val edited = harness.repository.byId(task.id)!!
        assertEquals(2, edited.revision)
        assertEquals(20_000L, edited.dueAt!!)
        assertEquals(reminderAt, edited.reminderAt!!)
        assertEquals(edited.revision, harness.scheduler.scheduled[task.id]?.revision)
        assertTrue(harness.service.edit(task.id, "legacy edit", reminderAt = reminderAt))
        assertEquals(3, harness.taskChanges)
        val legacyEdited = harness.repository.byId(task.id)!!
        assertEquals(20_000L, legacyEdited.dueAt!!)
        assertEquals(reminderAt, legacyEdited.reminderAt!!)

        val completed = harness.service.setCompletedIfRevision(
            task.id,
            harness.repository.byId(task.id)!!.revision,
            true,
        )!!
        assertEquals(4, harness.taskChanges)
        assertNull(harness.service.setCompletedIfRevision(task.id, completed.revision - 1, false))
        assertEquals(4, harness.taskChanges)
        val reopened = harness.service.setCompletedIfRevision(task.id, completed.revision, false)!!
        assertEquals(5, harness.taskChanges)
        assertEquals(20_000L, reopened.dueAt!!)

        val deleted = harness.service.delete(task.id)!!
        assertEquals(6, harness.taskChanges)
        assertTrue(harness.service.restore(deleted))
        assertEquals(7, harness.taskChanges)
        val restored = harness.repository.byId(task.id)!!
        harness.service.onActionComplete(task.id, restored.revision)
        assertEquals(8, harness.taskChanges)
        assertTrue(harness.repository.byId(task.id)!!.completed)

        val snoozeTask = harness.service.add("Snooze", harness.now + 60_000)
        val snoozeRevision = harness.repository.byId(snoozeTask.id)!!.revision
        assertEquals(9, harness.taskChanges)
        harness.service.onActionSnooze(snoozeTask.id, snoozeRevision)
        assertEquals(10, harness.taskChanges)

        assertFalse(harness.service.edit("missing", "No task", null, null))
        assertFalse(harness.service.edit(snoozeTask.id, "   ", null, null))
        assertEquals(10, harness.taskChanges)
    }

    @Test
    fun `importance only save keeps revision reminder schedule and refresh untouched`() = runTest {
        val harness = Harness()
        val reminderAt = harness.now + 60_000
        val task = harness.service.add("A", reminderAt = reminderAt, dueAt = 5_000)
        val before = harness.repository.byId(task.id)!!
        val changes = harness.taskChanges
        val scheduled = harness.scheduler.scheduled[task.id]
        val schedulerCancels = harness.scheduler.cancelCalls
        val notifierCancels = harness.notifier.cancelCalls

        assertTrue(
            harness.service.edit(
                id = task.id,
                title = before.title,
                reminderAt = before.reminderAt,
                dueAt = before.dueAt,
                importance = TodoImportance.HIGH,
            ),
        )

        assertEquals(before, harness.repository.byId(task.id))
        assertEquals(TodoImportance.HIGH, harness.repository.importanceOf(task.id))
        assertEquals(changes, harness.taskChanges)
        assertEquals(scheduled, harness.scheduler.scheduled[task.id])
        assertEquals(schedulerCancels, harness.scheduler.cancelCalls)
        assertEquals(notifierCancels, harness.notifier.cancelCalls)

        // 内容改变时仍走完整保存，并保留事务内写入的重要程度。
        assertTrue(
            harness.service.edit(
                id = task.id,
                title = "A2",
                reminderAt = before.reminderAt,
                dueAt = before.dueAt,
                importance = TodoImportance.HIGH,
            ),
        )
        assertEquals(2, harness.repository.byId(task.id)!!.revision)
        assertEquals(TodoImportance.HIGH, harness.repository.importanceOf(task.id))
        assertEquals(changes + 1, harness.taskChanges)
    }

    @Test
    fun `importance mode and move never rebuild reminders or publish refresh`() = runTest {
        val harness = Harness()
        val first = harness.service.add("A", reminderAt = null, dueAt = 5_000)
        val second = harness.service.add("B", reminderAt = null, dueAt = 6_000)
        val changes = harness.taskChanges
        val scheduled = harness.scheduler.scheduled.toMap()
        val schedulerCancels = harness.scheduler.cancelCalls
        val notifierCancels = harness.notifier.cancelCalls
        val firstRevision = harness.repository.byId(first.id)!!.revision

        assertTrue(harness.service.setImportance(first.id, TodoImportance.LOW))
        assertTrue(harness.service.setSortMode(TodoSortMode.MANUAL))
        assertTrue(
            harness.service.moveTask(first.id, TodoMoveDirection.DOWN, second.id),
        )

        val snapshot = harness.repository.snapshot.first()
        assertEquals(TodoImportance.LOW, snapshot.ordering.importanceOf(first.id))
        assertEquals(2, snapshot.ordering.manualRankOf(first.id))
        assertEquals(1, snapshot.ordering.manualRankOf(second.id))
        assertEquals(firstRevision, harness.repository.byId(first.id)!!.revision)
        assertEquals(changes, harness.taskChanges)
        assertEquals(scheduled, harness.scheduler.scheduled)
        assertEquals(schedulerCancels, harness.scheduler.cancelCalls)
        assertEquals(notifierCancels, harness.notifier.cancelCalls)

        // 点按后原邻居已不再相邻（或指向自身）时拒绝，且不产生额外副作用。
        assertFalse(harness.service.moveTask(first.id, TodoMoveDirection.DOWN, second.id))
        assertFalse(harness.service.moveTask(first.id, TodoMoveDirection.DOWN, first.id))
        assertEquals(changes, harness.taskChanges)
    }

    @Test
    fun `legacy restore without a snapshot appends after manual initialization`() = runTest {
        val harness = Harness()
        val first = harness.service.add("A", reminderAt = null, dueAt = 5_000)
        val second = harness.service.add("B", reminderAt = null, dueAt = 6_000)
        assertTrue(harness.service.setSortMode(TodoSortMode.MANUAL))
        assertEquals(1, harness.repository.snapshot.first().ordering.manualRankOf(first.id))
        assertEquals(2, harness.repository.snapshot.first().ordering.manualRankOf(second.id))

        val deleted = harness.service.delete(second.id)!!
        assertTrue(harness.service.restore(deleted))

        val snapshot = harness.repository.snapshot.first()
        assertEquals(3, snapshot.ordering.manualRankOf(second.id))
        assertEquals(4, harness.orderDao.state()!!.nextManualRank)
        assertEquals(TodoImportance.NORMAL, snapshot.ordering.importanceOf(second.id))
    }

    @Test
    fun `deadline without a reminder does not schedule or send a notification`() = runTest {
        val harness = Harness()
        val task = harness.service.add("Deadline only", reminderAt = null, dueAt = harness.now - 1)

        assertEquals(harness.now - 1, harness.repository.byId(task.id)!!.dueAt!!)
        assertNull(harness.repository.byId(task.id)!!.reminderAt)
        assertTrue(harness.scheduler.scheduled.isEmpty())
        assertEquals(0, harness.notifier.posts)
    }

    @Test
    fun `widget snapshot distinguishes restore empty and failed local reads`() = runTest {
        val harness = Harness()
        assertEquals(TodoWidgetSnapshotResult.NotRestored, harness.service.readWidgetSnapshot())

        harness.service.reconcileAll()
        assertEquals(
            TodoWidgetSnapshotResult.Ready(emptyList(), incompleteCount = 0),
            harness.service.readWidgetSnapshot(),
        )

        val later = harness.service.add("Later", reminderAt = null, dueAt = 300)
        val earlier = harness.service.add("Earlier", reminderAt = null, dueAt = 200)
        harness.service.add("Undated", reminderAt = null)
        harness.service.reconcileAll()
        val snapshot = harness.service.readWidgetSnapshot(maxVisibleRows = 1)
        assertEquals(
            TodoWidgetSnapshotResult.Ready(listOf(earlier), incompleteCount = 3),
            snapshot,
        )
        assertTrue(later.id != earlier.id)

        harness.dao.allFailure = IllegalStateException("local read failed")
        assertEquals(TodoWidgetSnapshotResult.ReadFailed, harness.service.readWidgetSnapshot())
    }

    @Test
    fun `create requests are one shot and open task ids remain supported`() = runTest {
        val harness = Harness()
        val requestId = harness.service.openCreate()
        assertEquals(requestId, harness.service.pendingCreateRequest.value)
        assertFalse(harness.service.openCreate("invalid"))
        assertFalse(harness.service.openCreate("1-1-1-1-1"))
        val uppercaseRequestId = "22222222-2222-4222-8222-22222222ABCD"
        assertTrue(harness.service.openCreate(uppercaseRequestId))
        assertEquals(uppercaseRequestId.lowercase(), harness.service.pendingCreateRequest.value)
        harness.service.consumeCreateRequest()
        assertNull(harness.service.pendingCreateRequest.value)

        val taskId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        harness.service.openTask(taskId.uppercase())
        assertEquals(taskId, harness.service.pendingOpenTask.value)
        harness.service.consumeOpenTask()
        harness.service.openTask("1-1-1-1-1")
        assertNull(harness.service.pendingOpenTask.value)
        harness.service.consumeOpenTask()
        assertNull(harness.service.pendingOpenTask.value)
    }

    @Test
    fun `restore failure is observable and successful restore refreshes once`() = runTest {
        val harness = Harness()
        assertEquals(TodoWidgetSnapshotResult.NotRestored, harness.service.readWidgetSnapshot())

        harness.dao.allFailure = IllegalStateException("local restore failed")
        assertTrue(runCatching { harness.service.reconcileAll() }.isFailure)
        assertEquals(TodoWidgetSnapshotResult.ReadFailed, harness.service.readWidgetSnapshot())
        assertEquals(1, harness.taskChanges)
        assertTrue(runCatching { harness.service.reconcileAll() }.isFailure)
        assertEquals(1, harness.taskChanges)

        harness.dao.allFailure = null
        harness.service.reconcileAll()
        assertEquals(TodoWidgetSnapshotResult.Ready(emptyList(), incompleteCount = 0), harness.service.readWidgetSnapshot())
        assertEquals(2, harness.taskChanges)

        harness.service.reconcileAll()
        assertEquals(2, harness.taskChanges)
    }

    @Test
    fun `callback failures do not turn committed todo changes into failures`() = runTest {
        val harness = Harness()
        harness.failTaskChangedCallback = true

        val task = harness.service.add("Committed", reminderAt = null, dueAt = 4_000)

        assertEquals(task.id, harness.repository.byId(task.id)!!.id)
        assertEquals(1, harness.taskChanges)
    }

    private class Harness {
        val dao = FakeTodoDao()
        val orderDao = FakeTodoOrderDao()
        val repository = TodoRepository(dao, orderDao)
        val scheduler = FakeScheduler()
        val notifier = FakeNotifier()
        val access = FakeAccess(TodoReminderAccess(true, true))
        var now = 1_000L
        var taskChanges = 0
        var failTaskChangedCallback = false
        val service = TodoService(
            TodoServiceDependencies(
                repository = { repository },
                alarms = { scheduler },
                notifier = { notifier },
                accessProvider = { access },
            ),
            clock = { now },
            onTasksChanged = {
                taskChanges++
                if (failTaskChangedCallback) error("callback failure")
            },
        )
    }

    private class FakeAccess(private var value: TodoReminderAccess) : TodoReminderAccessApi {
        override fun current(): TodoReminderAccess = value
    }

    private class FakeScheduler : TodoAlarmSchedulerApi {
        data class Entry(
            val taskId: String,
            val revision: Int,
            val atMillis: Long,
            val exact: Boolean,
        )

        val scheduled = linkedMapOf<String, Entry>()
        var cancelCalls = 0

        override fun schedule(taskId: String, revision: Int, atMillis: Long, exact: Boolean) {
            scheduled[taskId] = Entry(taskId, revision, atMillis, exact)
        }

        override fun cancel(taskId: String) {
            cancelCalls++
            scheduled.remove(taskId)
        }
    }

    private class FakeNotifier : TodoNotifierApi {
        val active = mutableMapOf<String, Int>()
        var posts = 0
        var successfulPosts = 0
        var cancelCalls = 0
        var result = true

        override fun ensureChannel() = Unit

        override fun post(task: TodoTask, revision: Int, firedAt: Long): Boolean {
            posts++
            if (!result) return false
            active[task.id] = revision
            successfulPosts++
            return true
        }

        override fun cancel(taskId: String) {
            cancelCalls++
            active.remove(taskId)
        }
    }

    private class FakeTodoOrderDao : TodoOrderDao {
        private val orders = MutableStateFlow<List<TodoTaskOrderEntity>>(emptyList())
        private val state = MutableStateFlow<TodoOrderStateEntity?>(null)

        override fun observeOrders(): Flow<List<TodoTaskOrderEntity>> = orders

        override suspend fun orders(): List<TodoTaskOrderEntity> = orders.value

        override suspend fun orderFor(taskId: String): TodoTaskOrderEntity? =
            orders.value.firstOrNull { it.taskId == taskId }

        override fun observeState(): Flow<TodoOrderStateEntity?> = state

        override suspend fun state(): TodoOrderStateEntity? = state.value

        override suspend fun upsertOrder(order: TodoTaskOrderEntity) {
            orders.value = orders.value.filterNot { it.taskId == order.taskId } + order
        }

        override suspend fun upsertState(state: TodoOrderStateEntity) {
            this.state.value = state
        }

        override suspend fun deleteOrder(taskId: String): Int {
            val current = orders.value
            val remaining = current.filterNot { it.taskId == taskId }
            orders.value = remaining
            return current.size - remaining.size
        }
    }

    private class FakeTodoDao : TodoTaskDao {
        override suspend fun agendaWindow(fromInclusive: Long, untilExclusive: Long): List<TodoTaskEntity> =
            all().filter { !it.completed && listOfNotNull(it.dueAt, it.reminderAt).any { at -> at >= fromInclusive && at < untilExclusive } }

        private val state = MutableStateFlow<List<TodoTaskEntity>>(emptyList())
        var allGate: CompletableDeferred<Unit>? = null
        var allFailure: Exception? = null
        private var nextByIdStarted: CompletableDeferred<Unit>? = null
        private var nextByIdGate: CompletableDeferred<Unit>? = null

        fun pauseNextById(): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            nextByIdStarted = started
            nextByIdGate = gate
            return started to gate
        }

        override fun observeAll(): Flow<List<TodoTaskEntity>> = state

        override suspend fun all(): List<TodoTaskEntity> {
            allGate?.await()
            allFailure?.let { throw it }
            return state.value
        }

        override suspend fun byId(id: String): TodoTaskEntity? {
            nextByIdStarted?.also { nextByIdStarted = null }?.complete(Unit)
            nextByIdGate?.also { nextByIdGate = null }?.await()
            return state.value.firstOrNull { it.id == id }
        }

        override suspend fun upsert(task: TodoTaskEntity) {
            state.value = state.value.filterNot { it.id == task.id } + task
        }

        override suspend fun delete(id: String): Int {
            val current = state.value
            val remaining = current.filterNot { it.id == id }
            val affectedRows = current.size - remaining.size
            if (affectedRows == 0) return 0
            state.value = remaining
            return affectedRows
        }

        override suspend fun updateContent(
            id: String,
            title: String,
            reminderAt: Long?,
            firedAt: Long?,
            dueAt: Long?,
            now: Long,
        ): Int = mutate(id) {
            it.copy(
                title = title,
                reminderAt = reminderAt,
                reminderFiredAt = firedAt,
                dueAt = dueAt,
                updatedAt = now,
                revision = it.revision + 1,
            )
        }

        override suspend fun setCompleted(
            id: String,
            completed: Boolean,
            completedAt: Long?,
            now: Long,
        ): Int = mutate(id) {
            it.copy(
                completed = completed,
                completedAt = completedAt,
                updatedAt = now,
                revision = it.revision + 1,
            )
        }

        override suspend fun setCompletedIfRevision(
            id: String,
            revision: Int,
            completed: Boolean,
            completedAt: Long?,
            now: Long,
        ): Int = mutate(id) { current ->
            if (current.revision != revision || current.completed == completed) {
                return@mutate null
            }
            current.copy(
                completed = completed,
                completedAt = completedAt,
                updatedAt = now,
                revision = current.revision + 1,
            )
        }

        override suspend fun completeIfRevision(id: String, revision: Int, now: Long): Int =
            mutate(id) { current ->
                if (current.revision != revision || current.completed) return@mutate null
                current.copy(
                    completed = true,
                    completedAt = now,
                    updatedAt = now,
                    revision = current.revision + 1,
                )
            }

        override suspend fun snoozeIfRevision(
            id: String,
            revision: Int,
            until: Long,
            now: Long,
        ): Int = mutate(id) { current ->
            if (
                current.revision != revision ||
                current.completed ||
                current.reminderAt == null
            ) {
                return@mutate null
            }
            current.copy(
                reminderAt = until,
                reminderFiredAt = null,
                updatedAt = now,
                revision = current.revision + 1,
            )
        }

        override suspend fun markFiredIfRevision(
            id: String,
            revision: Int,
            firedAt: Long,
            now: Long,
        ): Int = mutate(id) { current ->
            if (
                current.revision != revision ||
                current.completed ||
                current.reminderAt == null ||
                current.reminderFiredAt != null
            ) {
                return@mutate null
            }
            current.copy(
                reminderFiredAt = firedAt,
                updatedAt = now,
                revision = current.revision + 1,
            )
        }

        override suspend fun clearFiredIfRevision(id: String, revision: Int, now: Long): Int =
            mutate(id) { current ->
                if (current.revision != revision || current.reminderFiredAt == null) {
                    return@mutate null
                }
                current.copy(
                    reminderFiredAt = null,
                    updatedAt = now,
                    revision = current.revision + 1,
                )
            }

        private fun mutate(
            id: String,
            transform: (TodoTaskEntity) -> TodoTaskEntity?,
        ): Int {
            val current = state.value.firstOrNull { it.id == id } ?: return 0
            val next = transform(current) ?: return 0
            state.value = state.value.map { if (it.id == id) next else it }
            return 1
        }
    }
}
