package com.upcpocket.app.lostfound

import android.content.Context
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.platform.crypto.KeystoreAesGcmCrypto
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

const val LOST_FOUND_KEY_ALIAS = "upcpocket.lost-found.v1"

@Serializable
private data class MyPostsEnvelope(
    val version: Int = 2,
    val items: List<LostFoundMyPostRecord> = emptyList(),
)

/**
 * Stores anonymous manageToken records encrypted with an isolated Android Keystore AES-256-GCM
 * key in noBackupFilesDir/lost-found/my-posts-v2.enc. Migrates legacy plaintext my-posts-v1.json
 * once and removes it only after encrypted persistence succeeds.
 * Independent from school accounts; never cleared when changing or removing school credentials.
 */
class LostFoundLocalStore(
    private val file: File,
    private val crypto: ByteCrypto,
    private val legacyPlainFile: File? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxRecords: Int = 50,
) {
    constructor(context: Context) : this(
        file = File(context.applicationContext.noBackupFilesDir, "lost-found/my-posts-v2.enc"),
        crypto = KeystoreAesGcmCrypto(LOST_FOUND_KEY_ALIAS),
        legacyPlainFile = File(context.applicationContext.noBackupFilesDir, "lost-found/my-posts-v1.json"),
    )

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
        if (file.isFile) {
            val decrypted = runCatching { crypto.decrypt(file.readBytes()) }.getOrNull()
            if (decrypted == null) {
                runCatching { file.delete() }
                return emptyList()
            }
            val parsed = try {
                val raw = String(decrypted, StandardCharsets.UTF_8)
                runCatching { json.decodeFromString<MyPostsEnvelope>(raw).items }.getOrNull()
            } finally {
                decrypted.fill(0)
            }
            if (parsed == null) {
                runCatching { file.delete() }
                return emptyList()
            }
            deleteLegacyIfExists()
            return parsed
        }
        val legacy = legacyPlainFile ?: return emptyList()
        if (!legacy.isFile) return emptyList()
        val parsedLegacy = runCatching {
            val raw = legacy.readText(StandardCharsets.UTF_8)
            json.decodeFromString<MyPostsEnvelope>(raw).items
        }.getOrNull()
        if (parsedLegacy == null) {
            runCatching { legacy.delete() }
            return emptyList()
        }
        if (parsedLegacy.isEmpty()) {
            runCatching { legacy.delete() }
            return emptyList()
        }
        if (writeAllLocked(parsedLegacy)) {
            deleteLegacyIfExists()
        }
        return parsedLegacy
    }

    private fun writeAllLocked(items: List<LostFoundMyPostRecord>): Boolean {
        if (items.isEmpty()) {
            runCatching { if (file.exists()) file.delete() }
            if (!file.exists()) {
                deleteLegacyIfExists()
                return true
            }
            // If deletion failed, fall through and overwrite with an encrypted empty envelope.
        }
        val parent = file.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, "${file.name}.tmp")
        val plain = json.encodeToString(MyPostsEnvelope(version = 2, items = items))
            .toByteArray(StandardCharsets.UTF_8)
        val cipher = runCatching { crypto.encrypt(plain) }.getOrNull() ?: run {
            plain.fill(0)
            return false
        }
        if (cipher !== plain) plain.fill(0)
        return try {
            val parent = file.parentFile ?: return false
            if (!parent.exists() && !parent.mkdirs()) return false
            FileOutputStream(tmp).use { out ->
                out.write(cipher)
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
            deleteLegacyIfExists()
            true
        } catch (_: Exception) {
            tmp.delete()
            false
        }
    }

    private fun deleteLegacyIfExists() {
        val legacy = legacyPlainFile ?: return
        if (legacy.exists()) {
            runCatching { legacy.delete() }
        }
    }
}
