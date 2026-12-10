package com.upcpocket.app.curriculum

import kotlinx.serialization.Serializable
import java.io.IOException
import java.text.Normalizer

/** Read-only projection of the bundled public sources, independent of progress and account state. */
public interface CurriculumPublicReader {
    public suspend fun search(query: String, cohort: String? = null): CurriculumPublicSearch
    public suspend fun plan(majorId: String, filter: CurriculumPlanFilter = CurriculumPlanFilter()): CurriculumPublicPlan?
}

public data class CurriculumPublicSearch(
    val matches: List<CurriculumPublicMajor>,
    val totalMatched: Int,
    val checkedOn: String,
)

@Serializable
public data class CurriculumPublicMajor(
    val cohort: String,
    val collegeId: String,
    val collegeName: String,
    val majorId: String,
    val majorName: String,
    val majorCode: String?,
    val programType: String,
    val graduationMinCredits: String?,
    val verificationStatus: String,
    val detailStatus: String,
    val courseCount: Int,
)

public data class CurriculumPlanFilter(
    val cohort: String? = null,
    val semester: String? = null,
    val requiredOnly: Boolean = false,
    val direction: String? = null,
    val courseQuery: String? = null,
) {
    public companion object {
        public fun supportsSemester(value: String): Boolean = normalizedSemester(value) != null
    }
}

public data class CurriculumPublicPlan(
    val overview: CurriculumPublicOverview,
    val courses: List<CurriculumPublicCourse>,
    val totalMatched: Int,
)

@Serializable
public data class CurriculumPublicOverview(
    val cohort: String,
    val collegeName: String,
    val majorId: String,
    val majorName: String,
    val graduationMinCredits: String?,
    val recommendedTotalCredits: String?,
    val verificationStatus: String,
    val verificationNote: String?,
    val detailStatus: String,
    val disclaimer: String,
    val additiveModules: List<CurriculumPublicCreditModule>,
    val directions: List<CurriculumPublicDirection>,
    val trackRules: List<String>,
    val notes: List<String>,
    val sourceTitle: String?,
    val officialUrl: String?,
    val checkedOn: String,
)

@Serializable
public data class CurriculumPublicCreditModule(val name: String, val minCredits: String?)

@Serializable
public data class CurriculumPublicDirection(val code: String, val name: String, val note: String?)

@Serializable
public data class CurriculumPublicCourse(
    val courseCode: String?,
    val courseName: String,
    val credits: String?,
    val semesters: List<String>,
    val semesterRaw: String?,
    val required: Boolean,
    val isCore: Boolean,
    val isPractice: Boolean,
    val groupTitle: String,
    val category: String,
    val directionCodes: List<String>,
    val note: String?,
    val needsReview: Boolean,
)

internal class AssetCurriculumPublicReader(private val repository: CurriculumRepository) : CurriculumPublicReader {
    override suspend fun search(query: String, cohort: String?): CurriculumPublicSearch {
        val matches = repository.searchMajors(query, cohort)
        return CurriculumPublicSearch(
            matches.take(20).map { entry ->
                val major = entry.major
                CurriculumPublicMajor(
                    entry.cohort, entry.collegeId, entry.collegeName, major.majorId, major.majorName,
                    major.majorCode, major.programType, major.graduationMinCredits, major.verificationStatus,
                    major.detailStatus, major.courseCount,
                )
            },
            matches.size,
            repository.loadIndex().checkedOn,
        )
    }

