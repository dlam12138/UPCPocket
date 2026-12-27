package com.upcpocket.app.courseeval

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

private const val MAX_CACHED_TEACHERS = 20

@Serializable
data class CourseEvalMetaCacheEntry(
    val etag: String = "",
    val meta: CourseEvalMeta,
    val cachedAtMs: Long = 0L,
    val defaultTeachers: List<EvalTeacher> = emptyList(),
    val defaultTotalTeachers: Int = 0,
)

/**
 * Bounded local metadata cache storing ETag, public college/term dictionaries,
 * and the default first teacher page (max 20 items) outside backups.
 */
class CourseEvalCacheStore(
    private val file: File,
) {
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun load(): CourseEvalMetaCacheEntry? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.isFile) return@withLock null
            runCatching {
                json.decodeFromString(CourseEvalMetaCacheEntry.serializer(), file.readText(Charsets.UTF_8))
            }.getOrNull()
        }
    }

    suspend fun save(entry: CourseEvalMetaCacheEntry) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val bounded = entry.copy(defaultTeachers = entry.defaultTeachers.take(MAX_CACHED_TEACHERS))
            file.parentFile?.mkdirs()
            val encoded = json.encodeToString(CourseEvalMetaCacheEntry.serializer(), bounded)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
