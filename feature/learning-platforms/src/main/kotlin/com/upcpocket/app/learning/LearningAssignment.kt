package com.upcpocket.app.learning

import com.upcpocket.core.campus.CampusPublicLinks
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

@Serializable
internal enum class LearningAssignmentPlatform(val label: String, val homeUrl: String) {
    KETANGPAI("课堂派", CampusPublicLinks.ketangpai),
    XUEXITONG("学习通", "https://i.chaoxing.com/base"),
    YUKETANG("标准雨课堂", CampusPublicLinks.yuketang),
}

@Serializable
internal data class LearningAssignmentDetails(
    val platform: LearningAssignmentPlatform,
    val title: String,
    val course: String,
    val dueAt: Long? = null,
    val completed: Boolean = false,
    val sourceUrl: String? = null,
) {
    fun isValid(): Boolean =
        title.isNotBlank() && course.isNotBlank() &&
            (sourceUrl == null || validatedAssignmentUrl(platform, sourceUrl) == sourceUrl)
}

@Serializable
internal data class LearningAssignment(
    val id: String,
    val details: LearningAssignmentDetails,
)

internal fun assignmentDeadlineLabel(dueAt: Long): String =
    ASSIGNMENT_DATE_TIME_FORMAT.format(Instant.ofEpochMilli(dueAt).atZone(ZoneId.systemDefault()))

private val ASSIGNMENT_DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
