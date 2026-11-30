package com.upcpocket.app.data.ecard

import android.util.AtomicFile
import com.upcpocket.app.account.api.StudentIdFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class DirectCardBalanceSample(
    val fetchedAt: Long,
    val balanceCents: Long,
    val transitionCents: Long,
)

internal sealed interface CardStoreRead<out T> {
    data class Ready<T>(val value: T) : CardStoreRead<T>
    data object ReadError : CardStoreRead<Nothing>
}

internal data class DirectCardBalanceHistoryUndo(val previousBytes: ByteArray?)

/** The new history file could not be confirmed and the previous bytes could not be restored. */
internal class CardBalanceHistoryRollbackException(
    writeFailure: Throwable,
    rollbackFailure: Throwable,
) : IOException("余额曲线缓存无法可靠恢复", writeFailure) {
    init {
        addSuppressed(rollbackFailure)
    }
}

/** Bounded, account-owned samples used only by the balance detail trend. */
internal class CardBalanceHistoryStore(directory: File) {
    private val file = AtomicFile(File(directory, FILE_NAME))

    fun read(binding: CardBalanceBinding): CardStoreRead<List<DirectCardBalanceSample>> {
        val bytes = try {
            readBytes()
        } catch (_: Exception) {
            return CardStoreRead.ReadError
        } ?: return if (hasAnyArtifact()) CardStoreRead.ReadError else CardStoreRead.Ready(emptyList())
        val stored = runCatching { json.decodeFromString<StoredHistory>(bytes.toString(Charsets.UTF_8)) }
            .getOrNull() ?: return CardStoreRead.ReadError
        if (stored.format != FORMAT || stored.version != VERSION ||
            stored.accountId.isBlank() || !StudentIdFormat.isValid(stored.studentId) ||
            stored.accountId != binding.accountId.value || stored.studentId != binding.studentId ||
            stored.samples.size > MAX_SAMPLES || stored.samples.any { it.fetchedAt <= 0L }
        ) return CardStoreRead.ReadError
        return CardStoreRead.Ready(stored.samples.map {
            DirectCardBalanceSample(it.fetchedAt, it.balanceCents, it.transitionCents)
        })
    }

    /** Compatibility loader for existing data-layer callers. Read errors never erase the file. */
    fun load(binding: CardBalanceBinding): List<DirectCardBalanceSample>? = when (val result = read(binding)) {
        is CardStoreRead.Ready -> result.value.takeIf { hasAnyArtifact() }
        CardStoreRead.ReadError -> throw IOException("余额曲线缓存读取失败")
    }

    fun append(value: DirectCardSnapshot): DirectCardBalanceHistoryUndo {
        if (value.accountId.isBlank() || !StudentIdFormat.isValid(value.studentId) || value.fetchedAt <= 0L) {
            throw IOException("余额曲线样本字段无效")
        }
        val bindingOwner = value.accountId to value.studentId
        val previousBytes = readBytes()
        val existing = previousBytes?.let { bytes ->
            runCatching { json.decodeFromString<StoredHistory>(bytes.toString(Charsets.UTF_8)) }.getOrNull()
        }
        if (previousBytes != null && (existing == null || existing.format != FORMAT || existing.version != VERSION ||
                (existing.accountId to existing.studentId) != bindingOwner ||
                !StudentIdFormat.isValid(existing.studentId) || existing.samples.size > MAX_SAMPLES ||
                existing.samples.any { it.fetchedAt <= 0L }
            )
        ) throw IOException("余额曲线缓存不可安全更新")

        val samples = existing?.samples?.toMutableList() ?: mutableListOf()
        val latest = samples.lastOrNull()
        if (latest != null && latest.balanceCents == value.balanceCents &&
            latest.transitionCents == value.transitionCents && value.fetchedAt >= latest.fetchedAt &&
            value.fetchedAt - latest.fetchedAt < DEDUPE_WINDOW_MS
        ) {
            samples[samples.lastIndex] = latest.copy(fetchedAt = value.fetchedAt)
        } else {
            samples += StoredSample(value.fetchedAt, value.balanceCents, value.transitionCents)
        }
        while (samples.size > MAX_SAMPLES) samples.removeAt(0)

        val document = StoredHistory(
            accountId = value.accountId,
            studentId = value.studentId,
            samples = samples,
        )
        var bytes = json.encodeToString(document).toByteArray(Charsets.UTF_8)
        while (bytes.size > MAX_BYTES && samples.isNotEmpty()) {
            samples.removeAt(0)
            bytes = json.encodeToString(document.copy(samples = samples)).toByteArray(Charsets.UTF_8)
        }
        if (bytes.size > MAX_BYTES) throw IOException("余额曲线缓存超出限制")
        try {
            write(bytes)
        } catch (writeFailure: Exception) {
            try {
                restore(DirectCardBalanceHistoryUndo(previousBytes))
            } catch (rollbackFailure: Exception) {
                throw CardBalanceHistoryRollbackException(writeFailure, rollbackFailure)
            }
            throw writeFailure
        }
        return DirectCardBalanceHistoryUndo(previousBytes)
    }

