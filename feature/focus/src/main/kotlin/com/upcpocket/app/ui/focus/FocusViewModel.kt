package com.upcpocket.app.ui.focus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.upcpocket.app.data.db.FocusSessionEntity
import com.upcpocket.app.data.db.FocusTagEntity
import com.upcpocket.app.data.prefs.FocusPrefs
import com.upcpocket.app.data.prefs.FocusPrefsStore
import com.upcpocket.app.data.prefs.TimerPreset
import com.upcpocket.app.data.repo.FocusRepository
import com.upcpocket.app.domain.FocusRecord
import com.upcpocket.app.domain.FocusStats
import com.upcpocket.app.domain.FocusSummary
import com.upcpocket.app.domain.Phase
import com.upcpocket.app.focus.FocusService
import com.upcpocket.app.focus.PomodoroEngine
import com.upcpocket.app.focus.TimerUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FocusContentState(
    val prefs: FocusPrefs = FocusPrefs(),
    val tags: List<FocusTagEntity> = emptyList(),
    /** 本次要用的标签名；空串 = 未分类 */
    val tagName: String = "",
    val summary: FocusSummary = FocusSummary(),
    val todayRecords: List<FocusRecord> = emptyList(),
)

class FocusViewModel(service: FocusService) : ViewModel() {

    private val engine: PomodoroEngine = service.engine
    private val prefsStore: FocusPrefsStore = service.prefs
    private val repo: FocusRepository = service.repository

    private val tagName = MutableStateFlow("")
    private val selectedTag = tagName.asStateFlow()

    val timerState: StateFlow<TimerUi> = engine.state

    val contentState: StateFlow<FocusContentState> = combine(
        prefsStore.flow,
        repo.observeTags(),
        service.records,
        selectedTag,
    ) { prefs, tags, allRecords, selected ->
        val now = System.currentTimeMillis()
        val todayKey = FocusStats.dayKey(now)
        FocusContentState(
            prefs = prefs,
            tags = tags.filter { !it.archived },
            tagName = selected,
            summary = FocusStats.summarize(allRecords, now),
            todayRecords = FocusStats.inRange(
                allRecords,
                FocusStats.dayStart(todayKey),
                FocusStats.dayEnd(todayKey),
            ),
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FocusContentState())

    init {
        viewModelScope.launch {
            // 第一次进来把四个默认标签种好（听课/自习/背单词/写代码）
            repo.ensureDefaultTags()
            // 默认沿用上次用的标签，省一次点击
            val p = prefsStore.current()
            if (p.lastTagName.isNotBlank()) tagName.value = p.lastTagName
        }
    }

    // ── 计时操作 ────────────────────────────────────────────────────────

    fun start() {
        val name = tagName.value.trim()
        // 空闲时按钮上写的就是"开始休息"还是"开始专注"，直接跟着 timer.phase 走
        val phase = timerState.value.phase
        viewModelScope.launch {
            val tag = if (name.isEmpty()) null else repo.ensureTag(name)
            engine.start(
                phase = phase,
                tagId = tag?.id,
                tagName = tag?.name ?: name,
            )
        }
    }

    fun pause() = engine.pause()
    fun resume() = engine.resume()
    fun skip() = engine.skip()
    fun stop() = engine.stop()
    fun extend(minutes: Int) = engine.extend(minutes)
    fun startNext() = engine.startNext()

    // ── 标签 ────────────────────────────────────────────────────────────

    fun selectTag(name: String) {
        tagName.value = name
    }

    fun toggleTag(name: String) {
        tagName.value = if (tagName.value == name) "" else name
    }

    fun createTag(name: String, colorArgb: Int = 0) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val tag = repo.ensureTag(clean, colorArgb)
            if (tag != null) tagName.value = tag.name
        }
    }

    fun renameTag(id: Long, newName: String) = viewModelScope.launch { repo.renameTag(id, newName) }
    fun archiveTag(id: Long) = viewModelScope.launch { repo.archiveTag(id) }

    // ── 设置 ────────────────────────────────────────────────────────────

    fun applyPreset(preset: TimerPreset) = viewModelScope.launch { prefsStore.setPreset(preset) }

    fun saveDurations(focus: Int, short: Int, long: Int, every: Int) = viewModelScope.launch {
        prefsStore.setDurations(focus, short, long, every)
    }

    fun setAutoStart(breakAfterFocus: Boolean, focusAfterBreak: Boolean) = viewModelScope.launch {
        prefsStore.setAutoStart(breakAfterFocus, focusAfterBreak)
    }

    // ── 记录 ────────────────────────────────────────────────────────────

    fun deleteRecord(id: Long) = viewModelScope.launch { repo.deleteSession(id) }

    suspend fun deleteRecordAndCapture(id: Long): FocusSessionEntity? = repo.deleteSessionAndCapture(id)

    fun restoreRecord(snapshot: FocusSessionEntity) = viewModelScope.launch { repo.restoreSession(snapshot) }

    /** 手动补录：忘了开计时器时把这段时间补回去（分钟） */
    fun addManualRecord(minutes: Int, startedAt: Long, note: String = "") {
        if (minutes <= 0) return
        val name = tagName.value.trim()
        viewModelScope.launch {
            val tag = if (name.isEmpty()) null else repo.ensureTag(name)
            repo.addManualSession(
                startedAt = startedAt,
                actualSeconds = minutes * 60,
                tagId = tag?.id,
                tagName = tag?.name ?: name,
                note = note,
            )
        }
    }
}
