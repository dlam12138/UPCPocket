package com.upcpocket.app.library

import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.data.library.*
import com.upcpocket.app.data.chaoxing.*

/** Read-only facade: no token, login, reservation or cancellation operation is exposed. */
interface LibraryQueryReader {
    suspend fun filters(): LibraryFilters
    suspend fun rooms(buildingId: String, date: String): List<LibraryRoom>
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
        val reference = account.accountReference.value ?: throw LibrarySessionExpiredException()
        val session = service.repository.session.value ?: throw LibrarySessionExpiredException()
        if (account.state.value.blocksPersonalSessions || !account.state.value.isCredentialSaved ||
            account.state.value.generation != reference.credentialGeneration) throw LibrarySessionExpiredException()
        val result = block()
        if (account.state.value.blocksPersonalSessions || !account.state.value.isCredentialSaved ||
            account.state.value.generation != reference.credentialGeneration || account.accountReference.value != reference ||
            service.repository.session.value !== session) throw LibrarySessionExpiredException()
        return result
    }
    override suspend fun filters() = read { service.repository.assistantFilters() }
    override suspend fun rooms(buildingId: String, date: String) = read { service.repository.assistantRooms(buildingId, date) }
    override suspend fun startTimes(seatId: String, date: String) = read { service.repository.assistantStartTimes(seatId, date) }
    override suspend fun endTimes(seatId: String, date: String, start: String) = read { service.repository.assistantEndTimes(seatId, date, start) }
    override suspend fun myReservations() = read { service.repository.assistantReservations() }
    override suspend fun chaoxingRooms(kind: ChaoxingSeatKind, date: String) = chaoxing.assistantRooms(kind, date)
    override suspend fun chaoxingUsedTimes(kind: ChaoxingSeatKind, roomId: Int, seatNum: String, date: String) =
        chaoxing.assistantUsedTimes(kind, roomId, seatNum, date)
}
