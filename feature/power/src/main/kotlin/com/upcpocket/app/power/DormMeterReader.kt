package com.upcpocket.app.power

import com.upcpocket.app.data.power.*
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.flow.first

/** An explicitly selected meter; never derived from model-supplied account information. */
sealed interface DormMeter {
    data class Tangdaowan(val building: String, val room: String, val kind: TangdaowanMeterKind = meterKindOf(building)) : DormMeter
    data class Guzhenkou(
        val building: String, val room: String, val roomId: String,
        val buildingId: String = "", val floor: String = "",
    ) : DormMeter
}

sealed interface DormMeterResult {
    data class Reading(val snapshot: PowerSnapshot) : DormMeterResult
    data class Ambiguous(val candidates: List<ElectricityProtocol.Candidate>) : DormMeterResult
}

/** Saved targets may refresh the shared snapshot; temporary targets do not change saved input. */
interface DormMeterReader {
    suspend fun savedDefaultMeter(preferredKind: TangdaowanMeterKind? = null): DormMeter? = null
    suspend fun read(meter: DormMeter): DormMeterResult
    suspend fun cachedRead(meter: DormMeter): PowerSnapshot?
    suspend fun tangdaowanBuildings(kind: TangdaowanMeterKind): List<String>
    suspend fun guzhenkouBuildings(): List<GuzhenkouElectricityProtocol.Building>
    suspend fun guzhenkouFloors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor>
    suspend fun guzhenkouRooms(buildingId: String, floor: String): List<GuzhenkouElectricityProtocol.Room>
}

