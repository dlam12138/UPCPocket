package com.upcpocket.app.lostfound

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable
private data class MyPostsEnvelope(
    val version: Int = 1,
    val items: List<LostFoundMyPostRecord> = emptyList(),
)

/**
 * Stores anonymous manageToken records privately in noBackupFilesDir/lost-found/my-posts-v1.json.
 * Independent from school accounts; never cleared when changing or removing school credentials.
 */
class LostFoundLocalStore(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxRecords: Int = 50,
) {
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun loadActive(nowSec: Long): List<LostFoundMyPostRecord> = mutex.withLock {
        withContext(ioDispatcher) {
            val all = readAllLocked()
            val active = all.filter { it.expiresAt > nowSec }
                .sortedByDescending { it.createdAt }
            if (active.size != all.size) {
                writeAllLocked(active)
            }
            active
        }
    }

    suspend fun saveNew(record: LostFoundMyPostRecord, nowSec: Long): List<LostFoundMyPostRecord> =
        mutex.withLock {
            withContext(ioDispatcher) {
                val active = readAllLocked()
                    .filter { it.expiresAt > nowSec && it.id != record.id }
                val next = (listOf(record) + active)
                    .sortedByDescending { it.createdAt }
                    .take(maxRecords)
                writeAllLocked(next)
                next
            }
        }

    suspend fun syncStatuses(
        updates: List<LostFoundMyPostStatusItem>,
        nowSec: Long,
    ): List<LostFoundMyPostRecord> = mutex.withLock {
        withContext(ioDispatcher) {
            val map = updates.associateBy { it.id }
            val current = readAllLocked().filter { it.expiresAt > nowSec }
            val merged = current.mapNotNull { rec ->
                val upd = map[rec.id] ?: return@mapNotNull rec
                if (upd.status == LostFoundPostStatus.EXPIRED) {
                    null
                } else {
                    rec.copy(
                        status = upd.status,
                        expiresAt = if (upd.expiresAt > 0L) upd.expiresAt else rec.expiresAt,
                        reportCount = upd.reportCount,
                    )
                }
            }.sortedByDescending { it.createdAt }
            writeAllLocked(merged)
            merged
        }
    }

    suspend fun markResolved(postId: String, nowSec: Long): List<LostFoundMyPostRecord> =
        mutex.withLock {
            withContext(ioDispatcher) {
                val next = readAllLocked()
                    .filter { it.expiresAt > nowSec }
                    .map { rec ->
                        if (rec.id == postId) rec.copy(status = LostFoundPostStatus.RESOLVED) else rec
                    }
                writeAllLocked(next)
                next
            }
        }

    suspend fun remove(postId: String, nowSec: Long): List<LostFoundMyPostRecord> =
        mutex.withLock {
            withContext(ioDispatcher) {
                val next = readAllLocked()
                    .filter { it.expiresAt > nowSec && it.id != postId }
                writeAllLocked(next)
                next
            }
        }

    private fun readAllLocked(): List<LostFoundMyPostRecord> {
        if (!file.isFile) return emptyList()
        return runCatching {
            val raw = file.readText(StandardCharsets.UTF_8)
            json.decodeFromString<MyPostsEnvelope>(raw).items
        }.getOrDefault(emptyList())
    }

    private fun writeAllLocked(items: List<LostFoundMyPostRecord>) {
        val parent = file.parentFile ?: return
        if (!parent.exists() && !parent.mkdirs()) return
        val tmp = File(parent, "${file.name}.tmp")
        val content = json.encodeToString(MyPostsEnvelope(version = 1, items = items))
        try {
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(StandardCharsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: Exception) {
                Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (_: Exception) {
            tmp.delete()
        }
    }
}
