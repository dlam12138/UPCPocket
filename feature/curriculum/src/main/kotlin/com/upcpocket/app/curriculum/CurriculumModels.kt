package com.upcpocket.app.curriculum

import android.net.Uri
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
internal data class CurriculumIndex(
    val schemaVersion: Int,
    val dataVersion: String,
    val checkedOn: String,
    val disclaimer: String,
    val courseCatalogFile: String? = null,
    val generalElectiveFiles: Map<String, String> = emptyMap(),
    val sources: List<CurriculumSource>,
    val cohorts: List<CurriculumCohortEntry>,
)

@Serializable
internal data class CurriculumSource(
    val sourceId: String,
    val cohort: String,
    val title: String,
    val officialUrl: String? = null,
    val sourcePageUrl: String? = null,
    val sourceEdition: String? = null,
    val pdfSha256: String,
    val pageCount: Int,
    val checkedOn: String,
)

@Serializable
internal data class CurriculumExternalLink(
    val collegeId: String,
    val collegeName: String,
    val officialUrl: String,
    val note: String? = null,
)

@Serializable
internal data class CurriculumCohortEntry(
    val cohort: String,
    val label: String,
    val coverageType: String,
    val coverageNote: String,
    val externalLinks: List<CurriculumExternalLink> = emptyList(),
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
    val startPdfPage: Int = pdfPage,
    val endPdfPage: Int = pdfPage,
    val printedPage: Int? = null,
    val detailRef: String? = null,
    val detailStatus: String = "summary_only",
    val courseCount: Int = 0,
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

@Serializable
internal data class CourseCatalog(
    val schemaVersion: Int = 2,
    val courses: Map<String, List<String>> = emptyMap(),
) {
    fun resolveName(
        courseCode: String?,
        nameOverride: String?,
        englishNameOverride: String?,
    ): Pair<String, String?> {
        val entry = courseCode?.let { courses[it] }
        val zh = nameOverride?.takeIf { it.isNotBlank() }
            ?: entry?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: courseCode.orEmpty()
        val en = englishNameOverride?.takeIf { it.isNotBlank() }
            ?: entry?.getOrNull(1)?.takeIf { it.isNotBlank() }
        return zh to en
    }
}

@Serializable
internal data class CurriculumDetailShard(
    val schemaVersion: Int = 2,
    val cohort: String,
    val collegeId: String,
    val majors: List<CurriculumMajorDetail> = emptyList(),
)

@Serializable
internal data class CurriculumMajorDetail(
    @SerialName("id") val majorId: String,
    @SerialName("si") val sourceId: String,
    @SerialName("sp") val startPdfPage: Int,
    @SerialName("ep") val endPdfPage: Int,
    @SerialName("ds") val detailStatus: String,
    @SerialName("dn") val detailNotes: List<String> = emptyList(),
    @SerialName("sec") val sections: List<CurriculumTextSection> = emptyList(),
    @SerialName("dir") val directions: List<CurriculumDirection> = emptyList(),
    @SerialName("cg") val courseGroups: List<CurriculumCourseGroup> = emptyList(),
    @SerialName("cf") val conflicts: List<CurriculumSourceConflict> = emptyList(),
)

@Serializable
internal data class CurriculumTextSection(
    @SerialName("i") val id: String,
    @SerialName("t") val sectionType: String,
    @SerialName("ti") val title: String,
    @SerialName("pg") val pdfPage: Int,
    @SerialName("p") val paragraphs: List<String> = emptyList(),
    @SerialName("b") val bullets: List<String> = emptyList(),
)

@Serializable
internal data class CurriculumDirection(
    @SerialName("c") val code: String,
    @SerialName("n") val name: String,
    @SerialName("no") val note: String? = null,
)

@Serializable
internal data class CurriculumCourseGroup(
    @SerialName("i") val groupId: String,
    @SerialName("ti") val title: String,
    @SerialName("sc") val scope: String,
    @SerialName("cat") val category: String,
    @SerialName("mc") val minCredits: String? = null,
    @SerialName("sr") val selectionRule: String? = null,
    @SerialName("cm") val catalogMode: String = "enumerated",
    @SerialName("pg") val pdfPage: Int = 1,
    @SerialName("c") val courses: List<CourseOffering> = emptyList(),
)

@Serializable
internal data class CourseOffering(
    @SerialName("i") val offeringId: String,
    @SerialName("c") val courseCode: String? = null,
    @SerialName("no") val nameOverride: String? = null,
    @SerialName("eo") val englishNameOverride: String? = null,
    @SerialName("cr") val credits: String? = null,
    @SerialName("th") val totalHours: String? = null,
    @SerialName("lh") val lectureHours: String? = null,
    @SerialName("bh") val labHours: String? = null,
    @SerialName("ch") val computerHours: String? = null,
    @SerialName("ph") val practiceHours: String? = null,
    @SerialName("eh") val extraHours: String? = null,
    @SerialName("w") val weeksText: String? = null,
    @SerialName("sr") val semesterRaw: String? = null,
    @SerialName("s") val semesters: List<String> = emptyList(),
    @SerialName("r") val required: Boolean = true,
    @SerialName("p") val isPractice: Boolean = false,
    @SerialName("co") val isCore: Boolean = false,
    @SerialName("st") val stage: String? = null,
    @SerialName("d") val directionCodes: List<String> = emptyList(),
    @SerialName("n") val note: String? = null,
    @SerialName("pg") val pdfPage: Int = 1,
    @SerialName("nr") val needsReview: Boolean = false,
)

@Serializable
internal data class CurriculumSourceConflict(
    @SerialName("mn") val moduleName: String,
    @SerialName("sv") val summaryValue: String,
    @SerialName("sp") val summaryPdfPage: Int,
    @SerialName("dv") val detailValue: String,
    @SerialName("dp") val detailPdfPage: Int,
    @SerialName("ds") val description: String,
)

@Serializable
internal data class GeneralElectiveCatalog(
    val schemaVersion: Int = 2,
    val cohort: String,
    val sourceId: String,
    val sourceTitle: String,
    val officialUrl: String? = null,
    val checkedOn: String,
    val snapshotNotice: String,
    val modules: List<GeneralElectiveModule> = emptyList(),
)

@Serializable
internal data class GeneralElectiveModule(
    val moduleId: String,
    val moduleName: String,
    val courses: List<GeneralElectiveCourse> = emptyList(),
)

@Serializable
internal data class GeneralElectiveCourse(
    val courseCode: String,
    val courseName: String,
    val credits: String? = null,
    val totalHours: String? = null,
    val weeksText: String? = null,
    val semesterRaw: String? = null,
    val isCore20: Boolean = false,
    val note: String? = null,
    val pdfPage: Int = 1,
)

internal data class CurriculumMajorEntry(
    val cohort: String,
    val cohortLabel: String,
    val collegeId: String,
    val collegeName: String,
    val major: CurriculumMajor,
)

internal data class ResolvedCourseOffering(
    val offering: CourseOffering,
    val groupId: String,
    val groupTitle: String,
    val scope: String,
    val category: String,
    val zhName: String,
    val enName: String?,
)

internal data class CurriculumCourseFilter(
    val query: String = "",
    val semester: String? = null,
    val requiredOnly: Boolean? = null,
    val practiceOnly: Boolean = false,
    val coreOnly: Boolean = false,
    val directionCode: String? = null,
) {
    val hasActiveFilter: Boolean
        get() = query.isNotBlank() ||
            semester != null ||
            requiredOnly != null ||
            practiceOnly ||
            coreOnly ||
            directionCode != null
}

internal object CurriculumCreditFormat {
    /** Progress thresholds accept only bounded unsigned ordinary decimal text. */
    fun parseProgressCredit(raw: String?): BigDecimal? {
        val text = raw?.trim() ?: return null
        if (text.length > 32 || !text.matches(Regex("[0-9]+(?:\\.[0-9]+)?"))) return null
        return text.toBigDecimalOrNull()
    }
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

    fun semesterSortKey(semester: String): Int {
        val clean = semester.trim().uppercase()
        if (clean.startsWith("S")) {
            val sNum = clean.removePrefix("S").toIntOrNull()
            if (sNum != null) return 100 + sNum
        }
        val num = clean.toIntOrNull()
        if (num != null) return num
        return 999
    }

    fun formatSemesterLabel(semester: String): String {
        val clean = semester.trim().uppercase()
        return if (clean.startsWith("S")) "夏季学期 $clean" else "第 $clean 学期"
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
    val officialUrl = source.officialUrl ?: return null
    if (!isAllowedUpcHttpsUrl(officialUrl)) return null
    val boundedPage = pdfPage.coerceIn(1, source.pageCount.coerceAtLeast(1))
    val base = officialUrl.substringBefore("#")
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
                name.contains(normalized) || code.contains(normalized) -> 70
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

internal object CurriculumDetailSearchEngine {
    fun resolveAllCourses(
        detail: CurriculumMajorDetail,
        catalog: CourseCatalog?,
    ): List<ResolvedCourseOffering> {
        val result = mutableListOf<ResolvedCourseOffering>()
        for (group in detail.courseGroups) {
            for (offering in group.courses) {
                val (zh, en) = catalog?.resolveName(
                    courseCode = offering.courseCode,
                    nameOverride = offering.nameOverride,
                    englishNameOverride = offering.englishNameOverride,
                ) ?: (
                    (offering.nameOverride ?: offering.courseCode.orEmpty()) to offering.englishNameOverride
                    )
                result.add(
                    ResolvedCourseOffering(
                        offering = offering,
                        groupId = group.groupId,
                        groupTitle = group.title,
                        scope = group.scope,
                        category = group.category,
                        zhName = zh,
                        enName = en,
                    ),
                )
            }
        }
        return result
    }

    fun filterCourses(
        resolvedCourses: List<ResolvedCourseOffering>,
        filter: CurriculumCourseFilter,
    ): List<ResolvedCourseOffering> {
        val q = filter.query.trim().lowercase()
        val filtered = resolvedCourses.mapNotNull { item ->
            val o = item.offering
            if (filter.semester != null && !o.semesters.contains(filter.semester)) return@mapNotNull null
            if (filter.requiredOnly != null && o.required != filter.requiredOnly) return@mapNotNull null
            if (filter.practiceOnly && !o.isPractice) return@mapNotNull null
            if (filter.coreOnly && !o.isCore) return@mapNotNull null
            if (filter.directionCode != null && !o.directionCodes.contains(filter.directionCode)) return@mapNotNull null

            if (q.isEmpty()) return@mapNotNull item to 0

            val code = o.courseCode.orEmpty().lowercase()
            val zh = item.zhName.lowercase()
            val en = item.enName.orEmpty().lowercase()
            val note = o.note.orEmpty().lowercase()
            val score = when {
                code.isNotEmpty() && code == q -> 100
                code.isNotEmpty() && code.startsWith(q) -> 85
                zh == q -> 80
                zh.startsWith(q) -> 70
                zh.contains(q) -> 60
                en.contains(q) -> 45
                note.contains(q) -> 25
                else -> 0
            }
            if (score > 0) item to score else null
        }

        return if (q.isEmpty()) {
            filtered.map { it.first }
        } else {
            filtered.sortedByDescending { it.second }.map { it.first }
        }
    }

    fun collectAvailableSemesters(detail: CurriculumMajorDetail): List<String> {
        val set = linkedSetOf<String>()
        for (group in detail.courseGroups) {
            for (course in group.courses) {
                for (sem in course.semesters) {
                    if (sem.isNotBlank()) set.add(sem)
                }
            }
        }
        return set.sortedBy { CurriculumCreditFormat.semesterSortKey(it) }
    }
}

internal enum class PracticeUnit { HOURS, WEEKS, UNKNOWN }

internal data class CurriculumWorkload(
    val theory: BigDecimal?, val practice: BigDecimal?, val weeks: String?, val extra: String?,
    val componentCredits: Map<String, BigDecimal>?, val militaryWeeks: Boolean, val practiceUnit: PracticeUnit,
)

internal fun curriculumWorkload(course: CourseOffering): CurriculumWorkload {
    val parse = CurriculumCreditFormat::parseDecimalOrNull
    fun equalsNumber(raw: String?, value: Int): Boolean = parse(raw)?.compareTo(BigDecimal(value)) == 0
    fun absentOrZero(raw: String?): Boolean = raw.isNullOrBlank() || equalsNumber(raw, 0)
    val totalIsThreeWeeks = equalsNumber(course.totalHours, 3) || course.totalHours?.trim() == "3周" ||
        (course.totalHours.isNullOrBlank() && course.weeksText?.trim() == "3周")
    val militaryWeeks = course.courseCode == "ARM010111021" && equalsNumber(course.credits, 2) &&
        equalsNumber(course.practiceHours, 3) && totalIsThreeWeeks &&
        (course.weeksText.isNullOrBlank() || course.weeksText.trim() == "3周") &&
        listOf(course.lectureHours, course.labHours, course.computerHours).all(::absentOrZero)
    val weeks = if (militaryWeeks) "3周" else course.weeksText
    val raw = linkedMapOf("讲授" to course.lectureHours, "实验" to course.labHours, "上机" to course.computerHours, "实践" to course.practiceHours)
    val parsed = raw.filterValues { !it.isNullOrBlank() }.mapValues { parse(it.value) }
    val theory = parsed["讲授"]
    val total = parse(course.totalHours)
    val weekNumber = weeks?.trim()?.takeIf { it.endsWith("周") }?.removeSuffix("周")?.let(parse)
    val independentlyVerifiedHours = total != null && total > BigDecimal.ZERO && parsed.isNotEmpty() &&
        parsed.values.all { it != null && it >= BigDecimal.ZERO } &&
        parsed.values.filterNotNull().fold(BigDecimal.ZERO) { sum, value -> sum.add(value) }.compareTo(total) == 0 &&
        (weekNumber == null || total.compareTo(weekNumber) != 0 ||
            parsed.filterKeys { it != "实践" }.values.filterNotNull().any { it > BigDecimal.ZERO })
    val practiceNumber = parse(course.practiceHours)
    val practiceUnit = when {
        militaryWeeks -> PracticeUnit.WEEKS
        weeks.isNullOrBlank() || course.practiceHours.isNullOrBlank() -> PracticeUnit.HOURS
        independentlyVerifiedHours -> PracticeUnit.HOURS
        weekNumber != null && practiceNumber != null && weekNumber.compareTo(practiceNumber) == 0 -> PracticeUnit.WEEKS
        else -> PracticeUnit.UNKNOWN
    }
    val practiceParts = parsed.filterKeys { it != "讲授" && !(it == "实践" && practiceUnit != PracticeUnit.HOURS) }
    val practice = if (practiceParts.isEmpty() || practiceParts.values.any { it == null || it < BigDecimal.ZERO }) null
        else practiceParts.values.filterNotNull().fold(BigDecimal.ZERO) { sum, value -> sum.add(value) }
    val credits = parse(course.credits)
    var componentCredits: Map<String, BigDecimal>? = null
    if (!course.needsReview && weeks.isNullOrBlank() && course.courseCode?.startsWith("UPE") != true &&
        total != null && total > BigDecimal.ZERO && credits != null && credits > BigDecimal.ZERO &&
        parsed.isNotEmpty() && parsed.values.all { it != null && it >= BigDecimal.ZERO } &&
        parsed.values.filterNotNull().fold(BigDecimal.ZERO) { sum, value -> sum.add(value) }.compareTo(total) == 0
    ) {
        val converted = parsed.mapValues { (name, value) ->
            runCatching { value!!.divide(BigDecimal(if (name == "讲授") 16 else 24)) }.getOrNull()
        }
        if (converted.values.all { it != null } &&
            converted.values.filterNotNull().fold(BigDecimal.ZERO) { sum, value -> sum.add(value) }.compareTo(credits) == 0
        ) componentCredits = converted.mapValues { it.value!! }
    }
    return CurriculumWorkload(theory, practice, weeks, course.extraHours, componentCredits, militaryWeeks, practiceUnit)
}

internal fun curriculumHoursLabel(raw: String?): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return "原表未标注"
    val number = CurriculumCreditFormat.parseDecimalOrNull(text)
    return if (number != null && number >= BigDecimal.ZERO) "${number.stripTrailingZeros().toPlainString()} 学时" else "原表：$text"
}
