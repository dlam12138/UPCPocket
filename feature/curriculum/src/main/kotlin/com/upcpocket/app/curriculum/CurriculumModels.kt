package com.upcpocket.app.curriculum

import android.net.Uri
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
internal data class CurriculumIndex(
    val schemaVersion: Int,
    val dataVersion: String,
    val checkedOn: String,
    val disclaimer: String,
    val sources: List<CurriculumSource>,
    val cohorts: List<CurriculumCohortEntry>,
)

@Serializable
internal data class CurriculumSource(
    val sourceId: String,
    val cohort: String,
    val title: String,
    val officialUrl: String,
    val sourcePageUrl: String? = null,
    val pdfSha256: String,
    val pageCount: Int,
    val checkedOn: String,
)

@Serializable
internal data class CurriculumCohortEntry(
    val cohort: String,
    val label: String,
    val coverageType: String,
    val coverageNote: String,
    val colleges: List<CurriculumCollegeSummary>,
)

@Serializable
internal data class CurriculumCollegeSummary(
    val collegeId: String,
    val collegeName: String,
    val shardFile: String,
    val majorCount: Int,
    val verifiedCount: Int = 0,
    val needsReviewCount: Int = 0,
)

@Serializable
internal data class CurriculumCollegeShard(
    val cohort: String,
    val collegeId: String,
    val collegeName: String,
    val majors: List<CurriculumMajor>,
)

@Serializable
internal data class CurriculumMajor(
    val majorId: String,
    val majorCode: String? = null,
    val majorName: String,
    val programType: String,
    val degreeType: String? = null,
    val studyYears: String? = null,
    val graduationMinCredits: String? = null,
    val recommendedTotalCredits: String? = null,
    val verificationStatus: String,
    val verificationNote: String? = null,
    val additiveModules: List<AdditiveCreditModule> = emptyList(),
    val nonAdditiveStats: List<NonAdditiveCreditStat> = emptyList(),
    val secondClassroom: SecondClassroomRule? = null,
    val trackRules: List<String> = emptyList(),
    val sourceId: String,
    val pdfPage: Int,
    val printedPage: Int? = null,
    val notes: List<String> = emptyList(),
)

@Serializable
internal data class AdditiveCreditModule(
    val name: String,
    val minCredits: String? = null,
    val recommendedCredits: String? = null,
    val note: String? = null,
)

@Serializable
internal data class NonAdditiveCreditStat(
    val name: String,
    val credits: String? = null,
    val includedInTotal: Boolean = false,
    val note: String? = null,
)

@Serializable
internal data class SecondClassroomRule(
    val minCredits: String? = null,
    val includedInTotal: Boolean = false,
    val ruleText: String,
)

internal data class CurriculumMajorEntry(
    val cohort: String,
    val cohortLabel: String,
    val collegeId: String,
    val collegeName: String,
    val major: CurriculumMajor,
)

internal object CurriculumCreditFormat {
    fun parseDecimalOrNull(raw: String?): BigDecimal? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching { BigDecimal(trimmed) }.getOrNull()
    }

    fun formatValueOrPending(raw: String?, unit: String = "学分"): String {
        val decimal = parseDecimalOrNull(raw) ?: return "待核对"
        val plain = decimal.stripTrailingZeros().toPlainString()
        return "$plain $unit"
    }

    fun isVerified(major: CurriculumMajor): Boolean = major.verificationStatus == "verified"

    fun additiveSumOrNull(major: CurriculumMajor): BigDecimal? {
        if (major.additiveModules.isEmpty()) return null
        var sum = BigDecimal.ZERO
        for (mod in major.additiveModules) {
            val dec = parseDecimalOrNull(mod.minCredits) ?: return null
            sum = sum.add(dec)
        }
        return sum
    }

    fun isCreditConserved(major: CurriculumMajor): Boolean {
        val expected = parseDecimalOrNull(major.graduationMinCredits) ?: return false
        val actual = additiveSumOrNull(major) ?: return false
        return actual.compareTo(expected) == 0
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

internal fun buildOfficialPdfPageUrl(source: CurriculumSource, pdfPage: Int): String? {
    if (!isAllowedUpcHttpsUrl(source.officialUrl)) return null
    val boundedPage = pdfPage.coerceIn(1, source.pageCount.coerceAtLeast(1))
    val base = source.officialUrl.substringBefore("#")
    return "$base#page=$boundedPage"
}

internal object CurriculumSearchEngine {
    fun filterAndRank(
        entries: Sequence<CurriculumMajorEntry>,
        query: String,
        cohortFilter: String? = null,
    ): List<CurriculumMajorEntry> {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        return entries.mapNotNull { item ->
            if (cohortFilter != null && item.cohort != cohortFilter) return@mapNotNull null
            val name = item.major.majorName.lowercase()
            val code = item.major.majorCode.orEmpty().lowercase()
            val college = item.collegeName.lowercase()
            val type = item.major.programType.lowercase()
            val score = when {
                name == normalized || code == normalized -> 100
                name.startsWith(normalized) || code.startsWith(normalized) -> 85
                name.contains(normalized) -> 70
                college.contains(normalized) -> 50
                type.contains(normalized) -> 30
                else -> 0
            }
            if (score > 0) item to score else null
        }.sortedWith(
            compareByDescending<Pair<CurriculumMajorEntry, Int>> { it.second }
                .thenByDescending { it.first.cohort }
                .thenBy { it.first.collegeName }
                .thenBy { it.first.major.majorName },
        ).map { it.first }.toList()
    }
}
