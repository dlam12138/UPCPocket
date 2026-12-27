package com.upcpocket.app.learning

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LearningAssignmentStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun `manual assignments retain identity and details on reopening after editing`() = runTest {
        val file = File(directory.root, "assignments.json")
        val store = LearningAssignmentStore(file)
        store.reload()
        assertEquals(emptyList<LearningAssignment>(), store.assignments())

        val details = LearningAssignmentDetails(
            platform = LearningAssignmentPlatform.KETANGPAI,
            title = "示例练习",
            course = "样例课程",
            dueAt = 1_800_000_000_000,
            sourceUrl = "https://www.ketangpai.com/#/homework?courseid=sample_course&homeworkId=sample_homework",
        )
        assertTrue(store.save(null, details))
        val saved = store.assignments().single()
        assertTrue(store.save(null, details.copy(platform = LearningAssignmentPlatform.XUEXITONG, sourceUrl = null)))
        val other = store.assignments().last()
        assertNotEquals(saved.id, other.id)

        assertTrue(store.save(saved.id, details.copy(completed = true)))
        val reopened = LearningAssignmentStore(file)
        reopened.reload()
        assertEquals(listOf(saved.copy(details = details.copy(completed = true)), other), reopened.assignments())
        assertTrue(reopened.remove(saved.id))

        val afterDeletion = LearningAssignmentStore(file)
        afterDeletion.reload()
        assertEquals(listOf(other), afterDeletion.assignments())
    }

    @Test
    fun `a malformed read stays visible as an error and cannot be overwritten by an add`() = runTest {
        val file = directory.newFile("unreadable.json")
        file.writeText("{")
        val store = LearningAssignmentStore(file)
        store.reload()

        assertEquals(LearningAssignmentRead.Failed, store.records.value)
        assertFalse(store.save(null, LearningAssignmentDetails(LearningAssignmentPlatform.YUKETANG, "练习", "样例课")))
        assertEquals("{", file.readText())
    }

    @Test
    fun `only scoped platform links without authentication or redirect parameters are accepted`() {
        val classroomLink = "https://www.ketangpai.com/#/homework?courseid=course_1&homeworkId=homework_2"
        val xuexitongLink = "https://mooc1.chaoxing.com/mooc-ans/mooc2/work/task?courseId=1&classId=2&workId=3"
        val rainLink = "https://www.yuketang.cn/v2/web/studentQuiz_web/1/2"
        assertEquals(classroomLink, validatedAssignmentUrl(LearningAssignmentPlatform.KETANGPAI, classroomLink))
        assertEquals(xuexitongLink, validatedAssignmentUrl(LearningAssignmentPlatform.XUEXITONG, xuexitongLink))
        assertEquals(rainLink, validatedAssignmentUrl(LearningAssignmentPlatform.YUKETANG, rainLink))

        assertNull(validatedAssignmentUrl(LearningAssignmentPlatform.YUKETANG, xuexitongLink))
        assertNull(validatedAssignmentUrl(LearningAssignmentPlatform.YUKETANG, "https://www.yuketang.cn/web"))
        assertNull(validatedAssignmentUrl(LearningAssignmentPlatform.YUKETANG, rainLink.replace("https://", "http://")))
        assertNull(validatedAssignmentUrl(LearningAssignmentPlatform.XUEXITONG, "$xuexitongLink&enc=dummy"))
        assertNull(validatedAssignmentUrl(LearningAssignmentPlatform.KETANGPAI, "$classroomLink&redirect=invalid"))
        assertNull(validatedAssignmentUrl(LearningAssignmentPlatform.KETANGPAI, classroomLink.replace("com/", "com.invalid/")))
    }

    @Test
    fun `ensureLoaded reads once and preserves failed state until explicit reload`() = runTest {
        val file = directory.newFile("assignments-ensure.json")
        file.writeText("{")
        val store = LearningAssignmentStore(file)

        store.ensureLoaded()
        assertEquals(LearningAssignmentRead.Failed, store.records.value)

        file.writeText("[]")
        store.ensureLoaded()
        assertEquals(LearningAssignmentRead.Failed, store.records.value)

        store.reload()
        assertEquals(emptyList<LearningAssignment>(), store.assignments())

        file.writeText("{")
        store.ensureLoaded()
        assertEquals(emptyList<LearningAssignment>(), store.assignments())
    }

    @Test
    fun `setCompleted toggles existing assignment persists and refuses malformed file`() = runTest {
        val file = File(directory.root, "assignments-complete.json")
        val store = LearningAssignmentStore(file)
        store.ensureLoaded()

        val details = LearningAssignmentDetails(LearningAssignmentPlatform.KETANGPAI, "实验报告", "大学物理")
        assertTrue(store.save(null, details))
        val id = store.assignments().single().id

        assertFalse(store.setCompleted("missing", true))
        assertTrue(store.setCompleted(id, true))
        val reopened = LearningAssignmentStore(file)
        reopened.ensureLoaded()
        assertTrue(reopened.assignments().single().details.completed)

        assertTrue(reopened.setCompleted(id, false))
        assertFalse(reopened.assignments().single().details.completed)

        file.writeText("{")
        assertFalse(reopened.setCompleted(id, true))
        assertEquals("{", file.readText())
    }

    private fun LearningAssignmentStore.assignments(): List<LearningAssignment> =
        (records.value as LearningAssignmentRead.Ready).assignments
}
