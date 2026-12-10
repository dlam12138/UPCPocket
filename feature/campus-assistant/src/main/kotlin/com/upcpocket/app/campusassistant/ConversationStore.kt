package com.upcpocket.app.campusassistant

import android.content.Context
import android.util.AtomicFile
import androidx.annotation.VisibleForTesting
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.platform.crypto.KeystoreAesGcmCrypto
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import com.upcpocket.app.mcp.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

internal const val MAX_STORED_TOOL_CARDS = 100

/** Persisted conversation text; credentials and model keys must never be placed here. */
@Serializable
data class ChatMessage(val role: String, val content: String, val reasoning: String = "", val cards: List<ChatToolCard> = emptyList(),
    val usage: TokenUsage? = null, val lastPrompt: Long? = null, val lastCompletion: Long? = null, val reasoningSeconds: Long? = null,
    val usageModel: String? = null)

@Serializable
data class ChatToolSource(val id: String, val link: String? = null, val coverage: String, val queriedAt: String,
    val fetchedAt: String? = null, val publishedAt: String? = null, val measuredAt: String? = null, val cacheState: String)

@Serializable
data class ChatToolCard(val index: Int, val toolId: String, val arguments: JsonObject,
    val kind: String, val data: JsonObject? = null, val source: ChatToolSource? = null,
    val error: String? = null, val recovery: String? = null, val fields: List<String> = emptyList())

private val cardArguments = mapOf(
    "calendar.query" to setOf("date", "termId", "keyword"), "directory.search" to setOf("office"),
    "curriculum.search" to setOf("query", "cohort"),
    "curriculum.plan" to setOf("majorId", "cohort", "semester", "requiredOnly", "direction", "courseQuery"),
    "grades.read" to setOf("term", "courseQuery", "passedOnly", "includeCourses"),
    "classroom.free" to setOf("campus", "date", "periods", "building"),
    "library.availability" to setOf("library", "date"), "timetable.day" to setOf("date"),
    "card.balance" to emptySet(), "power.dorm" to setOf("meterKind"),
    "library.my_reservations" to emptySet(), "laundry.status" to emptySet(),
)
private val cardFields = mapOf(
    "directory.search" to setOf("单位", "教师", "名称", "办公室", "地点", "办公电话", "核对日期", "姓名", "学院", "部门", "职称", "官方主页", "来源"),
    "classroom.free" to setOf("楼栋", "名称", "教室"),
    "library.availability" to setOf("房间", "名称", "楼层", "容量", "已用", "开放时段", "统计", "页数"),
    "library.my_reservations" to setOf("预约", "日期", "时间", "位置", "状态"),
    "timetable.day" to setOf("日期", "课程", "课程名称", "地点", "开始节", "结束节", "教师"),
    "card.balance" to setOf("余额", "卡内余额", "过渡余额"), "power.dorm" to setOf("所选宿舍", "表计", "剩余电量", "抄表时间"),
    "laundry.status" to emptySet(),
)

private fun safeCardElement(value: JsonElement, fields: Set<String>): JsonElement = when (value) {
    is JsonObject -> JsonObject(value.filterKeys { it in fields }.mapValues { safeCardElement(it.value, fields) })
    is JsonArray -> JsonArray(value.take(100).map { safeCardElement(it, fields) })
    is JsonPrimitive -> if (value.isString) JsonPrimitive(if (sensitiveText(value.content, "")) "[已隐藏敏感信息]" else value.content.take(512)) else value
}

private fun safeCardData(id: String, data: JsonObject): JsonObject =
    reviewedAcademicToolData(id, data) ?: safeCardElement(data, cardFields.getValue(id)).jsonObject

