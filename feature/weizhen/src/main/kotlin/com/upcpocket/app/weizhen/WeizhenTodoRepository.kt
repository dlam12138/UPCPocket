package com.upcpocket.app.weizhen

import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.blocksPersonalSessions
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class ManualCourseTodo(val id: String, val title: String, val dueAt: Long?)

internal data class ObservedCourseSummary(
    val courseId: String,
    val title: String,
    val unfinished: Int,
    val observedTotal: Int?,
) {
    fun isValid(): Boolean = courseId.matches(COURSE_ID) &&
        title.isNotBlank() && title.length <= MAX_TITLE_LENGTH && unfinished in 0..2_000 &&
        (observedTotal == null || observedTotal in unfinished.coerceAtLeast(1)..2_000)

    private companion object {
        val COURSE_ID = Regex("[A-Za-z0-9:_-]{1,96}")
    }
}

internal data class CourseProgress(val summary: ObservedCourseSummary, val observedAt: Long)

internal data class CourseProgressSnapshot(
    val courses: List<CourseProgress> = emptyList(),
    val hidden: Set<String> = emptySet(),
) {
    val visible: List<CourseProgress> get() = courses.filterNot { it.summary.courseId in hidden }

    /** Update only what this scan observed. Unread entries keep their own earlier timestamp. */
    fun observeBatch(rows: List<ObservedCourseSummary>, observedAt: Long): CourseProgressSnapshot? {
        if (observedAt <= 0 || rows.isEmpty() || rows.size > 80 || rows.any { !it.isValid() } ||
            rows.distinctBy(ObservedCourseSummary::courseId).size != rows.size
        ) return null
        val updated = courses.associateBy { it.summary.courseId }.toMutableMap()
        rows.forEach { updated[it.courseId] = CourseProgress(it, observedAt) }
        if (updated.size > MAX_COURSES) return null
        return copy(courses = updated.values.toList())
    }
}

internal data class WeizhenTodoSnapshot(
    val manual: List<ManualCourseTodo>?,
    val progress: CourseProgressSnapshot?,
)

internal class WeizhenTodoRepository(
    val account: SchoolAccountReferenceReader,
    noBackupDir: File,
) {
    private val files = WeizhenTodoFiles(noBackupDir)
    private val lock = Any()

    fun isCurrent(owner: SchoolAccountReference): Boolean {
        val state = account.state.value
        return state.isCredentialSaved && !state.blocksPersonalSessions && state.generation == owner.credentialGeneration &&
            account.accountReference.value == owner
    }

    suspend fun load(owner: SchoolAccountReference): WeizhenTodoSnapshot? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!isCurrent(owner)) return@synchronized null
            val snapshot = WeizhenTodoSnapshot(files.manual(owner.accountId), files.progress(owner.accountId))
            snapshot.takeIf { isCurrent(owner) }
        }
    }

    suspend fun add(owner: SchoolAccountReference, title: String, dueAt: Long?): Boolean =
        editManual(owner) { current ->
            val cleaned = title.trim()
            if (cleaned.isEmpty() || cleaned.length > MAX_TITLE_LENGTH || current.size >= MAX_MANUAL) null
            else current + ManualCourseTodo(UUID.randomUUID().toString(), cleaned, dueAt)
        }

    suspend fun remove(owner: SchoolAccountReference, id: String): Boolean =
        editManual(owner) { current -> current.filterNot { it.id == id } }

    private suspend fun editManual(
        owner: SchoolAccountReference,
        edit: (List<ManualCourseTodo>) -> List<ManualCourseTodo>?,
    ): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!isCurrent(owner)) return@synchronized false
            val current = files.manual(owner.accountId) ?: return@synchronized false
            val next = edit(current) ?: return@synchronized false
            next == current || files.writeManual(owner.accountId, next) {
                ensureActive()
                isCurrent(owner)
            }
        }
    }

    suspend fun hide(owner: SchoolAccountReference, courseId: String): Boolean =
        editProgress(owner) { current ->
            if (current.courses.none { it.summary.courseId == courseId }) current
            else current.copy(hidden = current.hidden + courseId)
        }

    suspend fun restoreHidden(owner: SchoolAccountReference): Boolean =
        editProgress(owner) { it.copy(hidden = emptySet()) }

    suspend fun saveObservations(owner: SchoolAccountReference, rows: List<ObservedCourseSummary>): Boolean =
        editProgress(owner) { it.observeBatch(rows, System.currentTimeMillis()) }

    private suspend fun editProgress(
        owner: SchoolAccountReference,
        edit: (CourseProgressSnapshot) -> CourseProgressSnapshot?,
    ): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!isCurrent(owner)) return@synchronized false
            val current = files.progress(owner.accountId) ?: return@synchronized false
            val next = edit(current) ?: return@synchronized false
            next == current || files.writeProgress(owner.accountId, next) {
                ensureActive()
                isCurrent(owner)
            }
        }
    }

    suspend fun clearProgress(): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) { files.clearProgress() }
    }

}

