package com.upcpocket.app.focus

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.upcpocket.app.data.prefs.FocusPrefs
import com.upcpocket.app.data.prefs.FocusPrefsStore
import com.upcpocket.app.data.repo.FocusRepository
import com.upcpocket.app.domain.Phase
import com.upcpocket.app.domain.PhaseEvent
import com.upcpocket.app.domain.PomodoroClock
import com.upcpocket.app.domain.PomodoroFlow
import com.upcpocket.app.domain.TimerSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 界面直接消费的状态：快照 + 每半秒刷新的剩余时间 */
data class TimerUi(
    val snapshot: TimerSnapshot = TimerSnapshot(),
    val remainingSeconds: Int = 0,
    val progress: Float = 0f,
    /** 计划时长已经走完，等用户处理 */
    val reachedZero: Boolean = false,
) {
    val idle: Boolean get() = snapshot.idle
    val running: Boolean get() = !snapshot.idle && snapshot.running
    val paused: Boolean get() = snapshot.paused
    val phase: Phase get() = snapshot.phase
}

/**
 * 番茄钟引擎（单例）。
 *
 * 设计要点：
 *  1. **唯一状态源是一份持久化快照**（开始时刻 + 累计暂停），剩余时间用墙钟算。
 *     所以进程被杀、手机深度休眠、系统省电限频都不会让计时走偏。
 *  2. 恢复、用户动作与到点结算共用一把锁，跨数据库和快照写入的挂起点保持顺序。
 *  3. 计时器到点时由 [ticker] 触发段落流转；如果进程在到点前就被杀了，
 *     恢复后第一帧就会算出"早就到点了"，于是立刻补上这次流转。
 */
