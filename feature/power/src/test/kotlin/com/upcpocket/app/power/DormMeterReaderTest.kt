package com.upcpocket.app.power

import com.upcpocket.app.data.power.*
import java.math.BigDecimal
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DormMeterReaderTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun `saved guzhenkou snapshot is trusted without directory fields and survives failed refresh`() = runTest {
        val store = PowerSnapshotStore(java.io.File(temp.newFolder(), "power.json"))
        val expectedSnapshot = PowerSnapshot("1号楼", "101", "8", 100, PowerCampus.GUZHENKOU, "room-id")
        store.save(expectedSnapshot)
        assertEquals(expectedSnapshot, store.load())
        val input = object : PowerInputStore {
            override val input = flowOf(PowerInput())
            override suspend fun save(building: String, room: String) = Unit
            override suspend fun clear() = Unit
        }
        val service = PowerService(
            repositoryProvider = { PowerReadingRepository(store, fetchGuzhenkou = { emptyList() },
                fetch = { _, _ -> error("unexpected") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
            tangdaowanMetersProvider = { InMemoryTangdaowanMeterStore(TangdaowanMeterState(
                acInput = TangdaowanMeterInput("08号楼空调(48)", "101"))) },
        )
        var queried = false
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), service,
            queryGuzhenkou = { queried = true; emptyList() },
            validateGuzhenkou = { fail("saved meter should not require directory validation") })
        assertEquals(expectedSnapshot, service.cached())
        val meter = reader.savedDefaultMeter() as DormMeter.Guzhenkou
        assertEquals("room-id", meter.roomId)
        assertEquals("", meter.buildingId)
        assertEquals(meter, reader.savedDefaultMeter(TangdaowanMeterKind.AC))
        val brokenTangdaowanStore = PowerService(
            repositoryProvider = { PowerReadingRepository(store, fetch = { _, _ -> error("unexpected") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
            tangdaowanMetersProvider = { throw IOException("tangdaowan storage unavailable") },
        )
        val independentReader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), brokenTangdaowanStore)
        assertEquals(meter, independentReader.savedDefaultMeter(TangdaowanMeterKind.AC))
        // A failed refresh must preserve the existing cached snapshot.
        try { reader.read(meter); fail("expected empty upstream result") } catch (_: ElectricityException) { }
        assertTrue(queried)
        assertEquals("8", reader.cachedRead(meter)?.kwh)
    }

    @Test fun `cancelled saved meter refresh leaves shared snapshot unchanged`() = runTest {
        val store = PowerSnapshotStore(java.io.File(temp.newFolder(), "power.json"))
        val original = PowerSnapshot("08号楼", "101", "8", 100)
        store.save(original)
        val input = object : PowerInputStore {
            override val input = flowOf(PowerInput())
            override suspend fun save(building: String, room: String) = Unit
            override suspend fun clear() = Unit
        }
        val service = PowerService(
            repositoryProvider = { PowerReadingRepository(store, fetch = { _, _ -> error("blocking transport must not be used") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
        )
        val started = CompletableDeferred<Unit>()
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), service,
            queryTangdaowan = { _, _ -> started.complete(Unit); awaitCancellation() })
        val task = async { reader.read(DormMeter.Tangdaowan("08号楼", "101")) }
        started.await()
        task.cancelAndJoin()
        assertEquals(original, service.cached())
        assertEquals(original, store.load())
    }

    @Test fun `wrapped transport failure keeps network subtype but business failure stays distinct`() = runTest {
        val cache = object : PowerHomeReader {
            override val snapshot = flowOf<PowerSnapshot?>(null)
            override suspend fun cachedRead() = PowerSnapshotCacheRead.NoFile
        }
        var network = true
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), cache,
            queryTangdaowan = { _, _ ->
                if (network) throw ElectricityException("network", java.net.SocketTimeoutException())
                throw ElectricityException("invalid room")
            })
        try { reader.read(DormMeter.Tangdaowan("1", "101")); fail("expected timeout") }
        catch (_: java.net.SocketTimeoutException) { }
        network = false
        try { reader.read(DormMeter.Tangdaowan("1", "101")); fail("expected business error") }
        catch (e: ElectricityException) { assertNull(e.cause) }
    }

    @Test fun `saved tangdaowan slots select requested meter without mixing rooms`() = runTest {
        val state = TangdaowanMeterState(
            roomInput = TangdaowanMeterInput("08号楼", "101"),
            acInput = TangdaowanMeterInput("08号楼空调(48)", "101"),
        )
        val input = object : PowerInputStore {
            override val input = flowOf(PowerInput())
            override suspend fun save(building: String, room: String) = Unit
            override suspend fun clear() = Unit
        }
        val service = PowerService(
            repositoryProvider = { PowerReadingRepository(PowerSnapshotStore(temp.newFile("slots.json")),
                fetch = { _, _ -> error("unexpected") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
            tangdaowanMetersProvider = { InMemoryTangdaowanMeterStore(state) },
        )
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), service)
        assertEquals(DormMeter.Tangdaowan("08号楼", "101", TangdaowanMeterKind.ROOM),
            reader.savedDefaultMeter(TangdaowanMeterKind.ROOM))
        assertEquals(DormMeter.Tangdaowan("08号楼空调(48)", "101", TangdaowanMeterKind.AC),
            reader.savedDefaultMeter(TangdaowanMeterKind.AC))
    }

    @Test fun `missing requested tangdaowan meter never falls back to other kind`() = runTest {
        val input = object : PowerInputStore {
            override val input = flowOf(PowerInput())
            override suspend fun save(building: String, room: String) = Unit
            override suspend fun clear() = Unit
        }
        val service = PowerService(
            repositoryProvider = { PowerReadingRepository(PowerSnapshotStore(java.io.File(temp.newFolder(), "power.json")),
                fetch = { _, _ -> error("unexpected") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
            tangdaowanMetersProvider = { InMemoryTangdaowanMeterStore(TangdaowanMeterState(
                roomInput = TangdaowanMeterInput("08号楼", "101"))) },
        )
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), service)
        assertNull(reader.savedDefaultMeter(TangdaowanMeterKind.AC))
        assertEquals(DormMeter.Tangdaowan("08号楼", "101", TangdaowanMeterKind.ROOM),
            reader.savedDefaultMeter(TangdaowanMeterKind.ROOM))
    }

    @Test fun `saved guzhenkou input ignores meter kind when no snapshot and campus is all`() = runTest {
        val input = object : PowerInputStore {
            override val input = flowOf(PowerInput())
            override suspend fun save(building: String, room: String) = Unit
            override suspend fun clear() = Unit
        }
        val guzhenkouInput = InMemoryGuzhenkouPowerInputStore().apply {
            save(GuzhenkouPowerInput("building", "1号楼", "1", "1层", "room", "101"))
        }
        val service = PowerService(
            repositoryProvider = { PowerReadingRepository(PowerSnapshotStore(java.io.File(temp.newFolder(), "power.json")),
                fetch = { _, _ -> error("unexpected") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
            guzhenkouInput = guzhenkouInput,
        )
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), service)
        assertEquals(DormMeter.Guzhenkou("1号楼", "101", "room", "building", "1"),
            reader.savedDefaultMeter(TangdaowanMeterKind.AC))
    }

    @Test fun `matching shared cache does not depend on tangdaowan meter storage`() = runTest {
        val original = PowerSnapshot("08号楼", "101", "8", 100)
        val store = PowerSnapshotStore(java.io.File(temp.newFolder(), "power.json"))
        store.save(original)
        val input = object : PowerInputStore {
            override val input = flowOf(PowerInput())
            override suspend fun save(building: String, room: String) = Unit
            override suspend fun clear() = Unit
        }
        val service = PowerService(
            repositoryProvider = { PowerReadingRepository(store, fetch = { _, _ -> error("unexpected") }) },
            electricity = TangdaowanElectricityService(), input = input, onSnapshotChanged = {},
            tangdaowanMetersProvider = { throw IOException("storage unavailable") },
        )
        val reader = DefaultDormMeterReader(TangdaowanElectricityService(), GuzhenkouElectricityClient(), service)
        assertEquals(original, reader.cachedRead(DormMeter.Tangdaowan("08号楼", "101")))
    }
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
