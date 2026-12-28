package com.upcpocket.app.communityauth

import android.content.Context
import android.util.AtomicFile
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.platform.crypto.KeystoreAesGcmCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

const val COMMUNITY_AUTH_KEY_ALIAS = "upcpocket.community-auth.v1"
const val LEGACY_DINING_AUTH_KEY_ALIAS = "upcpocket.dining-auth.v1"

/**
 * Isolated AES-256-GCM encrypted session store shared by community modules
 * (dining reviews and course evaluations), completely separate from school CAS accounts.
 *
 * Performs a one-time seamless migration from legacy `dining/session-v1.enc` when present.
 */
class CommunityAuthStore(
    private val primaryFile: File,
    private val primaryCrypto: ByteCrypto = KeystoreAesGcmCrypto(COMMUNITY_AUTH_KEY_ALIAS),
    private val legacyFile: File? = null,
    private val legacyCrypto: ByteCrypto? = null,
) {
    constructor(context: Context) : this(
        primaryFile = File(context.applicationContext.noBackupFilesDir, "community/session-v1.enc"),
        primaryCrypto = KeystoreAesGcmCrypto(COMMUNITY_AUTH_KEY_ALIAS),
        legacyFile = File(context.applicationContext.noBackupFilesDir, "dining/session-v1.enc"),
        legacyCrypto = KeystoreAesGcmCrypto(LEGACY_DINING_AUTH_KEY_ALIAS),
    )

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun load(): CommunitySavedSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (primaryFile.isFile) {
                return@withLock readAndDecode(primaryFile, primaryCrypto) ?: run {
                    primaryFile.delete()
                    null
                }
            }
            val legacy = legacyFile
            val lCrypto = legacyCrypto
            if (legacy != null && lCrypto != null && legacy.isFile) {
                val migrated = readAndDecode(legacy, lCrypto)
                if (migrated != null) {
                    writeAtomic(primaryFile, primaryCrypto, migrated)
                    runCatching { legacy.delete() }
                    return@withLock migrated
                } else {
                    runCatching { legacy.delete() }
                }
            }
            null
        }
    }

    suspend fun save(session: CommunitySavedSession) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeAtomic(primaryFile, primaryCrypto, session)
            legacyFile?.let { if (it.exists()) runCatching { it.delete() } }
        }
    }

    suspend fun clear(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val primaryOk = deleteVerified(primaryFile)
            val legacyOk = legacyFile?.let(::deleteVerified) ?: true
            primaryOk && legacyOk
        }
    }

    private fun deleteVerified(file: File): Boolean {
        if (!file.exists()) return true
        runCatching { file.delete() }
        return !file.exists()
    }

    private fun readAndDecode(file: File, crypto: ByteCrypto): CommunitySavedSession? =
        runCatching {
            val decrypted = crypto.decrypt(file.readBytes())
            json.decodeFromString(
                CommunitySavedSession.serializer(),
                String(decrypted, Charsets.UTF_8),
            )
        }.getOrNull()

    private fun writeAtomic(file: File, crypto: ByteCrypto, session: CommunitySavedSession) {
        file.parentFile?.mkdirs()
        val plain = json.encodeToString(CommunitySavedSession.serializer(), session)
            .toByteArray(Charsets.UTF_8)
        val cipher = try {
            crypto.encrypt(plain)
        } catch (t: Throwable) {
            plain.fill(0)
            throw t
        }
        if (cipher !== plain) plain.fill(0)
        // Use AtomicFile when available in Android runtime; fall back cleanly in plain JVM unit tests.
        val wroteWithAtomic = runCatching {
            val af = AtomicFile(file)
            var out: FileOutputStream? = null
            try {
                out = af.startWrite()
                out.write(cipher)
                af.finishWrite(out)
            } catch (t: Throwable) {
                if (out != null) af.failWrite(out)
                throw t
            }
        }.isSuccess
        if (!wroteWithAtomic) {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(cipher)
            if (!tmp.renameTo(file)) {
                file.writeBytes(cipher)
                tmp.delete()
            }
        }
    }
}
