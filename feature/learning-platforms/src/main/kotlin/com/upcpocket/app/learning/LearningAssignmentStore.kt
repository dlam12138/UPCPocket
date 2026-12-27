package com.upcpocket.app.learning

import android.content.Context
import com.upcpocket.app.plugin.api.CapabilityKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

sealed interface LearningAssignmentRead {
    data object Loading : LearningAssignmentRead
    data object Failed : LearningAssignmentRead
    data class Ready(val assignments: List<LearningAssignment>) : LearningAssignmentRead
}

object LearningAssignmentCapabilities {
    val store = CapabilityKey("learning.assignments.store", LearningAssignmentAccess::class.java)
}

interface LearningAssignmentAccess {
    val records: StateFlow<LearningAssignmentRead>
    suspend fun ensureLoaded()
    suspend fun reload()
    suspend fun save(id: String?, details: LearningAssignmentDetails): Boolean
    suspend fun setCompleted(id: String, completed: Boolean): Boolean
    suspend fun remove(id: String): Boolean
    fun openSourceOrPlatform(context: Context, details: LearningAssignmentDetails): Boolean
    fun openPlatform(context: Context, platform: LearningAssignmentPlatform): Boolean
}

/** Device-owned manual assignments kept in one file outside the system backup. */
internal class LearningAssignmentStore(private val file: File) : LearningAssignmentAccess {
    private val lock = Mutex()
    private val state = MutableStateFlow<LearningAssignmentRead>(LearningAssignmentRead.Loading)
    override val records = state.asStateFlow()

    override suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (state.value is LearningAssignmentRead.Loading) {
                state.value = read()?.let { LearningAssignmentRead.Ready(it) } ?: LearningAssignmentRead.Failed
            }
        }
    }

    override suspend fun reload() = withContext(Dispatchers.IO) {
        lock.withLock {
            state.value = read()?.let { LearningAssignmentRead.Ready(it) } ?: LearningAssignmentRead.Failed
        }
    }

    override suspend fun save(id: String?, details: LearningAssignmentDetails): Boolean {
        if (!details.isValid()) return false
        return update { assignments ->
            if (id == null) {
                assignments + LearningAssignment(UUID.randomUUID().toString(), details)
            } else {
                if (assignments.none { it.id == id }) return@update null
                assignments.map { if (it.id == id) it.copy(details = details) else it }
            }
        }
    }

    override suspend fun setCompleted(id: String, completed: Boolean): Boolean =
        update { assignments ->
            if (assignments.none { it.id == id }) return@update null
            assignments.map {
                if (it.id == id) it.copy(details = it.details.copy(completed = completed)) else it
            }
        }

    override suspend fun remove(id: String): Boolean =
        update { assignments -> assignments.filterNot { it.id == id } }

    override fun openSourceOrPlatform(context: Context, details: LearningAssignmentDetails): Boolean =
        if (details.sourceUrl != null) {
            openAssignmentSource(context, details)
        } else {
            openAssignmentPlatform(context, details.platform)
        }

    override fun openPlatform(context: Context, platform: LearningAssignmentPlatform): Boolean =
        openAssignmentPlatform(context, platform)

    private suspend fun update(
        transform: (List<LearningAssignment>) -> List<LearningAssignment>?,
    ): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val assignments = read() ?: return@withLock false
            val updated = transform(assignments) ?: return@withLock false
            if (!write(updated)) return@withLock false
            state.value = LearningAssignmentRead.Ready(updated)
            true
        }
    }

    private fun read(): List<LearningAssignment>? = try {
        val text = Files.newBufferedReader(file.toPath(), Charsets.UTF_8).use { it.readText() }
        json.decodeFromString<List<LearningAssignment>>(text).takeIf { assignments ->
            assignments.all { it.id.isNotBlank() && it.details.isValid() } &&
                assignments.distinctBy { it.id }.size == assignments.size
        }
    } catch (_: NoSuchFileException) {
        emptyList()
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun write(assignments: List<LearningAssignment>): Boolean {
        val directory = file.toPath().parent
        val pending = try {
            Files.createTempFile(directory, "learning-assignments-", ".tmp")
        } catch (_: IOException) {
            return false
        }
        return try {
            pending.toFile().outputStream().use { output ->
                output.write(json.encodeToString(assignments).toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Files.move(pending, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: IOException) {
            false
        } finally {
            pending.toFile().delete()
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
