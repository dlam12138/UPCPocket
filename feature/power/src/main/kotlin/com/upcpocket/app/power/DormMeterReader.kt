package com.upcpocket.app.power

import com.upcpocket.app.data.power.*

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

/** Read-only requests do not change the power page's saved input, snapshots or history. */
interface DormMeterReader {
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
) : DormMeterReader {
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
    override suspend fun read(meter: DormMeter): DormMeterResult = when (meter) {
        is DormMeter.Tangdaowan -> {
            validate(meter.building, meter.room)
            require(meterKindOf(meter.building.trim()) == meter.kind)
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
            validate(meter.building, meter.room, meter.roomId, meter.buildingId, meter.floor)
            validateGuzhenkou(meter)
            val reading = queryGuzhenkou(meter.roomId.trim()).firstOrNull()
                ?: throw ElectricityException("没有查到该房间的电量信息")
            DormMeterResult.Reading(PowerSnapshot(meter.building.trim(), meter.room.trim(),
                reading.totalSurplusText, now(), PowerCampus.GUZHENKOU, meter.roomId.trim(), reading.collectTime))
        }
    }

    override suspend fun cachedRead(meter: DormMeter): PowerSnapshot? {
        val snapshot = (cache.cachedRead() as? PowerSnapshotCacheRead.Ready)?.snapshot ?: return null
        val valid = PowerSnapshot.valid(snapshot.building, snapshot.room, snapshot.kwh, snapshot.fetchedAt,
            snapshot.campus, snapshot.roomId)
        return snapshot.takeIf { valid && when (meter) {
            is DormMeter.Tangdaowan -> meterKindOf(meter.building.trim()) == meter.kind && it.matches(meter.building, meter.room)
            is DormMeter.Guzhenkou -> it.matchesGuzhenkou(meter.roomId) &&
                it.building == meter.building.trim() && it.room == meter.room.trim()
        } }
    }

    private fun validate(vararg values: String) {
        require(values.all { it.isNotBlank() && it.trim().length <= PowerSnapshot.MAX_TARGET_LENGTH })
    }
}
