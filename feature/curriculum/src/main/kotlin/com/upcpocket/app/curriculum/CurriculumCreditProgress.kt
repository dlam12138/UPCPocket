package com.upcpocket.app.curriculum

import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale

internal data class CurriculumCreditProgressLine(
    val name: String,
    val earned: BigDecimal,
    val required: BigDecimal?,
    val remaining: BigDecimal?,
)

internal data class CurriculumCreditProgress(
    val categories: List<CurriculumCreditProgressLine>,
    val review: List<CurriculumGrade>,
    val manualReview: Set<String> = emptySet(),
)

private val progressWhitespace = Regex("\\s+")
private val progressDirection = Regex("方向\\s*[:：]\\s*([^，,；;。·]+)")
private val progressDirectionMarker = Regex("方向\\s*[:：]")
private val progressTotalRule = Regex(
    "^(?:至少修读|要求从本专业选修课程中至少取得)([0-9]+(?:\\.[0-9]+)?)学分(?:通识教育选修课程)?(?:[，,。；;]|$)",
)
private val nonDirectionKeys = setOf(
    "公共课程", "公共课", "公共平台课程", "通识教育课程", "通识教育", "通识课程",
    "学科基础课程", "学科基础", "专业基础类", "数理基础类", "大类基础课程", "大类平台课程",
    "专业课程", "专业课", "专业选修", "专业选修课程", "专业选修课", "专业必修", "专业必修课程",
    "本科课程", "研究生课程", "不分方向", "(不分方向)", "跨方向类", "跨学科课程", "主方向",
).map { it.lowercase(Locale.ROOT) }.toSet()
private val generalElectiveNatureKeys = setOf(
    "通识选修", "通识选修课", "通识选修课程", "公选", "公选课", "公共选修", "公共选修课", "公共选修课程",
)
private val explicitRequiredNatureKeys = setOf(
    "必修", "必修课", "必修课程", "公共必修", "公共必修课", "通识必修", "通识必修课",
    "专业必修", "专业必修课", "专业基础", "专业基础课", "大类基础", "学科基础",
)

private fun progressKey(value: String?): String = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFKC)
    .trim().lowercase(Locale.ROOT).replace(progressWhitespace, "")

internal fun curriculumModuleKey(name: String): String? = when {
    "第二课堂" in name -> null
    name == "必修课程" || "本科阶段必修" in name -> "under_required"
    name == "选修课程" || "本科阶段选修" in name -> "under_elective"
    "通识必修" in name -> "general_required"
    "通识选修" in name -> "general_elective"
    "大类基础" in name || "学科基础" in name || "专业基础" in name -> "foundation"
    "专业必修" in name -> "major_required"
    "专业选修" in name -> "major_elective"
    "科研训练" in name -> "research_training"
    "跨学科" in name -> "interdisciplinary"
    else -> null
}
private fun moduleKey(name: String): String? = curriculumModuleKey(name)

internal fun CurriculumTarget.progressStorageKey(): String =
    listOf(cohort, collegeId, majorId, directionCode.orEmpty()).joinToString("|")

internal fun curriculumProgressCourseKey(grade: CurriculumGrade): String? {
    val code = progressKey(grade.code)
    if (code.isNotEmpty()) return "c:$code"
    val name = progressKey(grade.name)
    return if (name.isNotEmpty()) "n:$name" else null
}

internal fun CurriculumCreditProgress.manualReviewCourses(courses: List<CurriculumGrade>): List<CurriculumGrade> {
    if (manualReview.isEmpty()) return emptyList()
    return courses.filter { curriculumProgressCourseKey(it) in manualReview }
}

private data class ProgressCandidate(
    val code: String, val name: String, val identity: String, val category: String?,
    val inScope: Boolean, val reliable: Boolean,
)

private fun CurriculumMajor.hasLegacyCreditSummary(): Boolean =
    additiveModules.all { it.name == "必修课程" || it.name == "选修课程" }

internal fun CurriculumMajor.usesOfficial2023PlanWideElectives(detail: CurriculumMajorDetail): Boolean =
    sourceId == "2023_official" && detail.sourceId == sourceId && hasLegacyCreditSummary() &&
        additiveModules.any { it.name == "选修课程" }