internal class WeizhenTodoFiles(noBackupDir: File) {
    private val directory = File(noBackupDir, "weizhen")
    private val progressFile = File(directory, "progress-v1.json")

    fun progress(owner: SchoolAccountId): CourseProgressSnapshot? =
        read(progressFile, CourseProgressSnapshot()) { json ->
            require(json.getInt("v") == 1)
            if (json.getString("owner") != owner.value) return@read CourseProgressSnapshot()
            val courses = json.getJSONArray("courses").rows(MAX_COURSES) { row ->
                val data = ObservedCourseSummary(
                    courseId = row.getString("id"),
                    title = row.getString("title"),
                    unfinished = row.getInt("unfinished"),
                    observedTotal = if (row.isNull("total")) null else row.getInt("total"),
                )
                val at = row.getLong("observedAt")
                require(data.isValid() && at > 0)
                CourseProgress(data, at)
            }
            val ids = courses.map { it.summary.courseId }.toSet()
            require(ids.size == courses.size)
            val hidden = json.getJSONArray("hidden")
            require(hidden.length() <= MAX_COURSES)
            val hiddenIds = (0 until hidden.length()).map(hidden::getString).toSet()
            require(ids.containsAll(hiddenIds))
            CourseProgressSnapshot(courses, hiddenIds)
        }

    fun writeProgress(owner: SchoolAccountId, snapshot: CourseProgressSnapshot, canCommit: () -> Boolean): Boolean {
        val courses = JSONArray()
        snapshot.courses.forEach { progress ->
            val row = progress.summary
            courses.put(
                JSONObject().put("id", row.courseId).put("title", row.title).put("unfinished", row.unfinished)
                    .put("total", row.observedTotal).put("observedAt", progress.observedAt),
            )
        }
        val json = JSONObject().put("v", 1).put("owner", owner.value).put("courses", courses)
            .put("hidden", JSONArray(snapshot.hidden.toList()))
        return write(progressFile, json, canCommit)
    }

    fun manual(owner: SchoolAccountId): List<ManualCourseTodo>? =
        read(manualFile(owner), emptyList()) { json ->
            require(json.getInt("v") == 1)
            json.getJSONArray("tasks").rows(MAX_MANUAL) { row ->
                val id = row.getString("id")
                val title = row.getString("title")
                require(UUID.fromString(id).toString() == id && title.isNotBlank() && title.length <= MAX_TITLE_LENGTH)
                ManualCourseTodo(id, title, if (row.isNull("dueAt")) null else row.getLong("dueAt"))
            }.also { rows -> require(rows.distinctBy(ManualCourseTodo::id).size == rows.size) }
        }

    fun writeManual(owner: SchoolAccountId, rows: List<ManualCourseTodo>, canCommit: () -> Boolean): Boolean {
        val tasks = JSONArray()
        rows.forEach { row ->
            tasks.put(JSONObject().put("id", row.id).put("title", row.title).put("dueAt", row.dueAt))
        }
        return write(manualFile(owner), JSONObject().put("v", 1).put("tasks", tasks), canCommit)
    }

    fun clearProgress(): Boolean = runCatching {
        Files.deleteIfExists(progressFile.toPath())
        Files.deleteIfExists(progressFile.pending().toPath())
        true
    }.getOrDefault(false)

    private fun manualFile(owner: SchoolAccountId) = File(directory, "manual-${owner.value}-v1.json")

    private fun <T> read(file: File, missing: T, decode: (JSONObject) -> T): T? = try {
        val bytes = file.inputStream().use { input ->
            require(input.channel.size() in 1..MAX_BYTES.toLong())
            input.readBytes()
        }
        decode(JSONObject(bytes.toString(Charsets.UTF_8)))
    } catch (_: FileNotFoundException) {
        missing.takeUnless { file.exists() }
    } catch (_: Exception) {
        null
    }

    private fun write(file: File, json: JSONObject, canCommit: () -> Boolean): Boolean {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BYTES || !canCommit()) return false
        val pending = file.pending()
        return try {
            Files.createDirectories(directory.toPath())
            pending.outputStream().use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            if (!canCommit()) return false
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            runCatching { Files.deleteIfExists(pending.toPath()) }
        }
    }

    private fun <T> JSONArray.rows(limit: Int, read: (JSONObject) -> T): List<T> {
        require(length() <= limit)
        return List(length()) { read(getJSONObject(it)) }
    }

    private fun File.pending() = File(directory, "$name.new")
}

internal const val MAX_TITLE_LENGTH = 180
private const val MAX_MANUAL = 500
private const val MAX_COURSES = 500
private const val MAX_BYTES = 512 * 1024
