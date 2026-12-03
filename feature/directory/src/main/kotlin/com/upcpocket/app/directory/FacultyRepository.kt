package com.upcpocket.app.directory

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
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

internal fun interface DirectoryAssetReader {
    fun readText(relativeAssetPath: String): String
}

internal class FacultyRepository(
    private val assetReader: DirectoryAssetReader,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val searchDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    constructor(context: Context) : this(
        assetReader = DirectoryAssetReader { path ->
            context.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        },
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val indexMutex = Mutex()
    private val shardMutex = Mutex()

    @Volatile
    private var cachedIndex: FacultyIndex? = null
    private val cachedShards = ConcurrentHashMap<String, FacultyCollegeShard>()
    private data class SearchSnapshot(val query: String, val collegeId: String?, val matches: List<FacultySearchMatch>)
    @Volatile private var cachedSearch: SearchSnapshot? = null

    // Snapshot access never starts work; it is safe for a previously displayed inactive page.
    fun peekIndex(): FacultyIndex? = cachedIndex
    fun peekCollege(collegeId: String): FacultyCollegeShard? = cachedShards[collegeId]
    fun peekSearch(query: String, collegeId: String?): List<FacultySearchMatch>? =
        cachedSearch?.takeIf { it.query == query.trim() && it.collegeId == collegeId }?.matches

    suspend fun loadIndex(): FacultyIndex {
        cachedIndex?.let { return it }
        return indexMutex.withLock {
            cachedIndex?.let { return@withLock it }
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(INDEX_ASSET_PATH)
                decodeJson<FacultyIndex>(text, INDEX_ASSET_PATH)
            }
            if (parsed.schemaVersion != 1) {
                throw IOException("Unsupported faculty schemaVersion=${parsed.schemaVersion}")
            }
            cachedIndex = parsed
            parsed
        }
    }

    suspend fun loadCollege(college: FacultyCollegeEntry): FacultyCollegeShard {
        val shardFile = college.shardFile
            ?: throw IOException("No shardFile for college ${college.collegeId}")
        cachedShards[college.collegeId]?.let { return it }
        return shardMutex.withLock {
            cachedShards[college.collegeId]?.let { return@withLock it }
            val assetPath = "$FACULTY_ASSET_DIR/$shardFile"
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(assetPath)
                decodeJson<FacultyCollegeShard>(text, assetPath)
            }
            cachedShards[college.collegeId] = parsed
            parsed
        }
    }

    suspend fun search(
        query: String,
        collegeFilterId: String? = null,
    ): List<FacultySearchMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val index = loadIndex()
        coroutineContext.ensureActive()

        val targets = index.colleges.filter { col ->
            col.status == FacultyCoverageStatus.INDEXED &&
                col.shardFile != null &&
                (collegeFilterId == null || col.collegeId == collegeFilterId)
        }
        val pairs = ArrayList<Pair<FacultyCollegeEntry, FacultyMember>>(targets.sumOf { it.count })
        for (col in targets) {
            coroutineContext.ensureActive()
            val shard = loadCollege(col)
            for (member in shard.faculty) {
                pairs.add(col to member)
            }
        }
        coroutineContext.ensureActive()
        val matches = withContext(searchDispatcher) {
            FacultySearchEngine.rankMatches(pairs.asSequence(), trimmed)
        }
        coroutineContext.ensureActive()
        cachedSearch = SearchSnapshot(trimmed, collegeFilterId, matches)
        return matches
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
        const val FACULTY_ASSET_DIR = "faculty"
        const val INDEX_ASSET_PATH = "$FACULTY_ASSET_DIR/index.json"
    }
}