internal class DefaultDormMeterReader(
    private val tangdaowan: TangdaowanElectricityService,
    private val guzhenkou: GuzhenkouElectricityClient,
    private val cache: PowerHomeReader,
    private val now: () -> Long = System::currentTimeMillis,
    private val queryTangdaowan: suspend (String, String) -> ElectricityResult = { building, room -> CancellableDormMeterTransport.tangdaowan(building, room) },
    private val queryGuzhenkou: suspend (String) -> List<GuzhenkouElectricityProtocol.ElectricReading> = CancellableDormMeterTransport::guzhenkou,
    private val validateGuzhenkou: suspend (DormMeter.Guzhenkou) -> Unit = CancellableDormMeterTransport::validateGuzhenkou,
    private val preferredCampus: PowerCampusPreferenceProvider = AllPowerCampusPreferenceProvider,
) : DormMeterReader {
    private val service get() = cache as? PowerService

    override suspend fun savedDefaultMeter(preferredKind: TangdaowanMeterKind?): DormMeter? {
        val service = service ?: return null
        val input = service.guzhenkouSavedInput.first()
        val snapshot = service.cached()
        val campusPreference = (preferredCampus.preferredCampus().first() as? PowerCampusPreference.Selected)?.campus
        // An existing Guzhenkou selection has one meter; a model's ROOM/AC hint does not switch campuses.
        if (snapshot?.campus == PowerCampus.GUZHENKOU &&
            PowerSnapshot.valid(snapshot.building, snapshot.room, snapshot.kwh, snapshot.fetchedAt,
                snapshot.campus, snapshot.roomId)) {
            return DormMeter.Guzhenkou(snapshot.building, snapshot.room, snapshot.roomId,
                input.buildingId.takeIf { input.roomId == snapshot.roomId }.orEmpty(),
                input.floor.takeIf { input.roomId == snapshot.roomId }.orEmpty())
        }
        if (snapshot == null && campusPreference == PowerCampus.GUZHENKOU &&
            validTarget(input.buildingName, input.roomName, input.roomId)) {
            return DormMeter.Guzhenkou(input.buildingName, input.roomName, input.roomId, input.buildingId, input.floor)
        }
        val state = service.loadTangdaowanMeters()
        fun tang(kind: TangdaowanMeterKind): DormMeter.Tangdaowan? {
            val savedInput = state.inputFor(kind)
            val snap = state.snapshotFor(kind)
            val useInput = validTarget(savedInput.building, savedInput.room)
            val building = (if (useInput) savedInput.building else snap?.building.orEmpty()).trim()
            val room = (if (useInput) savedInput.room else snap?.room.orEmpty()).trim()
            return if (validTarget(building, room) && meterKindOf(building) == kind)
                DormMeter.Tangdaowan(building, room, kind) else null
        }
        if (preferredKind != null) tang(preferredKind)?.let { return it }
        if (snapshot != null && PowerSnapshot.valid(snapshot.building, snapshot.room, snapshot.kwh,
                snapshot.fetchedAt, snapshot.campus, snapshot.roomId)) {
            when (snapshot.campus) {
                PowerCampus.TANGDAOWAN -> if (preferredKind == null || meterKindOf(snapshot.building) == preferredKind)
                    return DormMeter.Tangdaowan(snapshot.building, snapshot.room)
                PowerCampus.GUZHENKOU -> return DormMeter.Guzhenkou(snapshot.building, snapshot.room, snapshot.roomId,
                    input.buildingId.takeIf { input.roomId == snapshot.roomId }.orEmpty(),
                    input.floor.takeIf { input.roomId == snapshot.roomId }.orEmpty())
            }
        }
        val gzk = if (validTarget(input.buildingName, input.roomName, input.roomId))
            DormMeter.Guzhenkou(input.buildingName, input.roomName, input.roomId, input.buildingId, input.floor) else null
        if (preferredKind != null) return if (snapshot == null) gzk else null
        val tdw = tang(TangdaowanMeterKind.ROOM) ?: tang(TangdaowanMeterKind.AC)
        return when (campusPreference) {
            PowerCampus.TANGDAOWAN -> tdw ?: gzk
            else -> gzk ?: tdw
        }
    }

    private fun validTarget(vararg values: String) = values.all {
        it.isNotBlank() && it.trim().length <= PowerSnapshot.MAX_TARGET_LENGTH
    }
    override suspend fun tangdaowanBuildings(kind: TangdaowanMeterKind): List<String> =
        filterBuildingsForMeter(CancellableDormMeterTransport.tangdaowanBuildings(), kind)
    override suspend fun guzhenkouBuildings() = CancellableDormMeterTransport.guzhenkouBuildings()
    override suspend fun guzhenkouFloors(buildingId: String): List<GuzhenkouElectricityProtocol.Floor> {
        validate(buildingId)
        return CancellableDormMeterTransport.guzhenkouFloors(buildingId.trim())
    }
    override suspend fun guzhenkouRooms(buildingId: String, floor: String): List<GuzhenkouElectricityProtocol.Room> {
        validate(buildingId, floor)
        return CancellableDormMeterTransport.guzhenkouRooms(buildingId.trim(), floor.trim())
    }
    override suspend fun read(meter: DormMeter): DormMeterResult = try {
        readInternal(meter)
    } catch (e: ElectricityException) {
        // Service clients wrap transport failures; preserve their exact network subtype for the scheduler.
        var cause: Throwable? = e.cause
        while (cause != null) {
            if (cause is ConnectException || cause is NoRouteToHostException ||
                cause is SocketTimeoutException || cause is UnknownHostException) throw cause as IOException
            cause = cause.cause
        }
        throw e
    }

    private suspend fun readInternal(meter: DormMeter): DormMeterResult {
        return when (meter) {
        is DormMeter.Tangdaowan -> {
            validate(meter.building, meter.room)
            require(meterKindOf(meter.building.trim()) == meter.kind)
            val current = service?.cached()
            if (current?.matches(meter.building, meter.room) == true) {
                service?.refreshExpected(current, queryTangdaowan, queryGuzhenkou)?.let { return DormMeterResult.Reading(it) }
            }
            when (val result = queryTangdaowan(meter.building.trim(), meter.room.trim())) {
                is ElectricityResult.Ambiguous -> DormMeterResult.Ambiguous(result.candidates)
                is ElectricityResult.Success -> {
                    require(result.reading.matches(meter.building, meter.room))
                    DormMeterResult.Reading(PowerSnapshot(result.reading.building, result.reading.room,
                        result.reading.kwh.toPlainString(), now()))
                }
            }
        }
        is DormMeter.Guzhenkou -> {
            validate(meter.building, meter.room, meter.roomId)
            val saved = savedDefaultMeter() as? DormMeter.Guzhenkou
            val trusted = saved != null && saved.building.trim() == meter.building.trim() &&
                saved.room.trim() == meter.room.trim() && saved.roomId.trim() == meter.roomId.trim()
            if (!trusted) {
                validate(meter.buildingId, meter.floor)
                validateGuzhenkou(meter)
            }
            if (trusted) {
                val current = service?.cached()
                if (current != null && current.matchesGuzhenkou(meter.roomId) &&
                    current.building == meter.building.trim() && current.room == meter.room.trim()) {
                    service?.refreshExpected(current, queryTangdaowan, queryGuzhenkou)?.let { return DormMeterResult.Reading(it) }
                }
            }
            val reading = queryGuzhenkou(meter.roomId.trim()).firstOrNull()
                ?: throw ElectricityException("没有查到该房间的电量信息")
            DormMeterResult.Reading(PowerSnapshot(meter.building.trim(), meter.room.trim(),
                reading.totalSurplusText, now(), PowerCampus.GUZHENKOU, meter.roomId.trim(), reading.collectTime))
        }
        }
    }

    override suspend fun cachedRead(meter: DormMeter): PowerSnapshot? {
        val shared = (cache.cachedRead() as? PowerSnapshotCacheRead.Ready)?.snapshot
        fun matches(snapshot: PowerSnapshot): Boolean = PowerSnapshot.valid(snapshot.building, snapshot.room,
            snapshot.kwh, snapshot.fetchedAt, snapshot.campus, snapshot.roomId) && when (meter) {
            is DormMeter.Tangdaowan -> meterKindOf(meter.building.trim()) == meter.kind && snapshot.matches(meter.building, meter.room)
            is DormMeter.Guzhenkou -> snapshot.matchesGuzhenkou(meter.roomId) &&
                snapshot.building == meter.building.trim() && snapshot.room == meter.room.trim()
        }
        if (shared != null && matches(shared)) return shared
        val slot = if (meter is DormMeter.Tangdaowan) service?.loadTangdaowanMeters()?.snapshotFor(meter.kind) else null
        return slot?.takeIf(::matches)
    }

    private fun validate(vararg values: String) {
        require(values.all { it.isNotBlank() && it.trim().length <= PowerSnapshot.MAX_TARGET_LENGTH })
    }
}
