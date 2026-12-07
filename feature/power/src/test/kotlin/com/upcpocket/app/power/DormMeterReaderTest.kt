package com.upcpocket.app.power

import com.upcpocket.app.data.power.*
import java.math.BigDecimal
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.OkHttpClient

class DormMeterReaderTest {
    @Test fun `directory rejects missing selections before network`() = runTest {
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf<PowerSnapshot?>(null)
            override suspend fun cachedRead() = PowerSnapshotCacheRead.NoFile
        }
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache)
        try {
            reader.guzhenkouFloors("")
            fail("Expected missing building rejection")
        } catch (_: IllegalArgumentException) { }
        try {
            reader.guzhenkouRooms("building", " ")
            fail("Expected missing floor rejection")
        } catch (_: IllegalArgumentException) { }
    }
    @Test fun `electricity reader retains network failure type through actual transport`() = runTest {
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException()
        }).build()
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf<PowerSnapshot?>(null)
            override suspend fun cachedRead() = PowerSnapshotCacheRead.NoFile
        }
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache,
            queryTangdaowan = { building, room -> CancellableDormMeterTransport.tangdaowan(building, room, client) })
        try {
            reader.read(DormMeter.Tangdaowan("1", "101"))
            fail("Expected network failure")
        } catch (_: UnknownHostException) { }
    }
    @Test fun `read does not update home cache and fallback only matches selected meter`() = runTest {
        val original = PowerSnapshot("1", "101", "8", 100)
        var cacheReads = 0
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf(original)
            override suspend fun cachedRead(): PowerSnapshotCacheRead {
                cacheReads++
                return PowerSnapshotCacheRead.Ready(original)
            }
        }
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache,
            now = { 200 }, queryTangdaowan = { building, room ->
                ElectricityResult.Success(ElectricityReading(building, room, "fixture", BigDecimal("12")))
            })
        val result = reader.read(DormMeter.Tangdaowan("2", "202")) as DormMeterResult.Reading
        assertEquals("12", result.snapshot.kwh)
        assertEquals(0, cacheReads)
        assertNull(reader.cachedRead(DormMeter.Tangdaowan("2", "202")))
        assertEquals(original, reader.cachedRead(DormMeter.Tangdaowan("1", "101")))
        assertNull(reader.cachedRead(DormMeter.Guzhenkou("1", "101", "fixture")))
    }

    @Test fun `tangdaowan room and air conditioner remain separate confirmed meters`() = runTest {
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf<PowerSnapshot?>(null)
            override suspend fun cachedRead() = PowerSnapshotCacheRead.NoFile
        }
        var calls = 0
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache,
            queryTangdaowan = { building, room -> calls++; ElectricityResult.Success(ElectricityReading(building, room, "fixture", BigDecimal("12"))) })
        reader.read(DormMeter.Tangdaowan("08号楼", "101", TangdaowanMeterKind.ROOM))
        reader.read(DormMeter.Tangdaowan("08号楼空调(48)", "101", TangdaowanMeterKind.AC))
        try {
            reader.read(DormMeter.Tangdaowan("08号楼空调(48)", "101", TangdaowanMeterKind.ROOM))
            fail("Expected meter kind mismatch")
        } catch (_: IllegalArgumentException) { }
        assertEquals(2, calls)
    }

    @Test fun `cached fallback never crosses the room and air conditioner meters`() = runTest {
        var original = PowerSnapshot("08号楼空调(48)", "101", "8", 100)
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf<PowerSnapshot?>(null)
            override suspend fun cachedRead() = PowerSnapshotCacheRead.Ready(original)
        }
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache)
        val ac = DormMeter.Tangdaowan("08号楼空调(48)", "101", TangdaowanMeterKind.AC)
        assertEquals(original, reader.cachedRead(ac))
        assertNull(reader.cachedRead(DormMeter.Tangdaowan("08号楼", "101", TangdaowanMeterKind.ROOM)))
        assertNull(reader.cachedRead(DormMeter.Tangdaowan("08号楼空调(48)", "101", TangdaowanMeterKind.ROOM)))
        assertNull(reader.cachedRead(DormMeter.Tangdaowan("08号楼空调(48)", "102", TangdaowanMeterKind.AC)))
        original = PowerSnapshot("08号楼", "101", "5", 100)
        assertNull(reader.cachedRead(ac))
    }

    @Test fun `guzhenkou directory mismatch rejects before electricity query`() = runTest {
        var queried = false
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf<PowerSnapshot?>(null)
            override suspend fun cachedRead() = PowerSnapshotCacheRead.NoFile
        }
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache,
            queryGuzhenkou = { queried = true; emptyList() },
            validateGuzhenkou = { throw ElectricityException("房间与学校目录不一致") })
        try {
            reader.read(DormMeter.Guzhenkou("一号楼", "101", "other-id", "building-id", "1"))
            fail("Expected a directory mismatch")
        } catch (_: IOException) { }
        assertFalse(queried)
    }
}
