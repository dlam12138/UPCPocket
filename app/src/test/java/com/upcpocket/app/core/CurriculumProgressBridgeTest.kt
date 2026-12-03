package com.upcpocket.app.core

import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.curriculum.CurriculumGradeCache
import com.upcpocket.app.grades.GradesCachedCreditSnapshot
import com.upcpocket.app.grades.GradesCreditCacheState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurriculumProgressBridgeTest {
    private val owner = SchoolAccountReference(SchoolAccountId("account_a"), AccountGeneration(1))
    private val state = SchoolAccountState(status = SchoolAccountStatus.SAVED_UNVERIFIED, generation = owner.credentialGeneration)
    private val snapshot = GradesCachedCreditSnapshot(owner, emptyList(), false)

    @Test fun `restore and identity barriers prevent stale projection`() {
        assertEquals(CurriculumGradeCache.Loading, projectCreditCache(state, owner, GradesCreditCacheState.Loading))
        assertTrue(projectCreditCache(state, owner, GradesCreditCacheState.Ready(snapshot)) is CurriculumGradeCache.Ready)
        assertEquals(CurriculumGradeCache.Unavailable, projectCreditCache(state.copy(cleanupRequired = true), owner, GradesCreditCacheState.Ready(snapshot)))
        val changed = owner.copy(credentialGeneration = AccountGeneration(2))
        assertEquals(CurriculumGradeCache.Unavailable, projectCreditCache(state, changed, GradesCreditCacheState.Ready(snapshot)))
        assertEquals(
            CurriculumGradeCache.Missing,
            projectCreditCache(state.copy(generation = changed.credentialGeneration), changed, GradesCreditCacheState.Missing(changed)),
        )
        assertEquals(
            CurriculumGradeCache.Loading,
            projectCreditCache(state.copy(generation = changed.credentialGeneration), changed, GradesCreditCacheState.Missing(owner)),
        )
        assertEquals(
            CurriculumGradeCache.Loading,
            projectCreditCache(state, owner, GradesCreditCacheState.Missing(owner), syncingForOwner = true),
        )
        assertEquals(CurriculumGradeCache.ReadFailed, projectCreditCache(state, owner, GradesCreditCacheState.ReadFailed(owner)))
        assertEquals(
            CurriculumGradeCache.Ready(emptyList(), false, true),
            projectCreditCache(state, owner, GradesCreditCacheState.Ready(snapshot, readFailureOwner = owner)),
        )
        assertEquals(
            CurriculumGradeCache.Ready(emptyList(), false, false),
            projectCreditCache(state, owner, GradesCreditCacheState.Ready(snapshot, readFailureOwner = changed)),
        )
        assertEquals(CurriculumGradeCache.Loading, projectCreditCache(SchoolAccountState(), null, GradesCreditCacheState.Loading))
        assertEquals(CurriculumGradeCache.Missing, projectCreditCache(state, owner, GradesCreditCacheState.Missing(owner)))
        assertEquals(CurriculumGradeCache.ReadFailed, projectCreditCache(state, owner, GradesCreditCacheState.Loading, restoreFailed = true))
        assertEquals(CurriculumGradeCache.ReadFailed, projectCreditCache(state, owner, GradesCreditCacheState.Missing(owner), restoreFailed = true))
        assertEquals(
            CurriculumGradeCache.Unavailable,
            projectCreditCache(state.copy(cleanupRequired = true), owner, GradesCreditCacheState.Ready(snapshot, owner)),
        )
    }
}