internal fun calculateCurriculumProgress(
    major: CurriculumMajor,
    detail: CurriculumMajorDetail,
    catalog: CourseCatalog?,
    generalElectives: GeneralElectiveCatalog?,
    directionCode: String?,
    grades: List<CurriculumGrade>,
    manualAssignments: Map<String, String> = emptyMap(),
): CurriculumCreditProgress {
    val modules = major.additiveModules.filter { moduleKey(it.name) != null }
    val combined = modules.any { moduleKey(it.name) == "under_required" || moduleKey(it.name) == "under_elective" }
    // Legacy summaries give only plan-wide required/elective amounts. A mismatch
    // with the stated total cannot identify which of those amounts is wrong.
    val legacySummary = major.hasLegacyCreditSummary()
    val official2023PlanTotal = major.usesOfficial2023PlanWideElectives(detail)
    val statedTotal = CurriculumCreditFormat.parseProgressCredit(major.graduationMinCredits)
    val moduleTotal = CurriculumCreditFormat.additiveSumOrNull(major)
    val legacyTotalConflict = legacySummary && statedTotal != null && moduleTotal != null &&
        moduleTotal.compareTo(statedTotal) != 0
    val allowedCategories = if (combined) {
        setOf(
            "general_required", "general_elective", "foundation", "major_required",
            "major_elective", "interdisciplinary", "research_training", "practice", "other",
        )
    } else {
        setOf(
            "general_required", "general_elective", "foundation", "major_required",
            "major_elective", "interdisciplinary", "research_training",
        )
    }
    fun groupCategory(group: CurriculumCourseGroup, course: CourseOffering): String? {
        if ("第二课堂" in group.title) return null
        if (group.category !in allowedCategories) return null
        return if (combined) {
            if (("专业必修" in group.title && !course.required) ||
                ("专业选修" in group.title && course.required)) return null
            if (course.required) "under_required" else "under_elective"
        } else group.category
    }
    val candidates = detail.courseGroups.flatMap { group ->
        group.courses.map { course ->
            val code = progressKey(course.courseCode)
            val name = course.nameOverride?.takeIf { it.isNotBlank() }
                ?: catalog?.courses?.get(course.courseCode)?.firstOrNull().orEmpty()
            val realNoteDirections = progressDirection.findAll(course.note.orEmpty())
                .map { progressKey(it.groupValues[1]) }
                .filter { it.isNotEmpty() && it !in nonDirectionKeys }
                .toList()
            val noteHasDirection = realNoteDirections.isNotEmpty() || (
                progressDirectionMarker.containsMatchIn(course.note.orEmpty()) &&
                    progressDirection.findAll(course.note.orEmpty()).none { progressKey(it.groupValues[1]) in nonDirectionKeys }
                )
            val noteCodes = if (noteHasDirection && realNoteDirections.isNotEmpty()) {
                detail.directions.filter {
                    val dirCodeKey = progressKey(it.code)
                    val dirNameKey = progressKey(it.name)
                    realNoteDirections.any { label -> dirCodeKey == label || dirNameKey == label }
                }.map { it.code }.toSet()
            } else emptySet()
            val structured = course.directionCodes.toSet()
            val category = groupCategory(group, course)
            // The 2023 plan-wide elective total counts courses from more than one
            // direction. The plan's direction-specific minima are separate rules.
            val countsAcrossDirections = official2023PlanTotal && category == "under_elective"
            val validDirection = when {
                noteHasDirection && noteCodes.size != 1 -> false
                noteHasDirection && structured.isNotEmpty() && structured != noteCodes -> false
                noteHasDirection -> countsAcrossDirections || (directionCode != null && directionCode in noteCodes)
                structured.isNotEmpty() && countsAcrossDirections ->
                    structured.all { code -> detail.directions.any { it.code == code } }
                structured.isNotEmpty() -> directionCode != null && directionCode in structured
                else -> true
            }
            ProgressCandidate(code, progressKey(name), if (code.isNotEmpty()) "c:$code" else "o:${course.offeringId}",
                category, group.scope == "major" && course.stage !in setOf("M", "D") && validDirection,
                !course.needsReview)
        }
    }
    val electiveCandidates = generalElectives?.modules.orEmpty().flatMap { module ->
        module.courses.map {
            val code = progressKey(it.courseCode)
            ProgressCandidate(code, progressKey(it.courseName), if (code.isNotEmpty()) "c:$code" else "e:${module.moduleId}:${it.courseName}",
                if (combined) "under_elective" else "general_elective", true, true)
        }
    }
    fun index(items: List<ProgressCandidate>, key: (ProgressCandidate) -> String) =
        items.filter { key(it).isNotEmpty() }.groupBy(key)
    val primaryByCode = index(candidates) { it.code }
    val primaryByName = index(candidates) { it.name }
    val electiveByCode = index(electiveCandidates) { it.code }
    val electiveByName = index(electiveCandidates) { it.name }
    val review = mutableListOf<CurriculumGrade>()
    val manualReviewKeys = mutableSetOf<String>()
    val assignments = mutableMapOf<String, MutableList<Pair<String, CurriculumGrade>>>()
    val validModuleKeys = modules.mapNotNull { moduleKey(it.name) }.toSet()
    for (grade in grades) {
        if (grade.outcome == CurriculumGradeOutcome.NOT_PASSED) continue
        if (grade.outcome == CurriculumGradeOutcome.REVIEW || grade.credits == null || grade.credits <= BigDecimal.ZERO) {
            review += grade
            continue
        }
        val code = progressKey(grade.code)
        val name = progressKey(grade.name)
        if (code.isEmpty() && name.isEmpty()) {
            review += grade
            continue
        }
        val natureKey = progressKey(grade.nature)
        val geTarget = if (combined) "under_elective" else "general_elective"
        val isExplicitGe = natureKey in generalElectiveNatureKeys
        val isExplicitRequired = natureKey in explicitRequiredNatureKeys
        val requiredCategories = setOf("general_required", "foundation", "major_required", "under_required")
        val hits: List<ProgressCandidate>
        val allNameHits: List<ProgressCandidate>
        if (code.isNotEmpty()) {
            hits = primaryByCode[code] ?: electiveByCode[code].orEmpty()
            allNameHits = emptyList()
        } else if (isExplicitGe) {
            val gePrimary = primaryByName[name].orEmpty().filter { it.category == geTarget }
            hits = (gePrimary + electiveByName[name].orEmpty()).distinctBy { it.identity }
            allNameHits = hits
        } else {
            val primary = primaryByName[name]
            hits = primary ?: electiveByName[name].orEmpty()
            allNameHits = if (isExplicitRequired && primary != null && primary.any { it.inScope && it.category in requiredCategories }) {
                primary
            } else {
                primaryByName[name].orEmpty() + electiveByName[name].orEmpty()
            }
        }
        val eligible = hits.filter { it.inScope }
        val categories = eligible.map { it.category }.distinct()
        val ids = eligible.map { it.identity }.distinct()
        val ambiguousName = code.isEmpty() && allNameHits.map { it.identity }.distinct().size > 1
        val category = when {
            !ambiguousName && eligible.isNotEmpty() && eligible.all { it.reliable } && categories.size == 1 && ids.size == 1 -> categories.single()
            hits.isNotEmpty() -> null
            isExplicitGe -> geTarget
            else -> null
        }
        val manualKey = curriculumProgressCourseKey(grade)?.let { manualAssignments[it] }
            ?.takeIf { it in validModuleKeys }
        val effectiveCategory = if (category == null || category !in validModuleKeys) manualKey else category
        if (manualKey != null && effectiveCategory == manualKey && (category == null || category != manualKey)) {
            curriculumProgressCourseKey(grade)?.let { manualReviewKeys += it }
        }
        if (effectiveCategory == null) {
            review += grade
            continue
        }
        // A unique catalog identity also unifies a coded attempt with a name-only retake.
        val identity = ids.singleOrNull() ?: if (code.isNotEmpty()) "c:$code" else "n:$name"
        assignments.getOrPut(identity) { mutableListOf() }.add(effectiveCategory to grade)
    }
    val earned = mutableMapOf<String, BigDecimal>()
    for (attempts in assignments.values) {
        val categories = attempts.map { it.first }.distinct()
        if (categories.size != 1) {
            review.addAll(attempts.map { it.second })
            continue
        }
        val category = categories.single()
        val credit = attempts.mapNotNull { it.second.credits }.maxOrNull() ?: continue
        earned[category] = (earned[category] ?: BigDecimal.ZERO) + credit
    }
    val lines = modules.groupBy { moduleKey(it.name)!! }.map { (key, group) ->
        val values = group.map { CurriculumCreditFormat.parseProgressCredit(it.minCredits) }
        val conflicted = detail.conflicts.any { conflict ->
            moduleKey(conflict.moduleName) == key || group.any { it.name == conflict.moduleName }
        }
        val groupConflict = detail.courseGroups.any { courseGroup ->
            courseGroup.scope == "major" && group.any { module ->
                val summary = CurriculumCreditFormat.parseProgressCredit(module.minCredits)
                val groupValue = CurriculumCreditFormat.parseProgressCredit(courseGroup.minCredits)
                val ruleValue = progressTotalRule.find(progressKey(courseGroup.selectionRule))
                    ?.groupValues?.get(1)?.let(CurriculumCreditFormat::parseProgressCredit)
                progressKey(module.name) == progressKey(courseGroup.title) && summary != null &&
                    listOfNotNull(groupValue, ruleValue).any { it.compareTo(summary) != 0 }
            }
        }
        val required = values.firstOrNull()?.takeIf { value ->
            !legacyTotalConflict && !conflicted && !groupConflict && value >= BigDecimal.ZERO &&
                values.all { it != null && it.compareTo(value) == 0 }
        }
        val completed = earned[key] ?: BigDecimal.ZERO
        CurriculumCreditProgressLine(group.first().name, completed, required,
            required?.subtract(completed)?.max(BigDecimal.ZERO))
    }
    return CurriculumCreditProgress(lines, review, manualReviewKeys)
}