    override suspend fun plan(majorId: String, filter: CurriculumPlanFilter): CurriculumPublicPlan? {
        val index = repository.loadIndex()
        val entry = repository.findMajor(majorId, filter.cohort) ?: return null
        val major = entry.major
        val detail = repository.loadMajorDetail(major)
        if (detail == null && major.detailRef != null) throw IOException("Missing public plan detail")
        val directions = detail?.directions.orEmpty()
        val source = index.sources.firstOrNull { it.sourceId == (detail?.sourceId ?: major.sourceId) }
        val overview = CurriculumPublicOverview(
            cohort = entry.cohort,
            collegeName = entry.collegeName,
            majorId = major.majorId,
            majorName = major.majorName,
            graduationMinCredits = major.graduationMinCredits,
            recommendedTotalCredits = major.recommendedTotalCredits,
            verificationStatus = major.verificationStatus,
            verificationNote = major.verificationNote,
            detailStatus = detail?.detailStatus ?: major.detailStatus,
            disclaimer = "公开培养方案仅供参考，实际执行计划与转专业补修、学分认定规则以教务系统及学院官方通知为准。",
            additiveModules = major.additiveModules.map { CurriculumPublicCreditModule(it.name, it.minCredits) },
            directions = directions.map { CurriculumPublicDirection(it.code, it.name, it.note) },
            trackRules = major.trackRules.toList(),
            notes = (major.notes + detail?.detailNotes.orEmpty()).distinct(),
            sourceTitle = source?.title,
            officialUrl = source?.let {
                buildOfficialPdfPageUrl(it, detail?.startPdfPage ?: major.startPdfPage)
                    ?: it.sourcePageUrl?.takeIf(::isAllowedUpcHttpsUrl)
            },
            checkedOn = source?.checkedOn ?: index.checkedOn,
        )
        if (detail == null || detail.courseGroups.isEmpty()) return CurriculumPublicPlan(overview, emptyList(), 0)
        val semester = filter.semester?.let(::normalizedSemester)
        val direction = filter.direction?.trim()
        val directionCodes = directions.filter { it.code.equals(direction, true) || it.name.equals(direction, true) }
            .map { it.code }.toSet()
        val query = filter.courseQuery?.trim().orEmpty()
        val matches = CurriculumDetailSearchEngine.resolveAllCourses(detail, repository.loadCourseCatalog()).filter { row ->
            val course = row.offering
            val matchesSemester = filter.semester == null || (semester != null && (
                course.semesters.any { normalizedSemester(it) == semester } ||
                    (course.semesters.isEmpty() && course.semesterRaw?.let(::normalizedSemester) == semester)
                ))
            matchesSemester && (!filter.requiredOnly || course.required) &&
                (direction == null || course.directionCodes.any { it in directionCodes }) &&
                (query.isEmpty() || listOfNotNull(course.courseCode, row.zhName, row.enName).any { it.contains(query, true) })
        }
        return CurriculumPublicPlan(overview, matches.take(100).map { row ->
            val course = row.offering
            CurriculumPublicCourse(
                course.courseCode, row.zhName, course.credits, course.semesters.toList(), course.semesterRaw,
                course.required, course.isCore, course.isPractice, row.groupTitle, row.category,
                course.directionCodes.toList(), course.note, course.needsReview,
            )
        }, matches.size)
    }
}

private val numericSemester = Regex("""(?:第)?(\d{1,2}|[一二三四五六七八九]|十[一二]?)(?:学期)?""")
private val yearHalfSemester = Regex("""(?:大|第)?([1-6一二三四五六])(?:年级|学年)?([上下])(?:学期)?""")

private fun normalizedSemester(raw: String): String? {
    val value = Normalizer.normalize(raw, Normalizer.Form.NFKC).filterNot(Char::isWhitespace).uppercase()
    if (value in setOf("S1", "S2", "S3", "S4")) return value
    numericSemester.matchEntire(value)?.groupValues?.get(1)?.let { number ->
        return semesterNumber(number)?.takeIf { it in 1..12 }?.toString()
    }
    val match = yearHalfSemester.matchEntire(value) ?: return null
    val year = semesterNumber(match.groupValues[1]) ?: return null
    return (year * 2 - if (match.groupValues[2] == "上") 1 else 0).toString()
}

private fun semesterNumber(value: String): Int? = value.toIntOrNull() ?: when (value) {
    "十" -> 10
    "十一" -> 11
    "十二" -> 12
    else -> "一二三四五六七八九".indexOf(value).takeIf { it >= 0 }?.plus(1)
}
