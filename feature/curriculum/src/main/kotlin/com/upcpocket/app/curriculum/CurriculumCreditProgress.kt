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
)

private val progressWhitespace = Regex("\\s+")
private val progressDirection = Regex("方向\\s*[:：]\\s*([^，,；;。·]+)")
private val progressDirectionMarker = Regex("方向\\s*[:：]")
private val progressTotalRule = Regex(
    "^(?:至少修读|要求从本专业选修课程中至少取得)([0-9]+(?:\\.[0-9]+)?)学分(?:通识教育选修课程)?(?:[，,。；;]|$)",
)

private fun progressKey(value: String?): String = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFKC)
    .trim().lowercase(Locale.ROOT).replace(progressWhitespace, "")

private fun moduleKey(name: String): String? = when {
    "第二课堂" in name -> null
    name == "必修课程" || "本科阶段必修" in name -> "under_required"
    name == "选修课程" || "本科阶段选修" in name -> "under_elective"
    "通识必修" in name -> "general_required"
    "通识选修" in name -> "general_elective"
    "大类基础" in name || "学科基础" in name -> "foundation"
    "专业必修" in name -> "major_required"
    "专业选修" in name -> "major_elective"
    "跨学科" in name -> "interdisciplinary"
    else -> null
}

private data class ProgressCandidate(
    val code: String, val name: String, val identity: String, val category: String?,
    val inScope: Boolean, val reliable: Boolean,
)

internal fun calculateCurriculumProgress(
    major: CurriculumMajor,
    detail: CurriculumMajorDetail,
    catalog: CourseCatalog?,
    generalElectives: GeneralElectiveCatalog?,
    directionCode: String?,
    grades: List<CurriculumGrade>,
): CurriculumCreditProgress {
    val modules = major.additiveModules.filter { moduleKey(it.name) != null }
    val combined = modules.any { moduleKey(it.name) == "under_required" || moduleKey(it.name) == "under_elective" }
    fun groupCategory(group: CurriculumCourseGroup, course: CourseOffering): String? {
        if ("第二课堂" in group.title) return null
        if (group.category !in setOf("general_required", "general_elective", "foundation", "major_required", "major_elective", "interdisciplinary")) return null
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
            val noteMatch = progressDirection.find(course.note.orEmpty())
            val noteHasDirection = progressDirectionMarker.containsMatchIn(course.note.orEmpty())
            val noteDirection = noteMatch?.groupValues?.get(1)?.let(::progressKey)
            val noteCodes = if (noteHasDirection) detail.directions.filter {
                progressKey(it.code) == noteDirection || progressKey(it.name) == noteDirection
            }.map { it.code }.toSet() else emptySet()
            val structured = course.directionCodes.toSet()
            val validDirection = when {
                noteHasDirection && noteCodes.size != 1 -> false
                noteHasDirection && structured.isNotEmpty() && structured != noteCodes -> false
                noteHasDirection -> directionCode != null && directionCode in noteCodes
                structured.isNotEmpty() -> directionCode != null && directionCode in structured
                else -> true
            }
            ProgressCandidate(code, progressKey(name), if (code.isNotEmpty()) "c:$code" else "o:${course.offeringId}",
                groupCategory(group, course), group.scope == "major" && course.stage !in setOf("M", "D") && validDirection,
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
    val assignments = mutableMapOf<String, MutableList<Pair<String, CurriculumGrade>>>()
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
        val primary = if (code.isNotEmpty()) primaryByCode[code] else primaryByName[name]
        val hits = primary ?: (if (code.isNotEmpty()) electiveByCode[code] else electiveByName[name]).orEmpty()
        val eligible = hits.filter { it.inScope }
        val categories = eligible.map { it.category }.distinct()
        val ids = eligible.map { it.identity }.distinct()
        val allNameHits = if (code.isEmpty()) primaryByName[name].orEmpty() + electiveByName[name].orEmpty() else emptyList()
        val ambiguousName = code.isEmpty() && allNameHits.map { it.identity }.distinct().size > 1
        val category = when {
            !ambiguousName && eligible.isNotEmpty() && eligible.all { it.reliable } && categories.size == 1 && ids.size == 1 -> categories.single()
            hits.isNotEmpty() -> null
            progressKey(grade.nature) in setOf("通识选修", "通识选修课", "通识选修课程", "公选", "公选课", "公共选修", "公共选修课", "公共选修课程") ->
                if (combined) "under_elective" else "general_elective"
            else -> null
        }
        if (category == null || modules.none { moduleKey(it.name) == category }) {
            review += grade
            continue
        }
        // A unique catalog identity also unifies a coded attempt with a name-only retake.
        val identity = ids.singleOrNull() ?: if (code.isNotEmpty()) "c:$code" else "n:$name"
        assignments.getOrPut(identity) { mutableListOf() }.add(category to grade)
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
        val values = group.map { CurriculumCreditFormat.parseDecimalOrNull(it.minCredits) }
        val conflicted = detail.conflicts.any { conflict ->
            moduleKey(conflict.moduleName) == key || group.any { it.name == conflict.moduleName }
        }
        val groupConflict = detail.courseGroups.any { courseGroup ->
            courseGroup.scope == "major" && group.any { module ->
                val summary = CurriculumCreditFormat.parseDecimalOrNull(module.minCredits)
                val groupValue = CurriculumCreditFormat.parseDecimalOrNull(courseGroup.minCredits)
                val ruleValue = progressTotalRule.find(progressKey(courseGroup.selectionRule))
                    ?.groupValues?.get(1)?.let(CurriculumCreditFormat::parseDecimalOrNull)
                progressKey(module.name) == progressKey(courseGroup.title) && summary != null &&
                    listOfNotNull(groupValue, ruleValue).any { it.compareTo(summary) != 0 }
            }
        }
        val required = values.firstOrNull()?.takeIf { value ->
            !conflicted && !groupConflict && value >= BigDecimal.ZERO && values.all { it != null && it.compareTo(value) == 0 }
        }
        val completed = earned[key] ?: BigDecimal.ZERO
        CurriculumCreditProgressLine(group.first().name, completed, required,
            required?.subtract(completed)?.max(BigDecimal.ZERO))
    }
    return CurriculumCreditProgress(lines, review)
}
