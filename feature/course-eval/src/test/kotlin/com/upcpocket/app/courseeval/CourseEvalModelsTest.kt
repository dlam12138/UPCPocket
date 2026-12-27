package com.upcpocket.app.courseeval

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseEvalModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun ticksConvertToExactOneDecimalScores() {
        val ticks = SixDimensionsTicks(
            attendance = 40,
            grading = 41,
            effort = 43,
            workload = 47,
            approachability = 49,
            teaching = 50,
        )
        assertTrue(ticks.isValid())
        val dims = ticks.toSixDimensions()
        assertEquals(4.0, dims.attendanceStrictness!!, 0.0)
        assertEquals(4.1, dims.gradingLeniency!!, 0.0)
        assertEquals(4.3, dims.effortMatters!!, 0.0)
        assertEquals(4.7, dims.workloadDifficulty!!, 0.0)
        assertEquals(4.9, dims.approachability!!, 0.0)
        assertEquals(5.0, dims.teachingQuality!!, 0.0)
        // IEEE-754 round-trip check: 4.1 must not truncate to 40
        val roundTrip = SixDimensions(
            attendanceStrictness = 4.1,
            gradingLeniency = 4.3,
            effortMatters = 4.7,
            workloadDifficulty = 4.8,
            approachability = 4.9,
            teachingQuality = 5.0,
        ).toTicks()
        assertEquals(41, roundTrip.attendance)
        assertEquals(43, roundTrip.grading)
        assertEquals(47, roundTrip.effort)
        assertEquals(48, roundTrip.workload)
        assertEquals(49, roundTrip.approachability)
        assertEquals(50, roundTrip.teaching)
        assertFalse(SixDimensionsTicks(attendance = 39).isValid())
        assertFalse(SixDimensionsTicks(teaching = 51).isValid())
    }

    @Test
    fun deserializesBackendMetaTeacherAndGovernancePayloads() {
        val meta = json.decodeFromString(
            CourseEvalMeta.serializer(),
            """{"serviceMode":"NORMAL","ratingVersion":2,"minIndependentReviews":5,"commentsEnabled":false,"publicCommentsVisible":false,"commentMaxLength":300,"colleges":[{"id":"c1","code":"01","name":"计算机科学与技术学院","aliases":["计科"]}],"terms":[{"id":"t1","code":"2026-2027-1","yearTerm":"2026-2027-1","isCurrent":true}],"catalogVersion":3}""",
        )
        assertFalse(meta.commentsEnabled)
        assertEquals(5, meta.minIndependentReviews)
        assertEquals(1, meta.colleges.size)

        val teacher = json.decodeFromString(
            EvalTeacher.serializer(),
            """{"id":"tch-1","name":"张三","collegeId":"c1","collegeName":"计科","identityKind":"timetable_unit_name","reviewCount":2,"independentReviewerCount":2,"ratingPublic":false,"overallScore":null,"dimensions":{},"offerings":[{"id":"off-1","teacherId":"tch-1","courseId":"crs-1","courseName":"编译原理","termId":"t1","yearTerm":"2026-2027-1","isCurrentTerm":true,"reviewCount":2,"independentReviewerCount":2,"ratingPublic":false}],"hasCurrentTerm":true}""",
        )
        assertFalse(teacher.ratingPublic)
        assertEquals("课表归档", identityKindLabel(teacher.identityKind))

        val gov = json.decodeFromString(
            GovernanceRequestRecord.serializer(),
            """{"id":"g1","requestType":"teacher_profile_correction","requesterKind":"STUDENT","statement":"学院信息有误","status":"submitted","createdAt":10,"updatedAt":10}""",
        )
        assertEquals(GovernanceRequestType.TEACHER_PROFILE_CORRECTION, gov.requestType)
        assertEquals("已提交", governanceStatusLabel(gov.status))
    }

    @Test
    fun mapsCourseEvalErrorCodesToChineseMessages() {
        assertTrue(courseEvalErrorMessage("STUDENT_ACCOUNT_REQUIRED").contains("学生邮箱"))
        assertTrue(courseEvalErrorMessage("ACCOUNT_KIND_REVERIFY_REQUIRED").contains("重新登录"))
        assertTrue(courseEvalErrorMessage("COMMENTS_DISABLED").contains("文字评论"))
        assertTrue(courseEvalErrorMessage("RATING_VERSION_MISMATCH").contains("评分规则"))
    }

    @Test
    fun groupsSameNormalizedCourseNameAcrossSemestersAndCodesAndAggregatesAssessments() {
        val offerings = listOf(
            EvalOffering(
                id = "o1", teacherId = "t1", courseId = "c1", courseCode = "CHM101",
                courseName = "化学反应工程（双语）", termId = "tm1", yearTerm = "2026-2027-1",
                isCurrentTerm = false, reviewCount = 2, independentReviewerCount = 2,
                assessmentCounts = mapOf("FINAL_CLOSED" to 1, "PROCESS_ONLY" to 1),
            ),
            EvalOffering(
                id = "o2", teacherId = "t1", courseId = "c2", courseCode = "CHM202",
                courseName = "化学反应工程(双语)", termId = "tm2", yearTerm = "2026-2027-2",
                isCurrentTerm = true, reviewCount = 3, independentReviewerCount = 3,
                assessmentCounts = mapOf("FINAL_CLOSED" to 3),
            ),
        )
        val groups = groupOfferingsByCourse(offerings)
        assertEquals(1, groups.size)
        val g = groups.single()
        assertEquals("o2", g.latestOffering.id)
        assertEquals(listOf("CHM202", "CHM101"), g.distinctCodes)
        assertEquals(5, g.totalReviews)
        assertEquals(4, g.aggregatedAssessmentCounts[EvalAssessmentMode.FINAL_CLOSED])
        assertEquals(1, g.aggregatedAssessmentCounts[EvalAssessmentMode.PROCESS_ONLY])
        assertEquals("期末闭卷 4 · 过程化考核 1", formatAssessmentSummary(g.aggregatedAssessmentCounts))
    }
}
