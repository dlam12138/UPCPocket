package com.upcpocket.app.curriculum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class CurriculumWorkloadTest {
    @Test fun closedComponentsProduceReferenceCredits() {
        val result = curriculumWorkload(CourseOffering(offeringId = "a", credits = "2", totalHours = "40", lectureHours = "16", labHours = "12", computerHours = "12", extraHours = "16"))
        assertEquals(0, result.practice!!.compareTo(BigDecimal("24")))
        assertEquals(0, result.componentCredits!!["讲授"]!!.compareTo(BigDecimal.ONE))
        assertEquals(0, result.componentCredits!!["实验"]!!.add(result.componentCredits!!["上机"]!!).compareTo(BigDecimal.ONE))
        assertEquals("16", result.extra)
    }

    @Test fun mismatchedOrWeekBasedHoursDoNotProduceReferenceCredits() {
        val mismatch = curriculumWorkload(CourseOffering(offeringId = "b", credits = "2", totalHours = "41", lectureHours = "16", practiceHours = "24"))
        assertNull(mismatch.componentCredits)
        val military = curriculumWorkload(CourseOffering(offeringId = "c", courseCode = "ARM010111021", credits = "2", totalHours = "3", practiceHours = "3"))
        assertEquals("3周", military.weeks)
        assertNull(military.componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "d", credits = "2", totalHours = "3", practiceHours = "3")).weeks)
    }
    @Test fun singleLectureAndInvalidComponents() {
        val lecture = curriculumWorkload(CourseOffering(offeringId = "e", credits = "2", totalHours = "32", lectureHours = "32"))
        assertEquals(0, lecture.componentCredits!!["讲授"]!!.compareTo(BigDecimal("2")))
        assertNull(curriculumWorkload(CourseOffering(offeringId = "f", credits = "2", totalHours = "40", lectureHours = "16", labHours = "12", computerHours = "12周")).componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "g", credits = "2", totalHours = "32", lectureHours = "32", courseCode = "UPE110114101")).componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "h", credits = "1", totalHours = "8", practiceHours = "8")).componentCredits)
    }
    @Test fun incompleteOrUnsafeComponentsNeverGetCredits() {
        assertNull(curriculumWorkload(CourseOffering(offeringId = "i", credits = "2", lectureHours = "32")).componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "j", credits = "2", totalHours = "32", lectureHours = "32", needsReview = true)).componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "k", credits = "2", totalHours = "32", lectureHours = "33", labHours = "-1")).componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "l", credits = "2", totalHours = "32", lectureHours = "32", weeksText = "2周")).componentCredits)
        assertNull(curriculumWorkload(CourseOffering(offeringId = "m", credits = "3", totalHours = "40", lectureHours = "16", practiceHours = "24")).componentCredits)
    }
    @Test fun weeksRetainOtherHourComponentsAndRawValues() {
        val workload = curriculumWorkload(CourseOffering(offeringId = "n", credits = "2", weeksText = "3周", labHours = "12", computerHours = "12", practiceHours = "4"))
        assertEquals(0, workload.practice!!.compareTo(BigDecimal("24")))
        assertEquals(PracticeUnit.UNKNOWN, workload.practiceUnit)
        assertNull(workload.componentCredits)
        assertEquals("原表：12周", curriculumHoursLabel("12周"))
        assertEquals("原表：-1", curriculumHoursLabel("-1"))
        assertEquals("原表未标注", curriculumHoursLabel(null))
        assertEquals("12 学时", curriculumHoursLabel("12"))
    }
    @Test fun militaryWeekRecognitionUsesExactScopeAndNumericValues() {
        val base = CourseOffering(offeringId = "military", courseCode = "ARM010111021", credits = "2.0", totalHours = "3.0", practiceHours = "3.0", lectureHours = "0.0")
        val bare = curriculumWorkload(base)
        assertEquals("3周", bare.weeks)
        assertEquals(true, bare.militaryWeeks)
        assertNull(bare.practice)
        val mixed = curriculumWorkload(base.copy(totalHours = null, weeksText = "3周"))
        assertEquals(true, mixed.militaryWeeks)
        assertNull(mixed.practice)
        assertEquals(true, curriculumWorkload(base.copy(totalHours = "3周")).militaryWeeks)
        assertEquals(false, curriculumWorkload(base.copy(labHours = "1")).militaryWeeks)
        assertEquals(false, curriculumWorkload(base.copy(weeksText = "4周")).militaryWeeks)
        assertEquals(false, curriculumWorkload(base.copy(courseCode = "other")).militaryWeeks)
        assertEquals("0 学时", curriculumHoursLabel("0"))
        assertEquals("32 学时", curriculumHoursLabel("32"))
    }
    @Test fun practiceMatchingWeeksIsNotCountedAsHours() {
        val course = CourseOffering(offeringId = "research", weeksText = "8周", practiceHours = "8")
        val result = curriculumWorkload(course)
        assertEquals(PracticeUnit.WEEKS, result.practiceUnit)
        assertNull(result.practice)
        assertNull(result.componentCredits)
        val withLab = curriculumWorkload(course.copy(labHours = "12", computerHours = "12"))
        assertEquals(0, withLab.practice!!.compareTo(BigDecimal("24")))
        val independent = curriculumWorkload(course.copy(totalHours = "32", lectureHours = "24"))
        assertEquals(PracticeUnit.HOURS, independent.practiceUnit)
        assertEquals(0, independent.practice!!.compareTo(BigDecimal("8")))
        assertNull(independent.componentCredits)
    }
}
