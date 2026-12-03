package com.upcpocket.app.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.curriculum.CurriculumGrade
import com.upcpocket.app.curriculum.CurriculumGradeCache
import com.upcpocket.app.curriculum.CurriculumGradeOutcome
import com.upcpocket.app.grades.GradesConnection
import com.upcpocket.app.grades.GradesCreditCacheState
import com.upcpocket.app.grades.GradesCreditReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers

internal fun currentCreditOwner(state: SchoolAccountState, reference: SchoolAccountReference?): SchoolAccountReference? =
    reference?.takeIf {
        state.isCredentialSaved && !state.blocksPersonalSessions && state.generation == it.credentialGeneration
    }

internal fun projectCreditCache(
    state: SchoolAccountState,
    reference: SchoolAccountReference?,
    cacheState: GradesCreditCacheState,
    syncingForOwner: Boolean = false,
    restoreFailed: Boolean = false,
): CurriculumGradeCache {
    if (state.status == SchoolAccountStatus.LOADING && !state.cleanupRequired) return CurriculumGradeCache.Loading
    val owner = currentCreditOwner(state, reference) ?: return CurriculumGradeCache.Unavailable
    return when (cacheState) {
        GradesCreditCacheState.Loading -> if (restoreFailed) CurriculumGradeCache.ReadFailed else CurriculumGradeCache.Loading
        is GradesCreditCacheState.Missing -> when {
            cacheState.owner != owner -> CurriculumGradeCache.Loading
            restoreFailed -> CurriculumGradeCache.ReadFailed
            syncingForOwner -> CurriculumGradeCache.Loading
            else -> CurriculumGradeCache.Missing
        }
        is GradesCreditCacheState.ReadFailed -> if (cacheState.owner == owner) {
            CurriculumGradeCache.ReadFailed
        } else {
            CurriculumGradeCache.Loading
        }
        is GradesCreditCacheState.Ready -> if (cacheState.owner == owner) {
            CurriculumGradeCache.Ready(
                courses = cacheState.snapshot.courses.map {
                    CurriculumGrade(it.code, it.name, it.credits, it.nature, CurriculumGradeOutcome.valueOf(it.outcome.name))
                },
                incomplete = cacheState.snapshot.incomplete,
                readFailed = restoreFailed || cacheState.readFailureOwner == owner,
            )
        } else {
            CurriculumGradeCache.Loading
        }
    }
}

@Composable
internal fun curriculumGradeCache(account: SchoolAccountReferenceReader, service: GradesCreditReader?): CurriculumGradeCache {
    if (service == null) return CurriculumGradeCache.Unavailable
    val state by account.state.collectAsState(context = Dispatchers.Main.immediate)
    val reference by account.accountReference.collectAsState(context = Dispatchers.Main.immediate)
    val cacheState by service.creditCacheState.collectAsState(context = Dispatchers.Main.immediate)
    val gradeState by service.state.collectAsState(context = Dispatchers.Main.immediate)
    val owner = currentCreditOwner(state, reference)
    var restoreFailed by remember(service, owner) { mutableStateOf(false) }
    LaunchedEffect(service, owner) {
        if (owner != null) {
            restoreFailed = false
            try {
                service.restore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                restoreFailed = true
            }
        }
    }
    val syncingForOwner = gradeState.owner == owner && gradeState.connection == GradesConnection.CONNECTING
    return remember(state, reference, cacheState, syncingForOwner, restoreFailed) {
        projectCreditCache(state, reference, cacheState, syncingForOwner, restoreFailed)
    }
}
