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

sealed interface LostFoundStoreReadResult {
    data class Loaded(val items: List<LostFoundMyPostRecord>) : LostFoundStoreReadResult
    data class Unreadable(val message: String) : LostFoundStoreReadResult
}

sealed interface LostFoundStoreSaveResult {
    data class Saved(val items: List<LostFoundMyPostRecord>) : LostFoundStoreSaveResult
    data class Failed(
        val itemsInMemory: List<LostFoundMyPostRecord>,
        val message: String,
    ) : LostFoundStoreSaveResult
}

/**
 * Stores anonymous manageToken records encrypted with an isolated Android Keystore AES-256-GCM
 * key in noBackupFilesDir/lost-found/my-posts-v2.enc. Migrates legacy plaintext my-posts-v1.json
 * once and removes it only after encrypted persistence succeeds. Unreadable encrypted files are
 * preserved rather than auto-deleted so temporary Keystore issues cannot wipe manage credentials.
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

    suspend fun loadActive(nowSec: Long): LostFoundStoreReadResult = mutex.withLock {
        withContext(ioDispatcher) {
            when (val read = readAllLocked()) {
                is LostFoundStoreReadResult.Unreadable -> read
                is LostFoundStoreReadResult.Loaded -> {
                    val active = read.items.filter { it.expiresAt > nowSec }
                        .sortedByDescending { it.createdAt }
                    if (active.size != read.items.size) {
                        writeAllLocked(active)
                    }
                    LostFoundStoreReadResult.Loaded(active)
                }
            }
        }
    }

    suspend fun saveNew(record: LostFoundMyPostRecord, nowSec: Long): LostFoundStoreSaveResult =
        mutex.withLock {
            withContext(ioDispatcher) {
                when (val read = readAllLocked()) {
                    is LostFoundStoreReadResult.Unreadable -> LostFoundStoreSaveResult.Failed(
                        itemsInMemory = listOf(record),
                        message = "既有本机管理凭证暂时无法读取，为避免覆盖旧记录未写入磁盘",
                    )
                    is LostFoundStoreReadResult.Loaded -> {
                        val active = read.items
                            .filter { it.expiresAt > nowSec && it.id != record.id }
                        val next = (listOf(record) + active)
                            .sortedByDescending { it.createdAt }
                            .take(maxRecords)
                        if (writeAllLocked(next)) {
                            LostFoundStoreSaveResult.Saved(next)
                        } else {
                            LostFoundStoreSaveResult.Failed(
                                itemsInMemory = next,
                                message = "本机加密保存管理凭证失败",
                            )
                        }
                    }
                }
            }
        }

    suspend fun persistRecords(
        records: List<LostFoundMyPostRecord>,
        nowSec: Long,
    ): LostFoundStoreSaveResult = mutex.withLock {
        withContext(ioDispatcher) {
            when (val read = readAllLocked()) {
                is LostFoundStoreReadResult.Unreadable -> LostFoundStoreSaveResult.Failed(
                    itemsInMemory = records,
                    message = "既有本机管理凭证暂时无法读取，请先重试读取或确认重置后再保存",
                )
                is LostFoundStoreReadResult.Loaded -> {
                    val overrideIds = records.mapTo(HashSet()) { it.id }
                    val keptExisting = read.items
                        .filter { it.expiresAt > nowSec && it.id !in overrideIds }
                    val activeIncoming = records.filter { it.expiresAt > nowSec }
                    val merged = (activeIncoming + keptExisting)
                        .distinctBy { it.id }
                        .sortedByDescending { it.createdAt }
                        .take(maxRecords)
                    if (writeAllLocked(merged)) {
                        LostFoundStoreSaveResult.Saved(merged)
                    } else {
                        LostFoundStoreSaveResult.Failed(
                            itemsInMemory = merged,
                            message = "本机加密保存管理凭证失败",
                        )
                    }
                }
            }
        }
    }

    suspend fun syncStatuses(
        updates: List<LostFoundMyPostStatusItem>,
        nowSec: Long,
    ): LostFoundStoreSaveResult = mutex.withLock {
        withContext(ioDispatcher) {
            when (val read = readAllLocked()) {
                is LostFoundStoreReadResult.Unreadable -> LostFoundStoreSaveResult.Failed(
                    itemsInMemory = emptyList(),
                    message = read.message,
                )
                is LostFoundStoreReadResult.Loaded -> {
                    val map = updates.associateBy { it.id }
                    val current = read.items.filter { it.expiresAt > nowSec }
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
                    if (writeAllLocked(merged)) {
                        LostFoundStoreSaveResult.Saved(merged)
                    } else {
                        LostFoundStoreSaveResult.Failed(
                            itemsInMemory = merged,
                            message = "同步状态已获取，但本机更新保存失败",
                        )
                    }
                }
            }
        }
    }

    suspend fun markResolved(postId: String, nowSec: Long): LostFoundStoreSaveResult =
        mutex.withLock {
            withContext(ioDispatcher) {
                when (val read = readAllLocked()) {
                    is LostFoundStoreReadResult.Unreadable -> LostFoundStoreSaveResult.Failed(
                        itemsInMemory = emptyList(),
                        message = read.message,
                    )
                    is LostFoundStoreReadResult.Loaded -> {
                        val next = read.items
                            .filter { it.expiresAt > nowSec }
                            .map { rec ->
                                if (rec.id == postId) rec.copy(status = LostFoundPostStatus.RESOLVED) else rec
                            }
                        if (writeAllLocked(next)) {
                            LostFoundStoreSaveResult.Saved(next)
                        } else {
                            LostFoundStoreSaveResult.Failed(
                                itemsInMemory = next,
                                message = "服务端已标记完成，但本机凭证状态更新失败",
                            )
                        }
                    }
                }
            }
        }

    suspend fun remove(postId: String, nowSec: Long): LostFoundStoreSaveResult =
        mutex.withLock {
            withContext(ioDispatcher) {
                when (val read = readAllLocked()) {
                    is LostFoundStoreReadResult.Unreadable -> LostFoundStoreSaveResult.Failed(
                        itemsInMemory = emptyList(),
                        message = read.message,
                    )
                    is LostFoundStoreReadResult.Loaded -> {
                        val next = read.items
                            .filter { it.expiresAt > nowSec && it.id != postId }
                        if (writeAllLocked(next)) {
                            LostFoundStoreSaveResult.Saved(next)
                        } else {
                            LostFoundStoreSaveResult.Failed(
                                itemsInMemory = next,
                                message = "服务端已删除帖子，但本机凭证清理失败",
                            )
                        }
                    }
                }
            }
        }

    /** Explicitly clears unreadable local credential files after user confirmation. */
    suspend fun clearUnreadableStorage(): Boolean = mutex.withLock {
        withContext(ioDispatcher) {
            runCatching { if (file.exists()) file.delete() }
            deleteLegacyIfExists()
            !file.exists() && (legacyPlainFile == null || !legacyPlainFile.exists())
        }
    }

    private fun readAllLocked(): LostFoundStoreReadResult {
        if (file.isFile) {
            val rawBytes = runCatching { file.readBytes() }.getOrNull()
                ?: return LostFoundStoreReadResult.Unreadable("本机管理凭证暂时无法读取，已保留原文件，请稍后重试")
            val decrypted = runCatching { crypto.decrypt(rawBytes) }.getOrNull()
                ?: return LostFoundStoreReadResult.Unreadable("本机管理凭证暂时无法解密或读取，已保留原文件，请稍后重试")
            val parsed = try {
                val raw = String(decrypted, StandardCharsets.UTF_8)
                runCatching { json.decodeFromString<MyPostsEnvelope>(raw).items }.getOrNull()
            } finally {
                decrypted.fill(0)
            }
                ?: return LostFoundStoreReadResult.Unreadable("本机管理凭证格式无法识别，已保留原文件")
            deleteLegacyIfExists()
            return LostFoundStoreReadResult.Loaded(parsed)
        }
        val legacy = legacyPlainFile ?: return LostFoundStoreReadResult.Loaded(emptyList())
        if (!legacy.isFile) return LostFoundStoreReadResult.Loaded(emptyList())
        val parsedLegacy = runCatching {
            val raw = legacy.readText(StandardCharsets.UTF_8)
            json.decodeFromString<MyPostsEnvelope>(raw).items
        }.getOrNull()
            ?: return LostFoundStoreReadResult.Unreadable("旧版管理凭证无法读取，已保留原文件")
        if (parsedLegacy.isEmpty()) {
            deleteLegacyIfExists()
            return LostFoundStoreReadResult.Loaded(emptyList())
        }
        if (writeAllLocked(parsedLegacy)) {
            deleteLegacyIfExists()
        }
        return LostFoundStoreReadResult.Loaded(parsedLegacy)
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
