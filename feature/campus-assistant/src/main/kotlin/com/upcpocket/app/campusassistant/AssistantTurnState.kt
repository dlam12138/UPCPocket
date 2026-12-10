package com.upcpocket.app.campusassistant

import androidx.compose.runtime.*
import com.upcpocket.app.mcp.*
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class ConversationTurn(val role: String, text: String = "", reasoning: String = "", personal: Boolean = false) {
    val id: String = java.util.UUID.randomUUID().toString()
    var committed by mutableStateOf(role != "assistant" || text.isNotBlank() || reasoning.isNotBlank())
    var text by mutableStateOf(text)
    var reasoning by mutableStateOf(reasoning)
    var personal by mutableStateOf(personal)
    var usage by mutableStateOf<TokenUsage?>(null)
    var lastPrompt by mutableStateOf<Long?>(null)
    var lastCompletion by mutableStateOf<Long?>(null)
    var usageModel by mutableStateOf<String?>(null)
    var reasoningSeconds by mutableStateOf<Long?>(null)
    var thinkingActive by mutableStateOf(false)
    var receivingStage by mutableStateOf<ReceivingStage?>(null)
    var receivingStartedAt by mutableLongStateOf(0L)
    // A non-observable cursor survives lazy item disposal without invalidating the transcript.
    var preparedReply by mutableStateOf<PreparedAssistantMarkdown?>(null)
    var reasoningExpanded by mutableStateOf(false)
    var toolsExpanded by mutableStateOf(false)
    var entryPending by mutableStateOf(false)
    var replyEntryPending by mutableStateOf(false)
    var revealCursor: Int? = null
    var revealing by mutableStateOf(false)
    var flushRevision by mutableLongStateOf(0L)
    var activeTools by mutableStateOf<Set<Int>>(emptySet())
    var results by mutableStateOf<Map<Int, Pair<ToolCall, ToolResult<JsonObject>?>>>(emptyMap())
}

internal class AssistantCards {
    private val persistenceQueue = Channel<Triple<ConversationStore, ChatConversation, Long>>(Channel.UNLIMITED)
    private val preferencesQueue = Channel<Triple<ConversationStore, AssistantRuntimePreferences, Long>>(Channel.UNLIMITED)
    val persistenceVersion = MutableStateFlow(0L)
    val runtimePersistenceFailed = MutableStateFlow(false)
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    init {
        persistenceScope.launch {
            for ((store, snapshot, ticket) in persistenceQueue) {
                runCatching { store.save(snapshot, ticket) }
                persistenceVersion.value += 1
            }
        }
        persistenceScope.launch {
            for ((store, preferences, ticket) in preferencesQueue) {
                val result = runCatching { store.saveRuntimePreferences(preferences, ticket) }
                if (result.isFailure) runtimePersistenceFailed.value = true
                else if (result.getOrThrow() == false) {
                    // Do not replay a deleted conversation. Tightening the device privacy
                    // preference is safe across the revision change; relaxing it is not.
                    if (!preferences.localOnly || runCatching { store.persistPrivacyEnabled() }.isFailure)
                        runtimePersistenceFailed.value = true
                }
            }
        }
    }
    fun enqueueSnapshot(store: ConversationStore, snapshot: ChatConversation, ticket: Long) {
        check(persistenceQueue.trySend(Triple(store, snapshot, ticket)).isSuccess)
    }
    fun enqueuePreferences(store: ConversationStore, preferences: AssistantRuntimePreferences, ticket: Long) {
        check(preferencesQueue.trySend(Triple(store, preferences, ticket)).isSuccess)
    }
    val turns = mutableStateListOf<ConversationTurn>()
    var sessionId by mutableStateOf(java.util.UUID.randomUUID().toString())
    var personal by mutableStateOf(false)
    var modelOrigin by mutableStateOf<String?>(null)
}


/** Persist only completed replies, excluding unfinished tool calls and placeholders. */
internal fun toStoredMessages(turns: List<ConversationTurn>): List<ChatMessage> = turns
    .filter { it.role != "assistant" || (it.committed && (it.text.isNotBlank() || it.reasoning.isNotBlank() || it.results.values.any { pair -> pair.second != null })) }
    .map { turn ->
        // Keep the newest eligible cards and compact indices only for snapshots
        // with cards outside the range supported by existing conversation files.
        val recentCards = turn.results.entries.sortedByDescending { it.key }.asSequence()
            .mapNotNull { (index, pair) ->
                encodeCard(index.coerceAtMost(MAX_STORED_TOOL_CARDS), pair.first, pair.second)
                    ?.let { IndexedValue(index, it) }
            }
            .take(MAX_STORED_TOOL_CARDS)
            .toList()
            .asReversed()
        val compact = recentCards.any { it.index > MAX_STORED_TOOL_CARDS }
        val cards = recentCards.mapIndexed { index, entry ->
            if (compact) entry.value.copy(index = index) else entry.value
        }
        ChatMessage(turn.role, turn.text.take(100_000), turn.reasoning.take(100_000),
            cards,
            usage = turn.usage, lastPrompt = turn.lastPrompt, lastCompletion = turn.lastCompletion,
            reasoningSeconds = turn.reasoningSeconds, usageModel = turn.usageModel)
    }.takeLast(200)

/** The model sees complete nonempty messages only; local-only personal turns stay local. */
internal fun toModelHistory(turns: List<ConversationTurn>, localOnly: Boolean): List<AgentMessage> = turns
    .filter { it.text.isNotBlank() && (it.role != "assistant" || it.committed) && (!localOnly || !it.personal) }
    .map { AgentMessage(it.role, it.text, it.personal) }

internal fun assistantToolIsRunning(activeTools: Set<Int>, index: Int): Boolean = index in activeTools
internal fun assistantRunningToolIds(results: Map<Int, Pair<ToolCall, ToolResult<JsonObject>?>>, activeTools: Set<Int>): List<String> =
    results.filter { (index, pair) -> pair.second == null && assistantToolIsRunning(activeTools, index) }.values.map { it.first.id }
