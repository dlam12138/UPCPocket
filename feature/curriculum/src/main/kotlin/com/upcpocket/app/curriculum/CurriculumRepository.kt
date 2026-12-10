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
    private val detailShardCacheCapacity: Int = DEFAULT_DETAIL_SHARD_CACHE_CAPACITY,
) {
    constructor(context: Context) : this(
        assetReader = CurriculumAssetReader { path ->
            context.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        },
    )

    // Small references to the last visible selection; never persisted to saved state.
    @Volatile private var visibleMajor: CurriculumMajorEntry? = null
    @Volatile private var visibleDetail: Pair<String, Pair<CurriculumMajorDetail?, CourseCatalog?>>? = null

    fun rememberVisibleMajor(entry: CurriculumMajorEntry) { visibleMajor = entry }
    fun peekVisibleMajor(cohort: String?, college: String?, major: String?): CurriculumMajorEntry? =
        visibleMajor?.takeIf { it.cohort == cohort && it.collegeId == college && it.major.majorId == major }
    fun rememberVisibleDetail(majorId: String, detail: CurriculumMajorDetail?, catalog: CourseCatalog?) {
        visibleDetail = majorId to (detail to catalog)
    }
    fun peekVisibleDetail(majorId: String): Pair<CurriculumMajorDetail?, CourseCatalog?>? =
        visibleDetail?.takeIf { it.first == majorId }?.second

    private val json = Json { ignoreUnknownKeys = true }
    private val indexMutex = Mutex()
    private val shardMutex = Mutex()
    private val catalogMutex = Mutex()
    private val detailMutex = Mutex()
    private val geMutex = Mutex()

    @Volatile
    private var cachedIndex: CurriculumIndex? = null
    private val cachedShards = mutableMapOf<String, CurriculumCollegeShard>()
    private var cachedCatalog: Pair<String, CourseCatalog>? = null
    private val detailKeyMutexes = mutableMapOf<String, Mutex>()
    private val cachedDetailShards = object : LinkedHashMap<String, CurriculumDetailShard>(
        detailShardCacheCapacity + 1,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CurriculumDetailShard>?): Boolean {
            return size > detailShardCacheCapacity
        }
    }
    private val cachedGeneralElectives = mutableMapOf<String, GeneralElectiveCatalog>()

    suspend fun loadIndex(): CurriculumIndex {
        cachedIndex?.let { return it }
        return indexMutex.withLock {
            cachedIndex?.let { return@withLock it }
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(INDEX_ASSET_PATH)
                decodeJson<CurriculumIndex>(text, INDEX_ASSET_PATH)
            }
            if (parsed.schemaVersion != 1 && parsed.schemaVersion != 2) {
                throw IOException("Unsupported curriculum schemaVersion=${parsed.schemaVersion}")
            }
            cachedIndex = parsed
            parsed
        }
    }

    suspend fun loadCollegeShard(shardFile: String): CurriculumCollegeShard {
        return shardMutex.withLock {
            cachedShards[shardFile]?.let { return@withLock it }
            val assetPath = "$CURRICULUM_ASSET_DIR/$shardFile"
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(assetPath)
                decodeJson<CurriculumCollegeShard>(text, assetPath)
            }
            cachedShards[shardFile] = parsed
            parsed
        }
    }

    /** Resolve historical college IDs using the stable major ID within the same cohort. */
    suspend fun resolveMajor(cohortId: String, collegeId: String, majorId: String): CurriculumMajorEntry? {
        val cohort = loadIndex().cohorts.firstOrNull { it.cohort == cohortId } ?: return null
        val preferred = cohort.colleges.firstOrNull { it.collegeId == collegeId }
        suspend fun find(college: CurriculumCollegeSummary): CurriculumMajorEntry? {
            val major = loadCollegeShard(college.shardFile).majors.firstOrNull { it.majorId == majorId }
                ?: return null
            return CurriculumMajorEntry(cohort.cohort, cohort.label, college.collegeId, college.collegeName, major)
        }
        if (preferred != null) find(preferred)?.let { return it }
        for (college in cohort.colleges) {
            if (college == preferred) continue
            coroutineContext.ensureActive()
            find(college)?.let { return it }
        }
        return null
    }

    suspend fun findMajor(majorId: String, cohortFilter: String?): CurriculumMajorEntry? {
        val cohorts = loadIndex().cohorts
        val candidates = if (cohortFilter != null) {
            cohorts.filter { it.cohort == cohortFilter }
        } else {
            cohorts.sortedByDescending { majorId.startsWith("${it.cohort}-") }
        }
        for (cohort in candidates) {
            coroutineContext.ensureActive()
            val collegeHint = majorId.removePrefix("${cohort.cohort}-").substringBeforeLast('-')
            resolveMajor(cohort.cohort, collegeHint, majorId)?.let { return it }
        }
        return null
    }

    suspend fun loadCourseCatalog(): CourseCatalog {
        val index = loadIndex()
        val relPath = index.courseCatalogFile ?: return CourseCatalog(schemaVersion = index.schemaVersion)
        val cacheKey = "${index.dataVersion}|$relPath"
        cachedCatalog?.takeIf { it.first == cacheKey }?.let { return it.second }
        return catalogMutex.withLock {
            cachedCatalog?.takeIf { it.first == cacheKey }?.let { return@withLock it.second }
            val assetPath = "$CURRICULUM_ASSET_DIR/$relPath"
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(assetPath)
                decodeJson<CourseCatalog>(text, assetPath)
            }
            cachedCatalog = cacheKey to parsed
            parsed
        }
    }

    suspend fun loadMajorDetail(major: CurriculumMajor): CurriculumMajorDetail? {
        val ref = major.detailRef ?: return null
        val index = loadIndex()
        val shardKey = "${index.dataVersion}|$ref"
        val fastHit = detailMutex.withLock { cachedDetailShards[shardKey] }
        if (fastHit != null) {
            return fastHit.majors.firstOrNull { it.majorId == major.majorId }
        }

        val keyMutex = detailMutex.withLock {
            cachedDetailShards[shardKey]?.let { hit ->
                return@loadMajorDetail hit.majors.firstOrNull { it.majorId == major.majorId }
            }
            detailKeyMutexes.getOrPut(shardKey) { Mutex() }
        }

        val loadedShard = keyMutex.withLock {
            detailMutex.withLock { cachedDetailShards[shardKey] }?.let { return@withLock it }
            coroutineContext.ensureActive()
            val assetPath = "$CURRICULUM_ASSET_DIR/$ref"
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(assetPath)
                decodeJson<CurriculumDetailShard>(text, assetPath)
            }
            detailMutex.withLock {
                cachedDetailShards[shardKey] = parsed
            }
            parsed
        }
        return loadedShard.majors.firstOrNull { it.majorId == major.majorId }
    }

    suspend fun loadGeneralElectives(cohort: String): GeneralElectiveCatalog? {
        val index = loadIndex()
        val relPath = index.generalElectiveFiles[cohort] ?: return null
        val cacheKey = "${index.dataVersion}|$cohort|$relPath"
        cachedGeneralElectives[cacheKey]?.let { return it }
        return geMutex.withLock {
            cachedGeneralElectives[cacheKey]?.let { return@withLock it }
            val assetPath = "$CURRICULUM_ASSET_DIR/$relPath"
            val parsed = withContext(ioDispatcher) {
                val text = assetReader.readText(assetPath)
                decodeJson<GeneralElectiveCatalog>(text, assetPath)
            }
            cachedGeneralElectives[cacheKey] = parsed
            parsed
        }
    }

    /**
     * Outer search reads ONLY `index.json` and college summary shards,
     * never touching `details/`, `course_catalog.json`, or `general_electives/`.
     */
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
        const val DEFAULT_DETAIL_SHARD_CACHE_CAPACITY = 4
    }
}
