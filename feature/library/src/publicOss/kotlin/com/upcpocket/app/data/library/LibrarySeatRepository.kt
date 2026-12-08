package com.upcpocket.app.data.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LibrarySeatSession(
    val token: String,
    val user: LibraryUser,
)


/** 公开骨架保留本机会话代次与失效契约；不执行认证或学校请求。 */
@Suppress("UNUSED_PARAMETER")
class LibrarySeatRepository private constructor(
    private val sessionAllowed: () -> Boolean,
    private val reserveTransport: ReserveTransport?,
) {
    constructor(sessionAllowed: () -> Boolean = { true }) : this(sessionAllowed, null)
    internal constructor(reserveTransport: ReserveTransport, sessionAllowed: () -> Boolean = { true }) : this(sessionAllowed, reserveTransport)
    private val _session = MutableStateFlow<LibrarySeatSession?>(null)
    val session: StateFlow<LibrarySeatSession?> = _session.asStateFlow()
    val attemptLatch = ReservationAttemptLatch()
    private val sessionLock = Any()
    private var sessionGeneration = 0L
    internal fun hasAttempted(request: LibraryReservationRequest): Boolean { return attemptLatch.hasAttempted(request, sessionGeneration) }

    /** 先保留账号失效屏障，再拒绝所有在线操作。 */
    private fun closed(): Nothing {
        if (!sessionAllowed()) {
            clearSession()
            throw LibrarySessionExpiredException()
        }
        throw LibrarySeatException("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。")
    }

    suspend fun resolveSeatSession(
        token: String,
        alreadySeatToken: Boolean,
        guard: () -> Boolean = { true },
    ): LibrarySeatSession { closed() }

    suspend fun publishAuthenticatedSession(
        session: LibrarySeatSession,
        guard: () -> Boolean = { true },
    ): LibrarySeatSession {
        require(session.token.isNotBlank() && session.user.id.isNotBlank() && session.user.username.isNotBlank())
        val expected = currentSessionGeneration()
        if (!publishSessionIfCurrent(session, expected, guard)) throw LibrarySessionExpiredException()
        return session
    }

    fun clearSession(): Unit { synchronized(sessionLock) { sessionGeneration++; _session.value = null } }

    internal fun currentSessionGeneration(): Long { return synchronized(sessionLock) { sessionGeneration } }

    internal fun publishSessionIfCurrent(
        session: LibrarySeatSession,
        expected: Long,
        guard: () -> Boolean,
    ): Boolean = synchronized(sessionLock) {
        if (sessionGeneration != expected || !sessionAllowed() || !guard()) false
        else { _session.value = session; true }
    }

    suspend fun filters(): LibraryFilters { closed() }

    suspend fun floors(buildingId: String): List<LibraryFloor> { closed() }

    suspend fun rooms(buildingId: String, date: String): List<LibraryRoom> { closed() }

    suspend fun layout(roomId: String, date: String): LibrarySeatLayout { closed() }

    suspend fun timeSearchSeats(
        key: LibraryTimeSearchKey,
        page: Int,
        batch: Int,
        guard: () -> Boolean = { true },
    ): LibraryTimeSearchPage { closed() }

    suspend fun startTimes(seatId: String, date: String): List<LibraryTimeOption> { closed() }

    suspend fun endTimes(seatId: String, date: String, start: String): List<LibraryTimeOption> { closed() }

    suspend fun myReservations(): List<LibraryReservation> { closed() }

    internal suspend fun assistantFilters(): LibraryFilters { closed() }

    internal suspend fun assistantRooms(buildingId: String, date: String): List<LibraryRoom> { closed() }

    internal suspend fun assistantStartTimes(seatId: String, date: String): List<LibraryTimeOption> { closed() }

    internal suspend fun assistantEndTimes(seatId: String, date: String, start: String): List<LibraryTimeOption> { closed() }

    internal suspend fun assistantReservations(): List<LibraryReservation> { closed() }

    suspend fun history(page: Int = 1, pageSize: Int = 50): List<LibraryReservation> { closed() }

    suspend fun reserve(
        date: String,
        seatId: String,
        startId: String,
        endId: String,
    ): LibraryReservationAttempt { closed() }

    suspend fun cancel(reservationId: String): Unit { closed() }

    internal suspend fun <T> assistantWithToken(block: suspend (String) -> T): T { closed() }

}
