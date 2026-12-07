package com.upcpocket.app.weizhen

import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class WeizhenTodoRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun manualTodoPersistsAndStaysWithItsOwnerAfterAccountCleanup() = runBlocking {
        val account = TestAccount(OWNER)
        val first = WeizhenTodoRepository(account, folder.root)
        assertTrue(first.add(OWNER, "检查课程资料", DUE))
        assertTrue(first.saveObservations(OWNER, listOf(AI)))

        account.setOwner(OTHER)
        assertTrue(first.clearProgress())
        assertFalse(first.saveObservations(OWNER, listOf(AI)))
        assertNull(first.load(OWNER))

        val reopened = WeizhenTodoRepository(account, folder.root)
        assertTrue(reopened.load(OTHER)!!.manual!!.isEmpty())
        assertTrue(reopened.load(OTHER)!!.progress!!.courses.isEmpty())

        account.setOwner(OWNER.copy(credentialGeneration = AccountGeneration(3)))
        val restored = reopened.load(account.accountReference.value!!)!!
        assertEquals("检查课程资料", restored.manual!!.single().title)
        assertEquals(DUE, restored.manual.single().dueAt)
        assertTrue(restored.progress!!.courses.isEmpty())
    }

    @Test
    fun partialCourseRefreshRetainsUnreadProgressAndHiddenChoices() = runBlocking {
        val account = TestAccount(OWNER)
        val repository = WeizhenTodoRepository(account, folder.root)
        assertTrue(repository.saveObservations(OWNER, listOf(AI, GRAPH)))
        assertTrue(repository.hide(OWNER, GRAPH.courseId))
        val previousGraph = repository.load(OWNER)!!.progress!!.courses.last()

        assertTrue(repository.saveObservations(OWNER, listOf(AI.copy(unfinished = 0))))
        assertFalse(repository.saveObservations(OWNER, emptyList()))
        val result = repository.load(OWNER)!!.progress!!
        assertEquals(0, result.visible.single().summary.unfinished)
        assertEquals(previousGraph, result.courses.last())

        assertTrue(repository.restoreHidden(OWNER))
        assertEquals(2, repository.load(OWNER)!!.progress!!.visible.size)
    }

    private class TestAccount(owner: SchoolAccountReference) : SchoolAccountReferenceReader {
        override val state = MutableStateFlow(SchoolAccountState())
        override val accountReference = MutableStateFlow<SchoolAccountReference?>(null)

        init {
            setOwner(owner)
        }

        fun setOwner(owner: SchoolAccountReference) {
            state.value = SchoolAccountState(
                status = SchoolAccountStatus.SAVED_UNVERIFIED,
                generation = owner.credentialGeneration,
            )
            accountReference.value = owner
        }
    }

    private companion object {
        val OWNER = SchoolAccountReference(SchoolAccountId("test-owner-a"), AccountGeneration(1))
        val OTHER = SchoolAccountReference(SchoolAccountId("test-owner-b"), AccountGeneration(2))
        val AI = ObservedCourseSummary("ai:course-a", "模拟 AI 智课", 1, 3)
        val GRAPH = ObservedCourseSummary("graph:10", "模拟图谱课", 2, null)
        const val DUE = 1_800_000_000_000L
    }
}