private fun sensitiveCardArguments(call: ToolCall): Boolean {
    val majorId = (call.arguments["majorId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val checked = if (call.id == "curriculum.plan" && majorId != null && isPublicMajorId(majorId)) {
        JsonObject(call.arguments - "majorId")
    } else call.arguments
    return sensitiveText(checked.toString(), "")
}

private fun encodeSourceTime(value: SourceTime?): String? = when (value) {
    is SourceTime.At -> "I:${value.value}"
    is SourceTime.On -> "D:${value.value}"
    null -> null
}
private fun decodeSourceTime(value: String?): SourceTime? = when {
    value == null -> null
    value.startsWith("I:") -> SourceTime.At(Instant.parse(value.substring(2)))
    value.startsWith("D:") -> SourceTime.On(LocalDate.parse(value.substring(2)))
    else -> error("invalid source time")
}
private fun safeSourceString(value: String): String = if (sensitiveText(value, "")) "[已隐藏敏感信息]" else value.take(512)
internal fun approvedToolSourceLink(toolId: String, link: URI?): URI? = link?.takeIf {
    it.toString() in OFFICIAL_SOURCE_URLS ||
        (toolId == "curriculum.plan" && it.scheme.equals("https", ignoreCase = true) &&
            it.rawUserInfo == null && it.port == -1 &&
            it.host?.let { host -> host.equals("upc.edu.cn", true) || host.endsWith(".upc.edu.cn", true) } == true)
}

private fun sourceSnapshot(toolId: String, source: ToolSource) = ChatToolSource(safeSourceString(source.sourceId),
    approvedToolSourceLink(toolId, source.officialLink)?.toString(), safeSourceString(source.coverage),
    source.queriedAt.toString(), source.fetchedAt?.toString(), encodeSourceTime(source.publishedAt),
    encodeSourceTime(source.measuredAt), source.cacheState.name)
private fun sourceRestore(toolId: String, source: ChatToolSource) = ToolSource(safeSourceString(source.id),
    approvedToolSourceLink(toolId, source.link?.let { runCatching { URI(it) }.getOrNull() }), safeSourceString(source.coverage),
    Instant.parse(source.queriedAt), source.fetchedAt?.let(Instant::parse), decodeSourceTime(source.publishedAt),
    decodeSourceTime(source.measuredAt), CacheState.valueOf(source.cacheState))

/** Persist only recognized tools and explicit business fields. In-flight calls are not persisted. */
internal fun encodeCard(index: Int, call: ToolCall, result: ToolResult<JsonObject>?): ChatToolCard? {
    val args = cardArguments[call.id] ?: return null
    if (index !in 0..100 || result == null || call.arguments.keys.any { it !in args }) return null
    if (call.arguments.toString().length > 4096 || sensitiveCardArguments(call)) return null
    // Only simple schema-shaped values are accepted; nested hidden parameters cannot be persisted.
    if (call.arguments.any { (key, value) -> if (key == "periods") value !is JsonArray || value.any { it !is JsonPrimitive || it.intOrNull == null } else value !is JsonPrimitive }) return null
    return when (result) {
        is ToolResult.Value -> ChatToolCard(index, call.id, call.arguments, "value",
            safeCardData(call.id, result.data), sourceSnapshot(call.id, result.source), result.degradedBy?.name)
        is ToolResult.Empty -> ChatToolCard(index, call.id, call.arguments, "empty", source = sourceSnapshot(call.id, result.source))
        is ToolResult.NeedInput -> ChatToolCard(index, call.id, call.arguments, "need_input", fields = result.fields.map { it.name })
        is ToolResult.Unavailable -> ChatToolCard(index, call.id, call.arguments, "unavailable", source = result.source?.let { sourceSnapshot(call.id, it) },
            error = result.error.name, recovery = result.recovery?.name)
    }
}

/** Unknown or malformed historical records are ignored, not executed or shown as valid. */
internal fun decodeCard(card: ChatToolCard): Pair<Int, Pair<ToolCall, ToolResult<JsonObject>?>>? = runCatching {
    val args = cardArguments[card.toolId] ?: return null
    require(card.index in 0..100 && card.arguments.keys.all { it in args } && card.arguments.toString().length <= 4096)
    require(card.arguments.all { (key, value) -> if (key == "periods") value is JsonArray && value.all { it is JsonPrimitive && it.intOrNull != null } else value is JsonPrimitive })
    val call = ToolCall(card.toolId, card.arguments)
    require(!sensitiveCardArguments(call))
    val result: ToolResult<JsonObject> = when (card.kind) {
        "value" -> ToolResult.Value(safeCardData(card.toolId, requireNotNull(card.data)),
            sourceRestore(card.toolId, requireNotNull(card.source)), card.error?.let(ToolError::valueOf))
        "empty" -> ToolResult.Empty(sourceRestore(card.toolId, requireNotNull(card.source)))
        "need_input" -> ToolResult.NeedInput(card.fields.map(InputField::valueOf).toSet())
        "unavailable" -> ToolResult.Unavailable(ToolError.valueOf(requireNotNull(card.error)),
            card.source?.let { sourceRestore(card.toolId, it) }, card.recovery?.let(RecoveryAction::valueOf))
        else -> error("unknown card")
    }
    card.index to (call to result)
}.getOrNull()

@Serializable
data class ChatConversation(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
    val containsPersonal: Boolean = false,
    val updatedAtEpochMillis: Long = 0,
    val modelOrigin: String? = null,
)

@Serializable
private data class ConversationFile(val version: Int = 1, val conversations: List<ChatConversation> = emptyList())

@Serializable
internal data class AssistantRuntimeChoice(val modelId: String, val thinkingLevel: String, val origin: String? = null)

@Serializable
internal data class AssistantRuntimePreferences(
    val version: Int = 1,
    val localOnly: Boolean = false,
    val activeId: String? = null,
    val choices: Map<String, AssistantRuntimeChoice> = emptyMap(),
)

/**
 * Encrypted, private, no-backup conversations. Callers must mark a conversation personal
 * before any personal result or a response derived from it can be persisted. A generation
 * ticket captured before a request prevents its late completion from undoing a deletion.
 * All methods are synchronous; call them from an IO dispatcher.
 */
class ConversationStore @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE) constructor(
    file: File,
    private val crypto: ByteCrypto,
    private val atomicFile: AtomicFile = AtomicFile(file),
    private val runtimeFile: AtomicFile = AtomicFile(File(file.parentFile, "runtime-v1.enc")),
) {
    private val path = file.absoluteFile.normalize().path
    private val gate = gateFor(path)
    private val json = Json { ignoreUnknownKeys = false }
    private val privacyPendingFile = File(file.parentFile, "runtime-privacy-pending")
    private val personalCleanupPendingFile = File(file.parentFile, "personal-cleanup-pending")

    constructor(context: Context) : this(
        File(context.noBackupFilesDir, "campus-assistant/conversations-v1.enc"),
        KeystoreAesGcmCrypto("upcpocket.campus-assistant-conversations.v1"),
    )

    fun revision(): Long = synchronized(gate) { gate.revision }

    fun load(): List<ChatConversation> = synchronized(gate) {
        check(!personalCleanupPendingFile.exists()) { "个人会话清理未完成" }
        read().conversations
    }

    /** Returns false when cleanup/deletion happened after the caller captured its ticket. */
    fun save(conversation: ChatConversation, expectedRevision: Long): Boolean = synchronized(gate) {
        if (expectedRevision != gate.revision) return@synchronized false
        if (personalCleanupPendingFile.exists()) return@synchronized false
        validate(conversation)
        val existing = read().conversations
        val previous = existing.firstOrNull { it.id == conversation.id }
        if (previous != null && previous.modelOrigin != conversation.modelOrigin) return@synchronized false
        // Once personal, always personal until the entire conversation is deleted.
        val hasPersonalCards = conversation.messages.any { message -> message.cards.any { personalTool(it.toolId) } }
        val value = if (previous?.containsPersonal == true || hasPersonalCards) conversation.copy(containsPersonal = true) else conversation
        val retained = (listOf(value) + existing.filterNot { it.id == value.id }).take(MAX_CONVERSATIONS)
        write(ConversationFile(conversations = retained))
        val preferences = readRuntime()
        val allowed = retained.map { it.id }.toSet() + listOfNotNull(preferences.activeId)
        writeRuntime(preferences.copy(choices = preferences.choices.filterKeys { it in allowed }))
        true
    }

    fun delete(id: String) = synchronized(gate) {
        gate.revision++
        val existing = read()
        write(existing.copy(conversations = existing.conversations.filterNot { it.id == id }))
        val prefs = readRuntime()
        writeRuntime(prefs.copy(activeId = prefs.activeId?.takeUnless { it == id }, choices = prefs.choices - id))
    }

    fun clear() = synchronized(gate) {
        gate.revision++
        atomicFile.delete()
        check(!atomicFile.baseFile.exists() && !File(atomicFile.baseFile.path + ".bak").exists() &&
            !File(atomicFile.baseFile.path + ".new").exists()) { "无法清除会话" }
        val prefs = readRuntime()
        writeRuntime(prefs.copy(activeId = null, choices = emptyMap()))
    }

    /** Failure propagates to the account cleanup gate. */
    fun clearPersonal() = synchronized(gate) {
        gate.revision++
        writePendingFile(personalCleanupPendingFile)
        val existing = read()
        val retained = existing.conversations.filterNot { it.containsPersonal }
        if (retained.size != existing.conversations.size) write(existing.copy(conversations = retained))
        // Also reconcile after a previous attempt removed conversations but failed before
        // updating the separate encrypted preferences file.
        val validIds = retained.map { it.id }.toSet()
        val prefs = readRuntime()
        val cleaned = prefs.copy(activeId = prefs.activeId?.takeIf { it in validIds },
            choices = prefs.choices.filterKeys { it in validIds })
        if (cleaned != prefs) writeRuntime(cleaned)
        check(personalCleanupPendingFile.delete()) { "无法完成个人会话清理" }
    }

    internal fun runtimePreferences(): AssistantRuntimePreferences = synchronized(gate) {
        check(!personalCleanupPendingFile.exists()) { "个人会话清理未完成" }
        readRuntime()
    }

    /** Durable before an opt-in is queued: a process interruption must not restore a weaker setting. */
    internal fun markPrivacyPending() = synchronized(gate) {
        writePendingFile(privacyPendingFile)
    }

    private fun writePendingFile(file: File) {
        val parent = file.parentFile
        check(parent?.mkdirs() == true || parent?.isDirectory == true)
        FileOutputStream(file).use { stream -> stream.write(1); stream.fd.sync() }
    }

    /** A stale conversation revision may still safely tighten the global policy, without replaying choices. */
    internal fun persistPrivacyEnabled() = synchronized(gate) {
        writeRuntime(readRuntime().copy(localOnly = true))
    }

    internal fun saveRuntimePreferences(value: AssistantRuntimePreferences, expectedRevision: Long): Boolean = synchronized(gate) {
        if (expectedRevision != gate.revision) return@synchronized false
        if (personalCleanupPendingFile.exists()) return@synchronized false
        require(value.version == 1 && value.choices.size <= MAX_CONVERSATIONS + 1)
        require(value.activeId == null || value.activeId.length in 1..128)
        value.choices.forEach { (id, choice) ->
            require(id.length in 1..128 && choice.modelId.length <= 128 && choice.modelId.none(Char::isISOControl))
            require(choice.thinkingLevel in ThinkingLevel.entries.map { it.name })
            require(choice.origin == null || choice.origin == httpsUrl(choice.origin).origin())
        }
        val allowed = read().conversations.map { it.id }.toSet() + listOfNotNull(value.activeId)
        writeRuntime(value.copy(choices = value.choices.filterKeys { it in allowed }))
        true
    }

    private fun readRuntime(): AssistantRuntimePreferences {
        val base = runtimeFile.baseFile
        // AtomicFile restores a legacy backup during read. An interrupted new write has an
        // unknown privacy value, so do not silently fall back to the previous weaker value.
        check(!File(base.path + ".new").exists()) { "本机隐私偏好写入未完成" }
        if (!base.exists() && !File(base.path + ".bak").exists()) {
            return AssistantRuntimePreferences(localOnly = privacyPendingFile.exists())
        }
        val plain = crypto.decrypt(runtimeFile.readFully())
        return try {
            json.decodeFromString<AssistantRuntimePreferences>(plain.toString(Charsets.UTF_8))
                .also { require(it.version == 1) }
                .let { if (privacyPendingFile.exists()) it.copy(localOnly = true) else it }
        }
        finally { plain.fill(0) }
    }

    private fun writeRuntime(value: AssistantRuntimePreferences) {
        val plain = json.encodeToString(value).toByteArray(Charsets.UTF_8)
        val encrypted = try { crypto.encrypt(plain) } finally { plain.fill(0) }
        try {
            val parent = runtimeFile.baseFile.parentFile
            check(parent?.mkdirs() == true || parent?.isDirectory == true)
            val stream = runtimeFile.startWrite()
            try { stream.write(encrypted); runtimeFile.finishWrite(stream) }
            catch (e: Exception) { runtimeFile.failWrite(stream); throw e }
            if (value.localOnly && privacyPendingFile.exists()) {
                check(privacyPendingFile.delete()) { "无法完成本机隐私偏好保存" }
            }
        } finally { encrypted.fill(0) }
    }

    private fun read(): ConversationFile {
        val base = atomicFile.baseFile
        check(!File(base.path + ".new").exists()) { "会话写入未完成" }
        if (!base.exists() && !File(base.path + ".bak").exists()) return ConversationFile()
        val plain = crypto.decrypt(atomicFile.readFully())
        return try {
            json.decodeFromString<ConversationFile>(plain.toString(Charsets.UTF_8)).also { file ->
                require(file.version == 1 && file.conversations.size <= MAX_CONVERSATIONS)
                file.conversations.forEach(::validate)
            }
        } finally { plain.fill(0) }
    }

    private fun write(value: ConversationFile) {
        val plain = json.encodeToString(value).toByteArray(Charsets.UTF_8)
        val encrypted = try { crypto.encrypt(plain) } finally { plain.fill(0) }
        try {
            val parent = atomicFile.baseFile.parentFile
            check(parent?.mkdirs() == true || parent?.isDirectory == true)
            val stream = atomicFile.startWrite()
            try { stream.write(encrypted); atomicFile.finishWrite(stream) }
            catch (e: Exception) { atomicFile.failWrite(stream); throw e }
        } finally { encrypted.fill(0) }
    }

    private fun validate(value: ChatConversation) {
        require(value.id.isNotBlank() && value.id.length <= 128 && value.title.length <= 256)
        require(value.modelOrigin == null || value.modelOrigin == httpsUrl(value.modelOrigin).origin())
        require(value.messages.size <= MAX_MESSAGES)
        require(value.messages.all { it.role in setOf("user", "assistant", "tool") && it.content.length <= MAX_MESSAGE_CHARS && it.reasoning.length <= MAX_MESSAGE_CHARS && it.cards.size <= MAX_STORED_TOOL_CARDS })
        require(value.messages.all { message ->
            require(message.usageModel == null || (message.usageModel.length <= 260 && message.usageModel.none(Char::isISOControl)))
            listOfNotNull(message.lastPrompt, message.lastCompletion, message.reasoningSeconds,
                message.usage?.prompt, message.usage?.completion, message.usage?.total,
                message.usage?.reasoning, message.usage?.cacheHit).all { it in 0..1_000_000_000L }
        })
    }

    private class Gate(var revision: Long = 0)
    companion object {
        private const val MAX_CONVERSATIONS = 50
        private const val MAX_MESSAGES = 200
        private const val MAX_MESSAGE_CHARS = 100_000
        private val gates = mutableMapOf<String, Gate>()
        private fun gateFor(path: String): Gate = synchronized(gates) { gates.getOrPut(path) { Gate() } }
        /** Also usable by the host while the assistant plugin is inactive. */
        fun clearPersonal(context: Context) = ConversationStore(context).clearPersonal()
    }
}
