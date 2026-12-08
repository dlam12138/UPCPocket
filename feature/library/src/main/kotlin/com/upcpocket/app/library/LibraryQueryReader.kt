package com.upcpocket.app.library

import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.data.library.*
import com.upcpocket.app.data.chaoxing.*
import java.net.ConnectException

enum class LibraryQueryAuthFailure { ACCOUNT_REQUIRED, INTERACTION_REQUIRED, UNAVAILABLE }
class LibraryQueryAuthException(val reason: LibraryQueryAuthFailure) : Exception("Library authentication unavailable")
data class LibraryAvailability(val library: String, val rooms: List<LibraryRoom>)

private suspend fun availability(
    library: String?, date: String,
    filters: suspend () -> LibraryFilters,
    rooms: suspend (String, String) -> List<LibraryRoom>,
): LibraryAvailability? {
    val available = filters()
    val selected = library?.trim() ?: available.buildings.firstOrNull()?.name?.trim() ?: return null
    val matches = available.buildings.filter {
        it.name.trim() == selected || it.name.trim().removeSuffix("图书馆") == selected.removeSuffix("图书馆")
    }
    if (matches.size != 1 || date !in available.dates) return null
    return LibraryAvailability(selected, rooms(matches.single().id, date))
}

internal fun libraryQueryFailure(reason: LibraryAccountAuthFailure): LibraryQueryAuthFailure = when (reason) {
    LibraryAccountAuthFailure.INTERACTION_REQUIRED -> LibraryQueryAuthFailure.INTERACTION_REQUIRED
    LibraryAccountAuthFailure.INVALID_CREDENTIALS, LibraryAccountAuthFailure.ACCOUNT_UNAVAILABLE -> LibraryQueryAuthFailure.ACCOUNT_REQUIRED
    else -> LibraryQueryAuthFailure.UNAVAILABLE
}

internal fun chaoxingQueryFailure(reason: ChaoxingAuthFailure): LibraryQueryAuthFailure = when (reason) {
    ChaoxingAuthFailure.INTERACTION_REQUIRED -> LibraryQueryAuthFailure.INTERACTION_REQUIRED
    ChaoxingAuthFailure.INVALID_CREDENTIALS, ChaoxingAuthFailure.ACCOUNT_UNAVAILABLE -> LibraryQueryAuthFailure.ACCOUNT_REQUIRED
    else -> LibraryQueryAuthFailure.UNAVAILABLE
}

/** Read-only facade: no token, login, reservation or cancellation operation is exposed. */
interface LibraryQueryReader {
    suspend fun filters(): LibraryFilters
    suspend fun rooms(buildingId: String, date: String): List<LibraryRoom>
    /** A null name chooses the first available Tangdaowan library; null result means invalid selection/date. */
    suspend fun libseatAvailability(library: String?, date: String): LibraryAvailability? =
        availability(library, date, { filters() }, { building, day -> rooms(building, day) })
    suspend fun startTimes(seatId: String, date: String): List<LibraryTimeOption>
    suspend fun endTimes(seatId: String, date: String, start: String): List<LibraryTimeOption>
    suspend fun myReservations(): List<LibraryReservation>
    suspend fun chaoxingRooms(kind: ChaoxingSeatKind, date: String): ChaoxingSeatRoomPage
    suspend fun chaoxingUsedTimes(kind: ChaoxingSeatKind, roomId: Int, seatNum: String, date: String): List<ChaoxingTimeInterval>
}

internal class DefaultLibraryQueryReader(
    private val service: LibraryService,
    private val chaoxing: ChaoxingService,
    private val account: SchoolAccountReferenceReader,
) : LibraryQueryReader {
    private suspend fun <T> read(block: suspend () -> T): T {
        val reference = currentReference()
        var loginAttempted = false
        suspend fun login() {
            ensureCurrent(reference)
            loginAttempted = true
            when (val outcome = service.loginWithSavedAccount()) {
                LibraryAccountLoginResult.Success -> ensureCurrent(reference)
                is LibraryAccountLoginResult.Failure -> {
                    if (outcome.reason == LibraryAccountAuthFailure.NETWORK_UNAVAILABLE) throw ConnectException("Library network unavailable")
                    throw LibraryQueryAuthException(libraryQueryFailure(outcome.reason))
                }
            }
        }
        if (service.repository.session.value == null) {
            service.restoreSavedLibrarySession()
            ensureCurrent(reference)
            if (service.repository.session.value == null) login()
        }
        while (true) {
            ensureCurrent(reference)
            val session = service.repository.session.value ?: throw LibrarySessionExpiredException()
            try {
                val result = block()
                ensureCurrent(reference)
                if (service.repository.session.value !== session) throw LibrarySessionExpiredException()
                return result
            } catch (expired: LibrarySessionExpiredException) {
                ensureCurrent(reference)
                if (loginAttempted) throw expired
                // A concurrent session replacement must not be cleared or replaced by a late retry.
                if (!service.signOutIfCurrent(session.token)) throw expired
                ensureCurrent(reference)
                login()
            }
        }
    }

    private fun currentReference() = account.accountReference.value?.takeIf {
        !account.state.value.blocksPersonalSessions && account.state.value.isCredentialSaved &&
            account.state.value.generation == it.credentialGeneration
    } ?: throw LibraryQueryAuthException(LibraryQueryAuthFailure.ACCOUNT_REQUIRED)

    private fun ensureCurrent(reference: com.upcpocket.app.account.api.SchoolAccountReference) {
        if (currentReference() != reference) throw LibraryQueryAuthException(LibraryQueryAuthFailure.UNAVAILABLE)
    }

    private suspend fun <T> readChaoxing(block: suspend () -> T): T {
        val reference = currentReference()
        var attempted = false
        suspend fun login() {
            ensureCurrent(reference)
            attempted = true
            when (val outcome = chaoxing.loginWithSavedAccount()) {
                ChaoxingLoginResult.Success -> ensureCurrent(reference)
                is ChaoxingLoginResult.Failure -> {
                    if (outcome.reason == ChaoxingAuthFailure.NETWORK_UNAVAILABLE) throw ConnectException("Library network unavailable")
                    throw LibraryQueryAuthException(chaoxingQueryFailure(outcome.reason))
                }
            }
        }
        if (chaoxing.session.value == null) login()
        return try {
            block().also { ensureCurrent(reference) }
        } catch (expired: ChaoxingSessionExpiredException) {
            ensureCurrent(reference)
            if (attempted) throw expired
            login()
            block().also { ensureCurrent(reference) }
        }
    }
    override suspend fun filters() = read { service.repository.assistantFilters() }
    override suspend fun rooms(buildingId: String, date: String) = read { service.repository.assistantRooms(buildingId, date) }
    override suspend fun libseatAvailability(library: String?, date: String) = read {
        availability(library, date, { service.repository.assistantFilters() },
            { building, day -> service.repository.assistantRooms(building, day) })
    }
    override suspend fun startTimes(seatId: String, date: String) = read { service.repository.assistantStartTimes(seatId, date) }
    override suspend fun endTimes(seatId: String, date: String, start: String) = read { service.repository.assistantEndTimes(seatId, date, start) }
    override suspend fun myReservations() = read { service.repository.assistantReservations() }
    override suspend fun chaoxingRooms(kind: ChaoxingSeatKind, date: String) = readChaoxing { chaoxing.assistantRooms(kind, date) }
    override suspend fun chaoxingUsedTimes(kind: ChaoxingSeatKind, roomId: Int, seatNum: String, date: String) =
        readChaoxing { chaoxing.assistantUsedTimes(kind, roomId, seatNum, date) }
}
