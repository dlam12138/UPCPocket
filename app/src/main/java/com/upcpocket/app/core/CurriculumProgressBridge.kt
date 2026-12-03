package com.upcpocket.app.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.curriculum.CurriculumGrade
import com.upcpocket.app.curriculum.CurriculumGradeCache
import com.upcpocket.app.curriculum.CurriculumGradeOutcome
import com.upcpocket.app.grades.GradesCachedCreditSnapshot
import com.upcpocket.app.grades.GradesConnection
import com.upcpocket.app.grades.GradesService
import kotlinx.coroutines.CancellationException

internal fun currentCreditOwner(state: SchoolAccountState, reference: SchoolAccountReference?): SchoolAccountReference? =
    reference?.takeIf {
        state.isCredentialSaved && !state.blocksPersonalSessions && state.generation == it.credentialGeneration
    }

internal fun projectCreditCache(
    state: SchoolAccountState,
    reference: SchoolAccountReference?,
    snapshot: GradesCachedCreditSnapshot?,
    restored: Boolean,
    readFailureOwner: SchoolAccountReference?,
    restoreFailed: Boolean = false,
): CurriculumGradeCache {
    if (state.status == SchoolAccountStatus.LOADING && !state.cleanupRequired) return CurriculumGradeCache.Loading
    val owner = currentCreditOwner(state, reference) ?: return CurriculumGradeCache.Unavailable
    if (!restored) return CurriculumGradeCache.Loading
    if (snapshot?.owner == owner) return CurriculumGradeCache.Ready(snapshot.courses.map {
        CurriculumGrade(it.code, it.name, it.credits, it.nature, CurriculumGradeOutcome.valueOf(it.outcome.name))
    }, snapshot.incomplete, restoreFailed || readFailureOwner == owner)
    return if (restoreFailed || readFailureOwner == owner) CurriculumGradeCache.ReadFailed else CurriculumGradeCache.Missing
}

@Composable
internal fun curriculumGradeCache(account: SchoolAccountReferenceReader, service: GradesService?): CurriculumGradeCache {
    if (service == null) return CurriculumGradeCache.Unavailable
    val state by account.state.collectAsStateWithLifecycle()
    val reference by account.accountReference.collectAsStateWithLifecycle()
    val snapshot by service.cachedCreditSnapshot.collectAsStateWithLifecycle()
    val gradeState by service.state.collectAsStateWithLifecycle()
    val readFailureOwner by service.creditCacheReadFailure.collectAsStateWithLifecycle()
    val owner = currentCreditOwner(state, reference)
    var restored by remember(service, owner) { mutableStateOf(false) }
    var restoreFailed by remember(service, owner) { mutableStateOf(false) }
    LaunchedEffect(service, owner) {
        if (owner != null) {
            try {
                service.restore()
                restored = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                restoreFailed = true
                restored = true
            }
        }
    }
    // Lifecycle collection can lag an account transition or a cache clear.
    val liveState = account.state.value
    val liveReference = account.accountReference.value
    if (liveState.status == SchoolAccountStatus.LOADING && !liveState.cleanupRequired) {
        return CurriculumGradeCache.Loading
    }
    if (currentCreditOwner(liveState, liveReference) != owner) return CurriculumGradeCache.Unavailable
    val liveSnapshot = service.cachedCreditSnapshot.value
    if (snapshot != liveSnapshot || readFailureOwner != service.creditCacheReadFailure.value) {
        return CurriculumGradeCache.Loading
    }
    val restoringOrSyncing = !restored || (snapshot == null && gradeState.owner == owner &&
        gradeState.connection == GradesConnection.CONNECTING)
    val projected = remember(state, reference, snapshot, restoringOrSyncing, readFailureOwner, restoreFailed) {
        projectCreditCache(state, reference, snapshot, !restoringOrSyncing, readFailureOwner, restoreFailed)
    }
    if (currentCreditOwner(account.state.value, account.accountReference.value) != owner ||
        service.cachedCreditSnapshot.value != snapshot ||
        service.creditCacheReadFailure.value != readFailureOwner) return CurriculumGradeCache.Unavailable
    return projected
}
