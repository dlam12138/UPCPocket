package com.upcpocket.app.dining

import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.platform.crypto.KeystoreAesGcmCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

const val DINING_AUTH_KEY_ALIAS = "upcpocket.dining-auth.v1"

@Serializable
data class DiningSavedSession(
    val token: String,
    val expiresAt: Long,
    val user: DiningUser,
)

/**
 * Isolated AES-256-GCM encrypted session store for dining reviews.
 * Completely independent from school accounts (different Keystore alias and directory).
 */
class DiningSessionStore(
    private val file: File,
    private val crypto: ByteCrypto = KeystoreAesGcmCrypto(DINING_AUTH_KEY_ALIAS),
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun load(): DiningSavedSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.isFile) return@withLock null
            runCatching {
                val decrypted = crypto.decrypt(file.readBytes())
                json.decodeFromString(DiningSavedSession.serializer(), String(decrypted, Charsets.UTF_8))
            }.getOrElse {
                file.delete()
                null
            }
        }
    }

    suspend fun save(session: DiningSavedSession) = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.parentFile?.mkdirs()
            val plain = json.encodeToString(DiningSavedSession.serializer(), session).toByteArray(Charsets.UTF_8)
            val cipher = crypto.encrypt(plain)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(cipher)
            if (!tmp.renameTo(file)) {
                file.writeBytes(cipher)
                tmp.delete()
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (file.exists()) file.delete()
        }
    }
}

@Serializable
private data class DiningFavoritesEnvelope(
    val stallIds: List<String> = emptyList(),
)

/** Local stall favorites persisted outside backups and independent of school accounts. */
class DiningFavoritesStore(
    private val file: File,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun load(): Set<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.isFile) return@withLock emptySet()
            runCatching {
                json.decodeFromString(DiningFavoritesEnvelope.serializer(), file.readText(Charsets.UTF_8))
                    .stallIds.toSet()
            }.getOrDefault(emptySet())
        }
    }

    suspend fun save(stallIds: Set<String>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.parentFile?.mkdirs()
            val encoded = json.encodeToString(
                DiningFavoritesEnvelope.serializer(),
                DiningFavoritesEnvelope(stallIds.take(200)),
            )
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}

@Serializable
data class DiningCatalogCacheEntry(
    val etag: String = "",
    val snapshot: DiningCatalogSnapshot,
    val cachedAtMs: Long = 0,
)

/** Offline catalog metadata cache storing ETag + snapshot for weak-network startup. */
class DiningCatalogCacheStore(
    private val file: File,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun load(): DiningCatalogCacheEntry? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.isFile) return@withLock null
            runCatching {
                json.decodeFromString(DiningCatalogCacheEntry.serializer(), file.readText(Charsets.UTF_8))
            }.getOrNull()
        }
    }

    suspend fun save(entry: DiningCatalogCacheEntry) = withContext(Dispatchers.IO) {
        mutex.withLock {
            file.parentFile?.mkdirs()
            val encoded = json.encodeToString(DiningCatalogCacheEntry.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
