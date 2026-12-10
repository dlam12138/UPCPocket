package com.upcpocket.app.grades

import com.upcpocket.app.grades.ui.GradesScore
import com.upcpocket.app.grades.ui.computeGradesStatistics
import com.upcpocket.app.grades.ui.isPassing
import com.upcpocket.app.grades.ui.GradesCourse as DisplayCourse

data class GradesCacheOverview(
    val totalGpa: Double?,
    val requiredGpa: Double?,
    val weightedAverage: Double?,
    val earnedCredits: Double,
    val attemptedCredits: Double,
    val passRate: Double?,
    val courses: List<GradesCacheCourse>,
)

data class GradesCacheCourse(
    val term: String,
    val name: String,
    val credits: Double?,
    val courseType: String?,
    val examType: String?,
    val score: String?,
    val passed: Boolean?,
)

/** Projects cached results using the same grade interpretation and statistics as the grades page. */
fun GradesUiState.cacheOverview(): GradesCacheOverview {
    val titleCounts = countNormalizedCourseNames(termResults)
    val displayCourses = mutableListOf<DisplayCourse>()
    val courses = termResults.flatMap { result ->
        val term = result.term.displayLabel()
        result.courses.mapIndexed { index, course ->
            val display = course.toDisplayCourse(result.term.key, index, titleCounts)
            displayCourses.add(display)
            GradesCacheCourse(
                term = term,
                name = course.courseName,
                credits = course.credits?.takeIf { it.isFinite() && it >= 0 },
                courseType = course.courseType,
                examType = course.examType,
                score = when (val score = display.score) {
                    is GradesScore.Percent -> score.score.toString().removeSuffix(".0")
                    is GradesScore.Level -> score.level.label
                    is GradesScore.PassFail -> if (score.passed) "通过" else "不通过"
                    GradesScore.Missing, GradesScore.Unrecognized -> null
                },
                passed = if (display.retakeAmbiguous) null else display.score.isPassing(),
            )
        }
    }
    val statistics = computeGradesStatistics(displayCourses)
    return GradesCacheOverview(
        totalGpa = statistics.totalGpa,
        requiredGpa = statistics.requiredGpa.takeUnless { statistics.requiredPending },
        weightedAverage = statistics.weightedAverage,
        earnedCredits = statistics.earnedCredits,
        attemptedCredits = statistics.attemptedCredits,
        passRate = statistics.passRate,
        courses = courses,
    )
}
