package com.upcpocket.app.directory

import android.net.Uri
import kotlinx.serialization.Serializable

internal enum class FacultyCoverageStatus {
    INDEXED,
    LINK_ONLY,
    UNKNOWN,
    ;

    companion object {
        fun parse(raw: String): FacultyCoverageStatus = when (raw) {
            "indexed" -> INDEXED
            "link_only" -> LINK_ONLY
            else -> UNKNOWN
        }
    }
}

@Serializable
internal data class FacultyIndex(
    val schemaVersion: Int,
    val dataVersion: String,
    val checkedOn: String,
    val sourceNote: String,
    val totalCount: Int,
    val colleges: List<FacultyCollegeEntry>,
)

@Serializable
internal data class FacultyCollegeEntry(
    val collegeId: String,
    val collegeName: String,
    val shortName: String,
    val directoryUnitId: String? = null,
    val officialRosterUrl: String,
    val shardFile: String? = null,
    val count: Int = 0,
    val coverageStatus: String,
) {
    val status: FacultyCoverageStatus
        get() = FacultyCoverageStatus.parse(coverageStatus)
}

@Serializable
internal data class FacultyCollegeShard(
    val collegeId: String,
    val checkedOn: String,
    val rosterSourceUrl: String,
    val faculty: List<FacultyMember>,
)

@Serializable
internal data class FacultyMember(
    val facultyId: String,
    val name: String,
    val department: String? = null,
    val title: String? = null,
    val pinyin: String,
    val initials: String,
    val officialProfileUrl: String? = null,
)

internal data class FacultySearchMatch(
    val member: FacultyMember,
    val college: FacultyCollegeEntry,
    val score: Int,
)

internal object FacultySearchEngine {
    fun scoreMatch(
        member: FacultyMember,
        college: FacultyCollegeEntry,
        normalizedQuery: String,
    ): Int {
        if (normalizedQuery.isBlank()) return 0
        val nameLower = member.name.lowercase()
        val pinyinLower = member.pinyin.lowercase()
        val initialsLower = member.initials.lowercase()
        val deptLower = member.department.orEmpty().lowercase()
        val titleLower = member.title.orEmpty().lowercase()
        val collegeLower = college.collegeName.lowercase()
        val shortLower = college.shortName.lowercase()

        return when {
            nameLower == normalizedQuery -> 100
            nameLower.startsWith(normalizedQuery) -> 90
            pinyinLower == normalizedQuery || initialsLower == normalizedQuery -> 85
            pinyinLower.startsWith(normalizedQuery) || initialsLower.startsWith(normalizedQuery) -> 75
            nameLower.contains(normalizedQuery) -> 65
            deptLower.contains(normalizedQuery) -> 45
            collegeLower.contains(normalizedQuery) || shortLower.contains(normalizedQuery) -> 35
            pinyinLower.contains(normalizedQuery) ||
                initialsLower.contains(normalizedQuery) ||
                titleLower.contains(normalizedQuery) -> 25
            else -> 0
        }
    }

    fun rankMatches(
        pairs: Sequence<Pair<FacultyCollegeEntry, FacultyMember>>,
        query: String,
        limit: Int = 150,
    ): List<FacultySearchMatch> {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        return pairs.mapNotNull { (college, member) ->
            val score = scoreMatch(member, college, normalized)
            if (score > 0) FacultySearchMatch(member, college, score) else null
        }.sortedWith(
            compareByDescending<FacultySearchMatch> { it.score }
                .thenBy { it.member.pinyin }
                .thenBy { it.member.name }
                .thenBy { it.college.collegeName }
                .thenBy { it.member.department.orEmpty() },
        ).take(limit).toList()
    }
}

internal fun isAllowedUpcHttpsUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" &&
        uri.userInfo == null &&
        (host == "upc.edu.cn" || host.endsWith(".upc.edu.cn"))
}
