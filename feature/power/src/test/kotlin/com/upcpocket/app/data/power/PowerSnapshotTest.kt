package com.upcpocket.app.data.power

import com.upcpocket.app.platform.RefreshInvalidatedException
import java.io.File
import java.math.BigDecimal
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PowerSnapshotTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val success = ElectricityResult.Success(
        ElectricityReading(
            building = "01号楼(1)",
            room = "1101",
            systemNo = "0022250003",
            kwh = BigDecimal("17.34"),
        ),
    )

    private fun store(file: File = File(temp.newFolder(), "power-reading-v1.json")) =
        PowerSnapshotStore(file)

    @Test
    fun `changed saved target prevents a late home refresh commit`() = runBlocking {
        val cache = store()
        val original = PowerSnapshot("synthetic-building", "synthetic-room", "2", 1,
            campus = PowerCampus.GUZHENKOU, roomId = "synthetic-id")
        cache.save(original)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val allowed = AtomicBoolean(true)
        val repo = PowerReadingRepository(cache, fetchGuzhenkou = {
            started.complete(Unit)
            release.await()
            listOf(GuzhenkouElectricityProtocol.ElectricReading("synthetic-meter", BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ONE, null, null, ""))
        }, fetch = { _, _ -> error("unused") })
        repo.cached()
        val refresh = async { runCatching { repo.refreshCurrent(original, acceptGuzhenkou = { allowed.get() }) } }
        started.await()
        allowed.set(false)
        release.complete(Unit)
        assertTrue(refresh.await().exceptionOrNull() is RefreshInvalidatedException)
        assertEquals(original, repo.cached())
    }

    @Test
    fun `successful reading survives restart and keeps its own target`() = runBlocking {
        val cache = store()
        val repo = PowerReadingRepository(cache) { _, _ -> success }
        repo.query("01号楼(1)", "1101")

        val restarted = PowerReadingRepository(cache) { _, _ -> error("no network") }
        val saved = restarted.cached()
        assertEquals("01号楼(1)", saved?.building)
        assertEquals("1101", saved?.room)
        assertEquals("17.34", saved?.kwh)
        assertTrue(saved!!.matches("01号楼(1)", "1101"))
    }

    @Test
    fun `ambiguous wrong-room and failures never overwrite the last success`() = runBlocking {
        val cache = store()
        val originalRepo = PowerReadingRepository(cache) { _, _ -> success }
        originalRepo.query("01号楼(1)", "1101")
        val original = originalRepo.cached()

        val ambiguous = PowerReadingRepository(cache) {
                _, _ -> ElectricityResult.Ambiguous(
                    listOf(ElectricityProtocol.Candidate("1", "01号楼(1)", "1101")),
                )
        }
        ambiguous.query("01号楼(1)", "1101")
        assertEquals(original, ambiguous.cached())

        val wrongRoom = PowerReadingRepository(cache) { _, _ ->
            ElectricityResult.Success(
                ElectricityReading("01号楼(1)", "1102", "002", BigDecimal("9.99")),
            )
        }
        try {
            wrongRoom.query("01号楼(1)", "1101")
            fail("wrong room must not be treated as success")
        } catch (_: ElectricityException) {
            // expected
        }
        assertEquals(original, wrongRoom.cached())

        val offline = PowerReadingRepository(cache) { _, _ ->
            throw ElectricityException("offline fixture")
        }
        try {
            offline.query("01号楼(1)", "1101")
            fail("offline must fail")
        } catch (_: ElectricityException) {
            // expected
        }
        assertEquals(original, offline.cached())
    }

    @Test
    fun `clear removes target and value for widget`() = runBlocking {
        val cache = store()
        val repo = PowerReadingRepository(cache) { _, _ -> success }
        repo.query("01号楼(1)", "1101")
        repo.clear()
        assertNull(repo.cached())
        assertNull(PowerReadingRepository(cache) { _, _ -> success }.cached())
    }

    @Test
    fun `late success after clear cannot revive the snapshot`() = runBlocking {
        val cache = store()
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val repo = PowerReadingRepository(cache) { _, _ ->
            started.complete(Unit)
            gate.await()
            success
        }
        supervisorScope {
            val request = async(Dispatchers.Default) { repo.query("01号楼(1)", "1101") }
            started.await()
            repo.clear()
            gate.complete(Unit)
            try {
                request.await()
                fail("late result must be discarded after clear")
            } catch (_: RefreshInvalidatedException) {
                // expected
            }
        }
        assertNull(repo.cached())
    }

    @Test
    fun `widget refresh only queries the current successful target`() = runBlocking {
        val cache = store()
        val requested = mutableListOf<Pair<String, String>>()
        val repo = PowerReadingRepository(cache) { building, room ->
            requested += building to room
            success
        }
        repo.query("01号楼(1)", "1101")
        repo.refreshCurrent()
        assertEquals(
            listOf("01号楼(1)" to "1101", "01号楼(1)" to "1101"),
            requested,
        )

        repo.clear()
        assertNull(repo.refreshCurrent())
        assertEquals(2, requested.size)
    }

    @Test
    fun `corrupted snapshot is null instead of crashing or fabricated zero`() {
        val file = File(temp.newFolder(), "power-reading-v1.json")
        file.writeText("not-json-and-not-a-reading")
        val loaded = PowerSnapshotStore(file).load()
        assertNull(loaded)
    }

    @Test
    fun `typed cache read distinguishes a missing file valid data and corruption`() {
        val file = File(temp.newFolder(), "power-reading-v1.json")
        val cache = PowerSnapshotStore(file)
        val saved = PowerSnapshot(
            building = "01号楼(1)",
            room = "1101",
            kwh = "17.34",
            fetchedAt = 1_800_000_000_000L,
        )

        assertEquals(PowerSnapshotCacheRead.NoFile, cache.read())
        cache.save(saved)
        assertEquals(PowerSnapshotCacheRead.Ready(saved), cache.read())
        file.writeText("not-json-and-not-a-reading")
        assertEquals(PowerSnapshotCacheRead.ReadError, cache.read())
    }

    @Test
    fun `read errors do not initialize repository as a successful empty cache`() = runBlocking {
        val file = File(temp.newFolder(), "power-reading-v1.json")
        file.writeText("not-json-and-not-a-reading")
        val cache = PowerSnapshotStore(file)
        val repo = PowerReadingRepository(cache) { _, _ -> success }
        val saved = PowerSnapshot(
            building = "01号楼(1)",
            room = "1101",
            kwh = "17.34",
            fetchedAt = 1_800_000_000_000L,
        )

        assertEquals(PowerSnapshotCacheRead.ReadError, repo.cachedRead())
        assertNull(repo.cached())
        assertNull(repo.cachedBlocking())

        // Restore the fixture directly: Robolectric's Windows AtomicFile rename may leave
        // a corrupt base file in place when replacing it through startWrite/finishWrite.
        file.writeText(Json.encodeToString(saved))
        assertEquals(PowerSnapshotCacheRead.Ready(saved), repo.cachedRead())
        assertEquals(saved, repo.cached())
        assertEquals(saved, repo.cachedBlocking())
        assertEquals(saved, repo.snapshot.value)
    }

    @Test
    fun `legacy tangdaowan json without campus or roomId remains readable`() {
        val file = File(temp.newFolder(), "power-reading-v1.json")
        file.writeText("""{"building":"01号楼(1)","room":"1101","kwh":"17.34","fetchedAt":1800000000000}""")
        val loaded = PowerSnapshotStore(file).load()
        assertEquals(PowerCampus.TANGDAOWAN, loaded?.campus)
        assertEquals("", loaded?.roomId)
        assertEquals("", loaded?.collectTime)
        assertEquals("17.34", loaded?.kwh)
    }

    @Test
    fun `guzhenkou snapshot persists roomId and refreshCurrent dispatches to guzhenkou fetcher`() = runBlocking {
        val requestedRoomIds = mutableListOf<String>()
        var callCount = 0
        val repo = PowerReadingRepository(
            store = store(),
            fetch = { _, _ -> error("Tangdaowan fetcher must not be called") },
            fetchGuzhenkou = { roomId ->
                requestedRoomIds += roomId
                callCount++
                val isFirst = callCount == 1
                listOf(
                    GuzhenkouElectricityProtocol.ElectricReading(
                        equipmentId = "eq1",
                        surplusBuyKwh = if (isFirst) BigDecimal("42.50") else BigDecimal("41.90"),
                        surplusGiveKwh = BigDecimal("2.50"),
                        totalSurplusKwh = if (isFirst) BigDecimal("45.00") else BigDecimal("44.40"),
                        totalUsedKwh = BigDecimal("100.00"),
                        arrearsYuan = BigDecimal.ZERO,
                        collectTime = if (isFirst) "2026-12-06 10:15:00" else "2026-12-06 11:00:01",
                    ),
                )
            },
        )

        repo.queryGuzhenkou("1号楼", "1-101", "room-101")
        val first = repo.cached()
        assertEquals(PowerCampus.GUZHENKOU, first?.campus)
        assertEquals("1号楼", first?.building)
        assertEquals("1-101", first?.room)
        assertEquals("45.00", first?.kwh)
        assertEquals("room-101", first?.roomId)
        assertEquals("2026-12-06 10:15:00", first?.collectTime)

        val refreshed = repo.refreshCurrent()
        assertEquals("44.40", refreshed?.kwh)
        assertEquals("2026-12-06 11:00:01", refreshed?.collectTime)
        assertEquals(listOf("room-101", "room-101"), requestedRoomIds)
    }
}
