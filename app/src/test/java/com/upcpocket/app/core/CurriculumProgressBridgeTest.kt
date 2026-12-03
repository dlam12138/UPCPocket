package com.upcpocket.app.core

import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.curriculum.CurriculumGradeCache
import com.upcpocket.app.grades.GradesCachedCreditSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurriculumProgressBridgeTest {
    private val owner = SchoolAccountReference(SchoolAccountId("account_a"), AccountGeneration(1))
    private val state = SchoolAccountState(status = SchoolAccountStatus.SAVED_UNVERIFIED, generation = owner.credentialGeneration)
    private val snapshot = GradesCachedCreditSnapshot(owner, emptyList(), false)

    @Test fun `restore and identity barriers prevent stale projection`() {
        assertEquals(CurriculumGradeCache.Loading, projectCreditCache(state, owner, snapshot, false, null))
        assertTrue(projectCreditCache(state, owner, snapshot, true, null) is CurriculumGradeCache.Ready)
        assertEquals(CurriculumGradeCache.Unavailable, projectCreditCache(state.copy(cleanupRequired = true), owner, snapshot, true, null))
        val changed = owner.copy(credentialGeneration = AccountGeneration(2))
        assertEquals(CurriculumGradeCache.Unavailable, projectCreditCache(state, changed, snapshot, true, null))
        assertEquals(CurriculumGradeCache.Missing, projectCreditCache(state.copy(generation = changed.credentialGeneration), changed, snapshot, true, null))
        assertEquals(CurriculumGradeCache.ReadFailed, projectCreditCache(state, owner, null, true, owner))
        assertEquals(CurriculumGradeCache.Ready(emptyList(), false, true),
            projectCreditCache(state, owner, snapshot, true, owner))
        assertEquals(CurriculumGradeCache.Ready(emptyList(), false, false),
            projectCreditCache(state, owner, snapshot, true, changed))
        assertEquals(CurriculumGradeCache.Loading, projectCreditCache(SchoolAccountState(), null, snapshot, false, null))
        assertEquals(CurriculumGradeCache.Missing, projectCreditCache(state, owner, null, true, null))
        assertEquals(CurriculumGradeCache.Missing, projectCreditCache(state, owner, null, true, changed))
        assertEquals(CurriculumGradeCache.ReadFailed, projectCreditCache(state, owner, null, true, null, restoreFailed = true))
        assertEquals(CurriculumGradeCache.Unavailable, projectCreditCache(state.copy(cleanupRequired = true), owner, snapshot, true, owner))
    }
}
