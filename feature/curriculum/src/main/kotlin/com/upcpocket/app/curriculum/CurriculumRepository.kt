package com.upcpocket.app.curriculum

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.coroutines.coroutineContext

internal fun interface CurriculumAssetReader {
    fun readText(relativeAssetPath: String): String
}

internal class CurriculumRepository(
    private val assetReader: CurriculumAssetReader,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val searchDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    constructor(context: Context) : this(
        assetReader = CurriculumAssetReader { path ->
            context.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        },
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val indexMutex = Mutex()
    private val shardMutex = Mutex()

    @Volatile
    private var cachedIndex: CurriculumIndex? = null
    private val cachedShards = mutableMapOf<String, CurriculumCollegeShard>()

    suspend fun loadIndex(): CurriculumIndex {
        cachedIndex?.let { return it }
        return indexMutex.withLock {
            cachedIndex?.let { return@withLock it }
            val text = withContext(ioDispatcher) {
                assetReader.readText(INDEX_ASSET_PATH)
            }
            val parsed = decodeJson<CurriculumIndex>(text, INDEX_ASSET_PATH)
            if (parsed.schemaVersion != 1) {
                throw IOException("Unsupported curriculum schemaVersion=${parsed.schemaVersion}")
            }
            cachedIndex = parsed
            parsed
        }
    }

    suspend fun loadCollegeShard(shardFile: String): CurriculumCollegeShard {
        cachedShards[shardFile]?.let { return it }
        return shardMutex.withLock {
            cachedShards[shardFile]?.let { return@withLock it }
            val assetPath = "$CURRICULUM_ASSET_DIR/$shardFile"
            val text = withContext(ioDispatcher) {
                assetReader.readText(assetPath)
            }
            val parsed = decodeJson<CurriculumCollegeShard>(text, assetPath)
            cachedShards[shardFile] = parsed
            parsed
        }
    }

    suspend fun searchMajors(
        query: String,
        cohortFilter: String? = null,
    ): List<CurriculumMajorEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val index = loadIndex()
        coroutineContext.ensureActive()

        val collected = mutableListOf<CurriculumMajorEntry>()
        for (cohort in index.cohorts) {
            if (cohortFilter != null && cohort.cohort != cohortFilter) continue
            for (college in cohort.colleges) {
                coroutineContext.ensureActive()
                val shard = loadCollegeShard(college.shardFile)
                for (major in shard.majors) {
                    collected.add(
                        CurriculumMajorEntry(
                            cohort = cohort.cohort,
                            cohortLabel = cohort.label,
                            collegeId = college.collegeId,
                            collegeName = college.collegeName,
                            major = major,
                        ),
                    )
                }
            }
        }
        coroutineContext.ensureActive()
        return withContext(searchDispatcher) {
            CurriculumSearchEngine.filterAndRank(collected.asSequence(), trimmed, cohortFilter)
        }
    }

    private inline fun <reified T> decodeJson(raw: String, source: String): T {
        return try {
            json.decodeFromString<T>(raw)
        } catch (e: SerializationException) {
            throw IOException("Invalid JSON at $source", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Malformed data at $source", e)
        }
    }

    private companion object {
        const val CURRICULUM_ASSET_DIR = "curriculum"
        const val INDEX_ASSET_PATH = "$CURRICULUM_ASSET_DIR/index.json"
    }
}