class PomodoroEngine(
    private val context: Context,
    private val prefs: FocusPrefsStore,
    private val repo: FocusRepository,
    private val notifier: PomodoroNotifications,
    private val now: () -> Long = System::currentTimeMillis,
    scopeDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {

    private val scope = CoroutineScope(SupervisorJob() + scopeDispatcher)

    private val _state = MutableStateFlow(TimerUi())
    val state: StateFlow<TimerUi> = _state.asStateFlow()

    private val _events = MutableSharedFlow<PhaseEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PhaseEvent> = _events.asSharedFlow()

    @Volatile
    private var cachedPrefs: FocusPrefs = FocusPrefs()

    private var ticker: Job? = null
    private val timerMutex = Mutex()
    private val restored = CompletableDeferred<Unit>()

    init {
        scope.launch {
            prefs.flow.collect { cachedPrefs = it }
        }
    }

    /** 给前台服务用（非挂起，通知里要显示轮次） */
    fun longBreakEvery(): Int = cachedPrefs.longBreakEvery

    fun prefsSnapshot(): FocusPrefs = cachedPrefs

    // ── 恢复 ────────────────────────────────────────────────────────────

    /**
     * 进程启动时调用一次。
     *
     * 上次进程被杀时，进行中的那条数据库记录 endedAt 还是 0；
     * 如果它还对应着快照里那一段，就留着继续用；对不上的残留记录直接收尾封存。
     */
    suspend fun restore() {
        timerMutex.withLock {
            if (!restored.isCompleted) {
                restoreLocked()
                restored.complete(Unit)
            }
        }
    }

    private suspend fun restoreLocked() {
        cachedPrefs = prefs.current()
        val nowMs = now()
        val snapshot = prefs.snapshot()

        // 上次进程被杀时留下的"进行中"记录：对不上快照的一律封存，
        // 能对上快照的那一条留着接着跑。
        repo.closeUnfinished(nowMs, exceptId = snapshot.sessionId)

        if (snapshot.idle) {
            prefs.clearSnapshot()
            _state.value = idleUi(Phase.FOCUS, round = 0, tagId = null, tagName = "", contextRef = "")
            return
        }

        if (snapshot.sessionId > 0) {
            val record = repo.sessionById(snapshot.sessionId)
            if (record == null || record.endedAt != 0L) {
                // 记录已经不存在或已结算，立即作废残留快照，防止再次恢复并重复结算
                prefs.clearSnapshot()
                _state.value = idleUi(Phase.FOCUS, snapshot.focusRound, snapshot.tagId, snapshot.tagName, snapshot.contextRef)
                return
            }
        }

        applySnapshot(snapshot)
        startTicker()
        ensureService()
    }

    // ── 外部操作 ────────────────────────────────────────────────────────

    fun start(
        phase: Phase = Phase.FOCUS,
        tagId: Long? = null,
        tagName: String = "",
        contextRef: String = "",
    ) {
        if (!_state.value.idle) return
        scope.launch {
            // The host owns recovery and isolates its failures. Early UI actions wait for it.
            restored.await()
            timerMutex.withLock {
                if (!_state.value.idle) return@withLock
                beginPhase(
                    phase = phase,
                    tagId = tagId,
                    tagName = tagName,
                    contextRef = contextRef,
                    round = _state.value.snapshot.focusRound,
                )
            }
        }
    }

    /** 从"刚刚结束一段"的提示里直接开始下一段 */
    fun startNext() {
        if (!_state.value.idle) return
        val s = _state.value.snapshot
        start(phase = s.phase, tagId = s.tagId, tagName = s.tagName, contextRef = s.contextRef)
    }

    fun pause() = launchForCurrentPhase { snapshot, requestedAt ->
        if (snapshot.running) {
            saveSnapshot(snapshot.copy(running = false, pausedAt = requestedAt))
        }
    }

    fun resume() = launchForCurrentPhase { snapshot, requestedAt ->
        if (!snapshot.running) {
            val extra = if (snapshot.pausedAt > 0) (requestedAt - snapshot.pausedAt).coerceAtLeast(0L) else 0L
            saveSnapshot(snapshot.copy(running = true, pausedTotalMs = snapshot.pausedTotalMs + extra, pausedAt = 0L))
            ensureService()
            startTicker()
        }
    }

    /** 跳过当前这一段：记录成"没走完"，直接开始下一段 */
    fun skip() = launchForCurrentPhase { snapshot, requestedAt ->
        val actual = PomodoroClock.elapsedSeconds(snapshot, requestedAt)
        if (!settlePhase(snapshot, requestedAt, actual, completed = false)) return@launchForCurrentPhase
        val plan = PomodoroFlow.afterFinish(snapshot.phase, snapshot.focusRound, cachedPrefs.longBreakEvery)
        beginPhase(plan.next, snapshot.tagId, snapshot.tagName, snapshot.contextRef, plan.nextRound)
    }

    /** 放弃当前这一段：记录成中断，回到空闲 */
    fun stop() = launchForCurrentPhase { snapshot, requestedAt ->
        val actual = PomodoroClock.elapsedSeconds(snapshot, requestedAt)
        if (!settlePhase(snapshot, requestedAt, actual, completed = false)) return@launchForCurrentPhase
        _events.tryEmit(PhaseEvent(snapshot.phase, completed = false, next = null))
        val plan = PomodoroFlow.afterFinish(snapshot.phase, snapshot.focusRound, cachedPrefs.longBreakEvery)
        goIdle(plan.next, plan.nextRound, snapshot.tagId, snapshot.tagName, snapshot.contextRef)
    }

    /** 临时加时（"我再多写 5 分钟"） */
    fun extend(minutes: Int) {
        if (minutes <= 0) return
        launchForCurrentPhase { snapshot, _ ->
            saveSnapshot(snapshot.copy(plannedSeconds = snapshot.plannedSeconds + minutes * 60))
        }
    }

    // ── 内部 ────────────────────────────────────────────────────────────

    private fun launchForCurrentPhase(action: suspend (TimerSnapshot, Long) -> Unit) {
        val requested = _state.value.snapshot
        if (requested.idle) return
        val requestedAt = now()
        scope.launch {
            timerMutex.withLock {
                val current = _state.value.snapshot
                if (!current.idle && current.sessionId == requested.sessionId && current.startedAt == requested.startedAt) {
                    action(current, requestedAt)
                }
            }
        }
    }

    private suspend fun settlePhase(snapshot: TimerSnapshot, endedAt: Long, actual: Int, completed: Boolean): Boolean {
        val sessionId = snapshot.sessionId
        if (sessionId <= 0L || repo.finishSession(sessionId, endedAt, actual, completed)) return true
        // 用户可删除当前记录。记录被删时仍执行计时流转，已结算的旧快照才作废。
        if (!repo.exists(sessionId)) return true
        goIdle(Phase.FOCUS, snapshot.focusRound, snapshot.tagId, snapshot.tagName, snapshot.contextRef)
        return false
    }

    private suspend fun beginPhase(
        phase: Phase,
        tagId: Long?,
        tagName: String,
        contextRef: String,
        round: Int,
    ) {
        val startedAt = now()
        val planned = cachedPrefs.plannedSeconds(phase)
        // 开始计时时如果只给了名称、还没有标签 —— 在这里补建一次，
        // 免得统计里出现一堆"有名字但没标签"的记录。
        val resolvedTagId = tagId ?: tagName.takeIf { it.isNotBlank() }
            ?.let { repo.ensureTag(it)?.id }
        val sessionId = repo.startSession(
            phase = phase,
            tagId = resolvedTagId,
            tagName = tagName,
            plannedSeconds = planned,
            startedAt = startedAt,
            contextRef = contextRef,
        )
        val snapshot = TimerSnapshot(
            phase = phase,
            running = true,
            startedAt = startedAt,
            plannedSeconds = planned,
            tagId = resolvedTagId,
            tagName = tagName,
            sessionId = sessionId,
            focusRound = round,
            contextRef = contextRef,
        )
        saveSnapshot(snapshot)
        if (phase == Phase.FOCUS && tagName.isNotBlank()) {
            prefs.rememberTag(resolvedTagId, tagName)
        }
        notifier.cancelAlarm()
        startTicker()
        ensureService()
    }

    private suspend fun saveSnapshot(snapshot: TimerSnapshot) {
        prefs.saveSnapshot(snapshot)
        applySnapshot(snapshot)
    }

    private fun applySnapshot(snapshot: TimerSnapshot) {
        val nowMs = now()
        _state.value = TimerUi(
            snapshot = snapshot,
            remainingSeconds = PomodoroClock.remainingSeconds(snapshot, nowMs),
            progress = PomodoroClock.progress(snapshot, nowMs),
            reachedZero = PomodoroClock.isFinished(snapshot, nowMs),
        )
    }

    private fun idleUi(
        next: Phase,
        round: Int,
        tagId: Long?,
        tagName: String,
        contextRef: String,
    ): TimerUi {
        val planned = cachedPrefs.plannedSeconds(next)
        return TimerUi(
            snapshot = TimerSnapshot(
                phase = next,
                running = false,
                startedAt = 0L,
                plannedSeconds = planned,
                tagId = tagId,
                tagName = tagName,
                focusRound = round,
                contextRef = contextRef,
            ),
            remainingSeconds = planned,
            progress = 0f,
            reachedZero = false,
        )
    }

    private suspend fun goIdle(
        next: Phase,
        round: Int,
        tagId: Long?,
        tagName: String,
        contextRef: String,
    ) {
        prefs.clearSnapshot()
        _state.value = idleUi(next, round, tagId, tagName, contextRef)
        ticker?.cancel()
        ticker = null
        stopService()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val active = timerMutex.withLock {
                    val snapshot = _state.value.snapshot
                    if (snapshot.idle) return@withLock false
                    applySnapshot(snapshot)
                    if (snapshot.running && _state.value.reachedZero) onPhaseComplete(snapshot)
                    !_state.value.idle
                }
                if (!active) break
                delay(TICK_MS)
            }
        }
    }

    /**
     * 计划时长走完。
     *
     * 这里**按计划时长结算**（而不是按墙钟实际经过），因为走了 25 分钟就是走了 25 分钟，
     * 中途进程被杀过也不该多算。
     */
    private suspend fun onPhaseComplete(snapshot: TimerSnapshot) {
        if (!settlePhase(snapshot, now(), snapshot.plannedSeconds, completed = true)) return

        val plan = PomodoroFlow.afterFinish(snapshot.phase, snapshot.focusRound, cachedPrefs.longBreakEvery)
        _events.tryEmit(PhaseEvent(snapshot.phase, completed = true, next = plan.next))
        notifier.notifyPhaseDone(snapshot.phase, plan.next, snapshot.tagName)

        val autoNext = if (snapshot.phase == Phase.FOCUS) cachedPrefs.autoStartBreak else cachedPrefs.autoStartFocus
        if (autoNext) {
            beginPhase(plan.next, snapshot.tagId, snapshot.tagName, snapshot.contextRef, plan.nextRound)
        } else {
            // 停下来等用户点一下，界面上的按钮会变成"开始休息"
            goIdle(plan.next, plan.nextRound, snapshot.tagId, snapshot.tagName, snapshot.contextRef)
        }
    }

    private fun ensureService() {
        if (_state.value.idle) return
        val intent = Intent(context, PomodoroService::class.java).setAction(PomodoroService.ACTION_SYNC)
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    private fun stopService() {
        runCatching { context.stopService(Intent(context, PomodoroService::class.java)) }
    }

    internal fun shutdown() {
        ticker?.cancel()
        ticker = null
        scope.cancel()
    }

    private companion object {
        const val TICK_MS = 500L
    }
}
