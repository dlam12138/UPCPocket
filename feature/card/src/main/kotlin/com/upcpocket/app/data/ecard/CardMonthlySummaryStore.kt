package com.upcpocket.app.data.ecard

import android.util.AtomicFile
import com.upcpocket.app.account.api.StudentIdFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.YearMonth
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class StoredCardMonthlySummary(
    val yearMonth: YearMonth,
    val expenseFen: Long,
    val incomeFen: Long,
    val transactionCount: Int?,
    val fetchedAt: Long,
)

/** Persists only bounded monthly aggregates; transaction rows and session material never enter it. */
internal class CardMonthlySummaryStore(directory: File) {
    private val file = AtomicFile(File(directory, FILE_NAME))

    fun read(binding: CardBalanceBinding): CardStoreRead<Map<YearMonth, StoredCardMonthlySummary>> {
        val text = try {
            readText()
        } catch (_: FileNotFoundException) {
            if (hasAnyArtifact()) return CardStoreRead.ReadError
            return CardStoreRead.Ready(emptyMap())
        } catch (_: Exception) {
            return CardStoreRead.ReadError
        } ?: return if (hasAnyArtifact()) CardStoreRead.ReadError else CardStoreRead.Ready(emptyMap())
        val stored = runCatching { json.decodeFromString<StoredMonthlySummaryFile>(text) }.getOrNull()
        if (stored == null || stored.format != FORMAT || stored.version != VERSION ||
            stored.accountId.isBlank() || !StudentIdFormat.isValid(stored.studentId) ||
            stored.credentialGeneration < 0L || stored.updatedAt <= 0L ||
            stored.months.size > MAX_MONTHS || stored.accountId != binding.accountId.value ||
            stored.studentId != binding.studentId
        ) return CardStoreRead.ReadError

        val entries = linkedMapOf<YearMonth, StoredCardMonthlySummary>()
        for (entry in stored.months) {
            val month = runCatching { YearMonth.parse(entry.yearMonth) }.getOrNull()
            if (month == null || entry.expenseFen < 0L || entry.incomeFen < 0L ||
                entry.transactionCount?.let { it < 0 } == true || entry.fetchedAt <= 0L ||
                entries.containsKey(month)
            ) return CardStoreRead.ReadError
            entries[month] = StoredCardMonthlySummary(
                yearMonth = month,
                expenseFen = entry.expenseFen,
                incomeFen = entry.incomeFen,
                transactionCount = entry.transactionCount,
                fetchedAt = entry.fetchedAt,
            )
        }
        return CardStoreRead.Ready(entries)
    }

    fun load(binding: CardBalanceBinding): Map<YearMonth, StoredCardMonthlySummary> = when (val result = read(binding)) {
        is CardStoreRead.Ready -> result.value
        CardStoreRead.ReadError -> throw IOException("月度汇总缓存读取失败")
    }

    fun merge(
        binding: CardBalanceBinding,
        updates: Map<YearMonth, StoredCardMonthlySummary>,
    ) {
        if (updates.isEmpty()) return
        if (!updates.all { (month, value) -> isValid(month, value) }) throw IOException("月度汇总字段无效")
        val merged = load(binding).toMutableMap()
        updates.forEach { (month, value) -> merged[month] = value }
        write(binding, merged)
    }

    fun replace(binding: CardBalanceBinding, values: Map<YearMonth, StoredCardMonthlySummary>) {
        if (!values.all { (month, value) -> isValid(month, value) }) throw IOException("月度汇总字段无效")
        write(binding, values)
    }

    fun exists(): Boolean = hasAnyArtifact()

    private fun hasAnyArtifact(): Boolean {
        val base = file.baseFile
        return base.exists() || File(base.path + ".bak").exists() || File(base.path + ".new").exists()
    }

    fun clear() = deleteConfirmed(file)

    private fun write(binding: CardBalanceBinding, values: Map<YearMonth, StoredCardMonthlySummary>) {
        val months = values.values
            .sortedByDescending { it.yearMonth }
            .take(MAX_MONTHS)
            .sortedBy { it.yearMonth }
            .toMutableList()
        val latestFetchedAt = months.maxOfOrNull { it.fetchedAt } ?: return clear()
        var document = StoredMonthlySummaryFile(
            accountId = binding.accountId.value,
            studentId = binding.studentId,
            credentialGeneration = binding.credentialGeneration.value,
            updatedAt = latestFetchedAt,
            months = months.map { it.toStored() },
        )
        var bytes = json.encodeToString(document).toByteArray(Charsets.UTF_8)
        while (bytes.size > MAX_BYTES && months.isNotEmpty()) {
            months.removeAt(0)
            document = document.copy(months = months.map { it.toStored() })
            bytes = json.encodeToString(document).toByteArray(Charsets.UTF_8)
        }
        if (bytes.size > MAX_BYTES) throw IOException("月度汇总缓存超出限制")
        writeBytes(bytes)
    }

    private fun StoredCardMonthlySummary.toStored() = StoredMonthlySummaryEntry(
        yearMonth = yearMonth.toString(),
        expenseFen = expenseFen,
        incomeFen = incomeFen,
        transactionCount = transactionCount,
        fetchedAt = fetchedAt,
    )

    private fun isValid(month: YearMonth, value: StoredCardMonthlySummary): Boolean =
        month == value.yearMonth && value.expenseFen >= 0L && value.incomeFen >= 0L &&
            value.transactionCount?.let { it >= 0 } != false && value.fetchedAt > 0L

    private fun readText(): String? {
        val input = try {
            file.openRead()
        } catch (_: FileNotFoundException) {
            return null
        }
        return input.use {
            val bytes = readBounded(it, MAX_BYTES) ?: throw IOException("月度汇总缓存超出限制")
            bytes.toString(Charsets.UTF_8)
        }
    }

    private fun writeBytes(bytes: ByteArray) {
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
            throw IOException("月度汇总缓存写入未能可靠提交")
        }
    }

    private fun deleteConfirmed(atomicFile: AtomicFile) {
        val base = atomicFile.baseFile
        val failures = mutableListOf<Throwable>()
        runCatching { atomicFile.delete() }.onFailure { failures += it }
        listOf(base, File(base.path + ".bak"), File(base.path + ".new")).forEach { artifact ->
            runCatching {
                if (artifact.exists() && !artifact.delete() && artifact.exists()) {
                    throw IOException("月度汇总缓存文件未能删除")
                }
            }.onFailure { failures += it }
        }
        failures.firstOrNull()?.let { throw IOException("月度汇总缓存清理未完成", it) }
    }

    private companion object {
        const val FILE_NAME = "card-monthly-summary-v1.json"
        const val FORMAT = "upcpocket.card-monthly-summary"
        const val VERSION = 1
        const val MAX_MONTHS = 24
        const val MAX_BYTES = 32 * 1024

        val json = Json { encodeDefaults = true; ignoreUnknownKeys = false }

        fun readBounded(input: java.io.InputStream, limit: Int): ByteArray? {
            val output = ByteArrayOutputStream(minOf(limit, 4 * 1024))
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
private data class StoredMonthlySummaryFile(
    val format: String = "upcpocket.card-monthly-summary",
    val version: Int = 1,
    val accountId: String,
    val studentId: String,
    val credentialGeneration: Long,
    val updatedAt: Long,
    val months: List<StoredMonthlySummaryEntry>,
)

@Serializable
private data class StoredMonthlySummaryEntry(
    val yearMonth: String,
    val expenseFen: Long,
    val incomeFen: Long,
    val transactionCount: Int?,
    val fetchedAt: Long,
)