    fun exists(): Boolean = hasAnyArtifact()

    fun restore(undo: DirectCardBalanceHistoryUndo) {
        if (undo.previousBytes == null) deleteConfirmed(file) else write(undo.previousBytes)
    }

    fun clear() = deleteConfirmed(file)

    private fun hasAnyArtifact(): Boolean {
        val base = file.baseFile
        return base.exists() || File(base.path + ".bak").exists() || File(base.path + ".new").exists()
    }

    private fun readBytes(): ByteArray? {
        val hadArtifact = hasAnyArtifact()
        val input = try {
            file.openRead()
        } catch (_: FileNotFoundException) {
            if (hadArtifact) throw IOException("余额曲线缓存无法读取")
            return null
        }
        return input.use {
            readBounded(it, MAX_BYTES) ?: throw IOException("余额曲线缓存超出限制")
        }
    }

    private fun write(bytes: ByteArray) {
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
        requireCommittedMainFile(bytes)
    }

    /** AtomicFile can log a failed rename and return normally; confirm the main file. */
    private fun requireCommittedMainFile(expected: ByteArray) {
        val base = file.baseFile
        if (!base.isFile || base.length() > MAX_BYTES || !base.readBytes().contentEquals(expected)) {
            throw IOException("余额曲线缓存写入未能可靠提交")
        }
    }

    private fun deleteConfirmed(atomicFile: AtomicFile) {
        val base = atomicFile.baseFile
        val failures = mutableListOf<Throwable>()
        runCatching { atomicFile.delete() }.onFailure { failures += it }
        listOf(base, File(base.path + ".bak"), File(base.path + ".new")).forEach { artifact ->
            runCatching {
                if (artifact.exists() && !artifact.delete() && artifact.exists()) {
                    throw IOException("余额曲线缓存文件未能删除")
                }
            }.onFailure { failures += it }
        }
        failures.firstOrNull()?.let { throw IOException("余额曲线缓存清理未完成", it) }
    }

    private companion object {
        const val FILE_NAME = "card-balance-history-v1.json"
        const val FORMAT = "upcpocket.card-balance.history"
        const val VERSION = 1
        const val MAX_SAMPLES = 500
        const val MAX_BYTES = 64 * 1024
        const val DEDUPE_WINDOW_MS = 30 * 60 * 1000L

        val json = Json { encodeDefaults = true; ignoreUnknownKeys = false }

        fun readBounded(input: java.io.InputStream, limit: Int): ByteArray? {
            val output = ByteArrayOutputStream(minOf(limit, 8 * 1024))
            val buffer = ByteArray(4 * 1024)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) return null
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }
    }
}

@Serializable
private data class StoredHistory(
    val format: String = "upcpocket.card-balance.history",
    val version: Int = 1,
    val accountId: String,
    val studentId: String,
    val samples: List<StoredSample>,
)

@Serializable
private data class StoredSample(
    val fetchedAt: Long,
    val balanceCents: Long,
    val transitionCents: Long,
)
