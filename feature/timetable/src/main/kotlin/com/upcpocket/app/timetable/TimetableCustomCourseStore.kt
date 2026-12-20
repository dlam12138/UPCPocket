package com.upcpocket.app.timetable

import android.content.Context
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class CustomCoursesFile(
    val format: String = TimetableStorage.CUSTOM_COURSES_FORMAT,
    val version: Int = TimetableStorage.VERSION,
    val courses: List<CustomTimetableCourse> = emptyList(),
)

/**
 * 本机自定义课程存储。
 *
 * 与官方课表缓存（`timetable-cache-v1.json`）严格分离，不绑定学校账号，
 * 换号/删号/改密均保留；不进入系统备份。
 */
class TimetableCustomCourseStore internal constructor(private val directory: File?) {
    constructor(context: Context) : this(TimetableStorage.directory(context.applicationContext))

    companion object {
        fun inMemory(): TimetableCustomCourseStore = TimetableCustomCourseStore(null)
    }

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }
    private val file = directory?.let { File(it, TimetableStorage.CUSTOM_COURSES_FILE) }
    private val lock = Any()
    private var loaded = false
    private var cache: List<CustomTimetableCourse> = emptyList()

    fun load(): List<CustomTimetableCourse> = synchronized(lock) {
        if (directory == null) {
            return@synchronized cache
        }
        val target = file ?: return@synchronized emptyList()
        if (!target.exists()) {
            cache = emptyList()
            loaded = true
            return@synchronized emptyList()
        }
        val bytes = TimetableStorage.readAtomic(target, TimetableStorage.MAX_CUSTOM_COURSES_BYTES)
            ?: return@synchronized emptyList()
        val parsed = try {
            val envelope = json.decodeFromString(
                CustomCoursesFile.serializer(),
                bytes.toString(Charsets.UTF_8),
            )
            if (envelope.format != TimetableStorage.CUSTOM_COURSES_FORMAT ||
                envelope.version != TimetableStorage.VERSION
            ) {
                emptyList()
            } else {
                envelope.courses
                    .distinctBy { it.id }
                    .take(TimetableStorage.MAX_CUSTOM_COURSES)
            }
        } catch (_: Exception) {
            emptyList()
        }
        cache = parsed
        loaded = true
        parsed
    }

    fun hasAny(): Boolean = synchronized(lock) {
        if (loaded || directory == null) {
            cache.isNotEmpty()
        } else {
            load().isNotEmpty()
        }
    }

    fun upsert(course: CustomTimetableCourse): Boolean = synchronized(lock) {
        val current = if (directory == null || loaded) cache else load()
        val existingIndex = current.indexOfFirst { it.id == course.id }
        val next = if (existingIndex >= 0) {
            current.toMutableList().apply { set(existingIndex, course) }
        } else {
            if (current.size >= TimetableStorage.MAX_CUSTOM_COURSES) return@synchronized false
            current + course
        }
        saveLocked(next)
    }

    fun update(
        courseId: String,
        transform: (CustomTimetableCourse) -> CustomTimetableCourse?,
    ): Boolean = synchronized(lock) {
        val current = if (directory == null || loaded) cache else load()
        val existingIndex = current.indexOfFirst { it.id == courseId }
        if (existingIndex < 0) return@synchronized false
        val updated = transform(current[existingIndex])
        val next = if (updated == null) {
            current.filterNot { it.id == courseId }
        } else {
            current.toMutableList().apply { set(existingIndex, updated) }
        }
        saveLocked(next)
    }

    fun delete(courseId: String): Boolean = synchronized(lock) {
        val current = if (directory == null || loaded) cache else load()
        val next = current.filterNot { it.id == courseId }
        if (next.size == current.size) return@synchronized false
        saveLocked(next)
    }

    fun clear(): Boolean = synchronized(lock) {
        val ok = if (directory == null) {
            true
        } else {
            TimetableStorage.deleteAtomic(directory, TimetableStorage.CUSTOM_COURSES_FILE)
        }
        if (ok) {
            cache = emptyList()
            loaded = true
        }
        ok
    }

    private fun saveLocked(courses: List<CustomTimetableCourse>): Boolean {
        if (directory == null) {
            cache = courses
            loaded = true
            return true
        }
        val target = file ?: return false
        return try {
            val bytes = json.encodeToString(
                CustomCoursesFile.serializer(),
                CustomCoursesFile(courses = courses),
            ).toByteArray(Charsets.UTF_8)
            if (bytes.size > TimetableStorage.MAX_CUSTOM_COURSES_BYTES) return false
            val ok = TimetableStorage.writeAtomic(target, bytes)
            if (ok) {
                cache = courses
                loaded = true
            }
            ok
        } catch (_: Exception) {
            false
        }
    }
}
