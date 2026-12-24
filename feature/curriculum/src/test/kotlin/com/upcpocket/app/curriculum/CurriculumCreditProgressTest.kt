package com.upcpocket.app.curriculum

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurriculumCreditProgressTest {
    private fun major(vararg modules: AdditiveCreditModule) = CurriculumMajor(
        majorId = "m", majorName = "专业", programType = "普通本科", verificationStatus = "verified",
        sourceId = "source", pdfPage = 1, additiveModules = modules.toList(),
    )
    private fun detail(vararg groups: CurriculumCourseGroup) = CurriculumMajorDetail(
        majorId = "m", sourceId = "source", startPdfPage = 1, endPdfPage = 1,
        detailStatus = "verified", courseGroups = groups.toList(),
    )
    private fun group(category: String, vararg courses: CourseOffering, title: String = category, scope: String = "major") =
        CurriculumCourseGroup(groupId = category, title = title, scope = scope, category = category, courses = courses.toList())
    private fun course(code: String, name: String, required: Boolean = true, directions: List<String> = emptyList(), stage: String? = null) =
        CourseOffering(offeringId = code, courseCode = code, nameOverride = name, required = required, directionCodes = directions, stage = stage)
    private fun grade(code: String?, name: String, credit: String = "1.5", nature: String? = null, outcome: CurriculumGradeOutcome = CurriculumGradeOutcome.PASSED) =
        CurriculumGrade(code, name, BigDecimal(credit), nature, outcome)

    @Test fun delayedTargetResultCannotOpenAfterTargetChangeOrNewerRequest() = kotlinx.coroutines.test.runTest {
        val target = CurriculumTarget("2026", "sample", "major", "A")
        val targets = kotlinx.coroutines.flow.MutableStateFlow<CurriculumTarget?>(target)
        var generation = 1
        assertEquals(true, isCurrentTargetRequest(targets, target, 1) { generation })
        targets.value = null
        assertEquals(false, isCurrentTargetRequest(targets, target, 1) { generation })
        targets.value = target.copy(directionCode = "B")
        assertEquals(false, isCurrentTargetRequest(targets, target, 1) { generation })
        targets.value = target
        generation = 2
        assertEquals(false, isCurrentTargetRequest(targets, target, 1) { generation })
    }

    @Test fun progressThresholdAcceptsOnlyUnsignedOrdinaryDecimal() {
        assertEquals(BigDecimal("137.5"), CurriculumCreditFormat.parseProgressCredit(" 137.5 "))
        listOf("+1", "-1", "1e2", ".5", "1.", "1,5", "9".repeat(33)).forEach {
            assertNull(CurriculumCreditFormat.parseProgressCredit(it))
        }
        val result = calculateCurriculumProgress(
            major(AdditiveCreditModule("专业必修课程", "1e2")),
            detail(group("major_required", course("A", "示例课程"))), null, null, null, emptyList(),
        )
        assertNull(result.categories.single().required)
        assertNull(result.categories.single().remaining)
    }

    @Test fun codePriorityNameNormalizationAndRetakeDeduplication() {
        val m = major(AdditiveCreditModule("大类基础课程", "4.25"), AdditiveCreditModule("专业选修课程", "2"))
        val d = detail(group("foundation", course("A1", "数学（1）")), group("major_elective", course("B1", "另一门", false)))
        val result = calculateCurriculumProgress(m, d, null, null, null, listOf(
            grade("A1", "另一门"), grade(null, "数学(1)"), grade("B1", "数学（1）", "0.75"),
        ))
        assertEquals(BigDecimal("1.5"), result.categories[0].earned)
        assertEquals(BigDecimal("2.75"), result.categories[0].remaining)
        assertEquals(BigDecimal("0.75"), result.categories[1].earned)
        assertEquals(emptyList<CurriculumGrade>(), result.review)
    }

    @Test fun ambiguousAndOutOfScopeCoursesAreReviewed() {
        val m = major(AdditiveCreditModule("通识必修课程", "10"), AdditiveCreditModule("跨学科课程", "4"))
        val d = detail(
            group("general_required", course("A", "同名"), course("D", "方向课", directions = listOf("A")), course("M", "研究生", stage = "M")),
            group("interdisciplinary", course("B", "同名"), course("S", "活动"), title = "第二课堂活动"),
            group("general_required", course("X", "辅修"), scope = "minor"),
        )
        val grades = listOf(grade(null, "同名"), grade("D", "方向课"), grade("M", "研究生"), grade("S", "活动", nature = "通识选修"), grade("X", "辅修"), grade("Q", "未知", outcome = CurriculumGradeOutcome.REVIEW))
        val result = calculateCurriculumProgress(m, d, null, null, null, grades)
        assertEquals(grades, result.review)
        assertEquals(BigDecimal.ZERO, result.categories[0].earned)
        assertEquals(BigDecimal("1.5"), calculateCurriculumProgress(m, d, null, null, "A", listOf(grades[1])).categories[0].earned)
    }

    @Test fun generalElectiveAndCombinedUndergraduateThresholds() {
        val m = major(AdditiveCreditModule("本科阶段必修课程", "100"), AdditiveCreditModule("本科阶段选修课程", "20"))
        val d = detail(group("major_required", course("A", "必修"), course("B", "选修", false)))
        val electives = GeneralElectiveCatalog(cohort = "2026", sourceId = "s", sourceTitle = "通识", officialUrl = "", checkedOn = "", snapshotNotice = "", modules = listOf(
            GeneralElectiveModule("g", "通识", listOf(GeneralElectiveCourse("C", "公选课"))),
        ))
        val unknown = grade("E", "未知", nature = "选修")
        val result = calculateCurriculumProgress(m, d, null, electives, null, listOf(
            grade("A", "必修", "2"), grade("B", "选修", "3"), grade("C", "公选课", "1"), grade("F", "其他", "0.5", "公共选修"), unknown,
        ))
        assertEquals(BigDecimal("2"), result.categories[0].earned)
        assertEquals(BigDecimal("4.5"), result.categories[1].earned)
        assertEquals(listOf(unknown), result.review)
    }

    @Test fun conflictsAndInvalidCreditsRemainUncertain() {
        val m = major(AdditiveCreditModule("专业必修课程", "10"), AdditiveCreditModule("第二课堂", "2"))
        val d = detail(group("major_required", course("A", "课程"))).copy(conflicts = listOf(
            CurriculumSourceConflict("专业必修课程", "10", 1, "11", 2, "不一致"),
        ))
        val invalid = grade("A", "课程", "0")
        val result = calculateCurriculumProgress(m, d, null, null, null, listOf(invalid, grade("A", "课程", outcome = CurriculumGradeOutcome.NOT_PASSED)))
        assertEquals(1, result.categories.size)
        assertNull(result.categories.single().required)
        assertNull(result.categories.single().remaining)
        assertEquals(listOf(invalid), result.review)
    }

    @Test fun selectedScopeAndDirectionTakePrecedenceOverIneligibleRows() {
        val m = major(AdditiveCreditModule("专业必修课程", "10"))
        val d = detail(
            group("major_required", course("A", "课程", directions = listOf("A"))),
            group("major_required", course("A", "课程", directions = listOf("B"))),
            group("major_required", course("A", "课程", stage = "M"), scope = "postgrad"),
            group("major_required", course("A", "课程"), scope = "minor"),
        )
        val result = calculateCurriculumProgress(m, d, null, null, "A", listOf(grade("A", "课程")))
        assertEquals(BigDecimal("1.5"), result.categories.single().earned)
        assertEquals(emptyList<CurriculumGrade>(), result.review)
        assertEquals(1, calculateCurriculumProgress(m, d, null, null, null, listOf(grade("A", "课程", nature = "公选课"))).review.size)
    }

    @Test fun identityAndNatureAreConservativeAndRetakesUseHighestCredit() {
        val m = major(AdditiveCreditModule("专业必修课程", "10"), AdditiveCreditModule("通识选修课程", "8"))
        val d = detail(group("major_required", course("A", "数学（1）"),
            CourseOffering(offeringId = "one", nameOverride = "同名"), CourseOffering(offeringId = "two", nameOverride = "同名")))
        val ambiguous = grade(null, "同名")
        val noIdentity = grade(null, "", nature = "公选课")
        val negativeNature = grade("N", "未知", nature = "非通识选修")
        val result = calculateCurriculumProgress(m, d, null, null, null, listOf(
            grade("A", "数学（1）", "1"), grade(null, "数学(1)", "2.5"), ambiguous, noIdentity, negativeNature,
        ))
        assertEquals(BigDecimal("2.5"), result.categories[0].earned)
        assertEquals(listOf(ambiguous, noIdentity, negativeNature), result.review)
    }

    @Test fun originalDirectionNotesRequireAnUnambiguousSelectedDirection() {
        val m = major(AdditiveCreditModule("本科阶段选修课程", "14"))
        val d = detail(group("major_required",
            CourseOffering("ocean", courseCode = "SPE422211040", required = false, stage = "B", note = "方向：海洋油气工程"),
            CourseOffering("oil", courseCode = "SPE140211035", required = false, stage = "B", note = "BY · 方向：石油工程"),
            CourseOffering("unknown", courseCode = "UNKNOWN", required = false, note = "方向：未知方向"),
            CourseOffering("conflict", courseCode = "CONFLICT", required = false, directionCodes = listOf("石油工程"), note = "方向：海洋油气工程"),
        )).copy(directions = listOf(CurriculumDirection("海洋油气工程", "海洋油气工程"), CurriculumDirection("石油工程", "石油工程")))
        val grades = listOf(grade("SPE422211040", "海洋", "4"), grade("SPE140211035", "石油", "3.5"),
            grade("UNKNOWN", "未知"), grade("CONFLICT", "冲突"))
        val ocean = calculateCurriculumProgress(m, d, null, null, "海洋油气工程", grades)
        assertEquals(BigDecimal("4"), ocean.categories.single().earned)
        assertEquals(grades.drop(1), ocean.review)
        val noDirection = calculateCurriculumProgress(m, d, null, null, null, grades)
        assertEquals(BigDecimal.ZERO, noDirection.categories.single().earned)
        assertEquals(grades, noDirection.review)
        val conflictingColumn = d.copy(courseGroups = d.courseGroups.map { it.copy(title = "专业必修课程") })
        val unresolved = calculateCurriculumProgress(m, conflictingColumn, null, null, "海洋油气工程", listOf(grades.first()))
        assertEquals(BigDecimal.ZERO, unresolved.categories.single().earned)
        assertEquals(listOf(grades.first()), unresolved.review)
    }

    @Test fun fullModuleThresholdConflictDoesNotUseSubgroupThresholds() {
        val m = major(AdditiveCreditModule("通识选修课程", "0"), AdditiveCreditModule("通识必修课程", "45"))
        val d = detail(
            group("general_elective", title = "通识选修课程").copy(minCredits = "10", selectionRule = "至少修读10学分"),
            group("general_required", title = "思政类课程").copy(minCredits = "16"),
        )
        val result = calculateCurriculumProgress(m, d, null, null, null, emptyList())
        assertNull(result.categories[0].required)
        assertNull(result.categories[0].remaining)
        assertEquals(BigDecimal("45"), result.categories[1].required)
    }

    @Test fun nameOnlyMatchingChecksDifferentIdentitiesAcrossScopes() {
        val m = major(AdditiveCreditModule("专业选修课程", "8"))
        val d = detail(
            group("major_elective", course("CST310721021", "计算机视觉", false)),
            group("major_elective", course("CST310721020", "计算机视觉", false), scope = "minor"),
        )
        val noCode = grade(null, "计算机视觉", "2")
        val coded = grade("CST310721021", "计算机视觉", "2")
        val result = calculateCurriculumProgress(m, d, null, null, null, listOf(noCode, coded))
        assertEquals(listOf(noCode), result.review)
        assertEquals(BigDecimal("2"), result.categories.single().earned)
        val sameCode = d.copy(courseGroups = listOf(d.courseGroups.first(), d.courseGroups[1].copy(
            courses = listOf(course("CST310721021", "计算机视觉", false)),
        )))
        assertEquals(BigDecimal("2"), calculateCurriculumProgress(m, sameCode, null, null, null, listOf(noCode)).categories.single().earned)
    }

    @Test fun legacyPlanTotalConflictWithholdsThresholdsAndKeepsEarnedCredits() {
        val m = major(AdditiveCreditModule("必修课程", "127.5"), AdditiveCreditModule("选修课程", "0"))
            .copy(graduationMinCredits = "160", verificationStatus = "needs_review")
        val d = detail(group("major_elective", course("A", "选修示例", required = false)))
        val grades = listOf(grade("A", "选修示例", "2"))
        val conflict = calculateCurriculumProgress(m, d, null, null, null, grades)
        assertEquals(listOf(null, null), conflict.categories.map { it.required })
        assertEquals(listOf(null, null), conflict.categories.map { it.remaining })
        assertEquals(BigDecimal("2"), conflict.categories[1].earned)

        val conserved = calculateCurriculumProgress(m.copy(graduationMinCredits = "127.50"), d, null, null, null, emptyList())
        assertEquals(BigDecimal.ZERO, conserved.categories[1].required)
        assertEquals(BigDecimal.ZERO, conserved.categories[1].remaining)
    }

    @Test fun publicCatalogAlsoParticipatesInNameAmbiguity() {
        val m = major(AdditiveCreditModule("专业选修课程", "8"), AdditiveCreditModule("通识选修课程", "10"))
        val d = detail(group("major_elective", course("CHM111721020", "石油加工概论", false)))
        val electives = GeneralElectiveCatalog(cohort = "2026", sourceId = "s", sourceTitle = "通识", officialUrl = "", checkedOn = "", snapshotNotice = "",
            modules = listOf(GeneralElectiveModule("g", "通识", listOf(GeneralElectiveCourse("CHM125531020", "石油加工概论")))))
        val missingCode = grade(null, "石油加工概论", "2")
        val result = calculateCurriculumProgress(m, d, null, electives, null, listOf(missingCode, grade("CHM111721020", "石油加工概论", "2")))
        assertEquals(listOf(missingCode), result.review)
        assertEquals(BigDecimal("2"), result.categories[0].earned)
    }

    @Test fun completeModuleTotalRuleConflictIsNotAChildRequirement() {
        val m = major(AdditiveCreditModule("专业选修课程", "29.5"), AdditiveCreditModule("通识选修课程", "10"))
        val d = detail(
            group("major_elective", title = "专业选修课程").copy(minCredits = "29.5", selectionRule = "要求从本专业选修课程中至少取得19 学分"),
            group("general_elective", title = "通识选修课程").copy(minCredits = "10", selectionRule = "至少修读 10 学分通识教育选修课程，其中核心课程不少于4学分"),
        )
        val result = calculateCurriculumProgress(m, d, null, null, null, emptyList())
        assertNull(result.categories[0].required)
        assertNull(result.categories[0].remaining)
        assertEquals(BigDecimal("10"), result.categories[1].required)
    }

    @Test fun legacy2021To2023RequiredAndElectiveModulesCalculateProgress() {
        val m = major(AdditiveCreditModule("必修课程", "139"), AdditiveCreditModule("选修课程", "34"))
        val d = detail(
            group("general_required", course("MRX324811031", "思想道德与法治", required = true)),
            group("major_elective", course("GEO120121020", "专业选修", required = false)),
        )
        val result = calculateCurriculumProgress(
            m, d, null, null, null,
            listOf(grade("MRX324811031", "思想道德与法治", "2.5"), grade("GEO120121020", "专业选修", "2")),
        )
        assertEquals(BigDecimal("2.5"), result.categories[0].earned)
        assertEquals(BigDecimal("136.5"), result.categories[0].remaining)
        assertEquals(BigDecimal("2"), result.categories[1].earned)
        assertEquals(BigDecimal("32"), result.categories[1].remaining)
    }

    @Test fun manualAssignmentMovesReviewCourseIntoModuleAndRestoresAutomaticallyWhenRemoved() {
        val m = major(AdditiveCreditModule("本科阶段必修课程", "137.5"), AdditiveCreditModule("本科阶段选修课程", "23"))
        val d = detail(group("under_required", courses = arrayOf(course("MRX1", "必修课")), title = "本科阶段必修课程"))
        val unknown = grade("MGMT1", "管理学基础", "2")
        val initial = calculateCurriculumProgress(m, d, null, null, null, listOf(unknown))
        assertEquals(listOf(unknown), initial.review)

        val key = curriculumProgressCourseKey(unknown)!!
        val manual = calculateCurriculumProgress(m, d, null, null, null, listOf(unknown), mapOf(key to "under_required"))
        assertEquals(emptyList<CurriculumGrade>(), manual.review)
        assertEquals(setOf(key), manual.manualReview)
        assertEquals(manual.manualReviewCourses(listOf(unknown)), listOf(unknown))
        assertEquals(BigDecimal("2"), manual.categories.first { it.name == "本科阶段必修课程" }.earned)

        val invalidModule = calculateCurriculumProgress(m, d, null, null, null, listOf(unknown), mapOf(key to "not_a_module"))
        assertEquals(listOf(unknown), invalidModule.review)
        val restored = calculateCurriculumProgress(m, d, null, null, null, listOf(unknown), emptyMap())
        assertEquals(listOf(unknown), restored.review)
    }
}
