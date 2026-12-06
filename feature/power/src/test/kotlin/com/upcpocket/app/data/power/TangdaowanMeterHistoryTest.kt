package com.upcpocket.app.data.power

import com.upcpocket.app.power.PowerInput
import com.upcpocket.app.power.PowerInputStore
import com.upcpocket.app.power.PowerService
import com.upcpocket.app.platform.RefreshInvalidatedException
import com.upcpocket.app.ui.power.formatDeltaSummary
import com.upcpocket.app.ui.power.formatElapsedCompact
import com.upcpocket.app.ui.power.formatKwhDeltaShort
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class TangdaowanMeterHistoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val schoolBuildingsFixture = listOf(
        "01号楼(1)",
        "02号楼(2)",
        "03号楼(3)",
        "04号楼(4)",
        "04号楼空调(44)",
        "08号楼(8)",
        "08号楼空调(48)",
        "11号楼(11)",
        "11号楼空调(51)",
        "留学生楼(23)",
        "研究生1号楼(19)",
    )

    @Test
    fun `filterBuildingsForMeter separates room and ac buildings using school list only`() {
        val rooms = filterBuildingsForMeter(schoolBuildingsFixture, TangdaowanMeterKind.ROOM)
        val acs = filterBuildingsForMeter(schoolBuildingsFixture, TangdaowanMeterKind.AC)

        assertTrue(rooms.none { it.contains("空调") })
        assertTrue(acs.all { it.contains("空调") })
        assertEquals(
            listOf("01号楼(1)", "02号楼(2)", "03号楼(3)", "04号楼(4)", "08号楼(8)", "11号楼(11)", "留学生楼(23)", "研究生1号楼(19)"),
            rooms,
        )
        assertEquals(
            listOf("04号楼空调(44)", "08号楼空调(48)", "11号楼空调(51)"),
            acs,
        )
    }

    @Test
    fun `filterBuildingsForMeter offers no ac buildings when all options belong to room meters`() {
        val noAcList = listOf("东一楼(1)", "东二楼(2)")
        assertEquals(emptyList<String>(), filterBuildingsForMeter(noAcList, TangdaowanMeterKind.AC))
        assertEquals(emptyList<String>(), filterBuildingsForMeter(emptyList(), TangdaowanMeterKind.ROOM))
    }

    @Test
    fun `inferPairedBuilding matches exact base name and returns null when no real pair exists`() {
        assertEquals(
            "08号楼空调(48)",
            inferPairedBuilding("08号楼(8)", TangdaowanMeterKind.AC, schoolBuildingsFixture),
        )
        assertEquals(
            "08号楼(8)",
            inferPairedBuilding("08号楼空调(48)", TangdaowanMeterKind.ROOM, schoolBuildingsFixture),
        )
        assertNull(inferPairedBuilding("01号楼(1)", TangdaowanMeterKind.AC, schoolBuildingsFixture))
        assertNull(inferPairedBuilding("研究生1号楼(19)", TangdaowanMeterKind.AC, schoolBuildingsFixture))
        // Must not falsely match "1号楼" against "11号楼空调(51)".
        assertNull(inferPairedBuilding("1号楼(1)", TangdaowanMeterKind.AC, schoolBuildingsFixture))
    }

    @Test
    fun `mergePowerHistoryEntries replaces latest entry within 8 hours and appends at exact 8 hours`() {
        val t0 = 1_800_000_000_000L
        val first = PowerHistoryEntry("50.00", t0)
        val withinWindow = PowerHistoryEntry("48.20", t0 + POWER_HISTORY_REPLACE_WINDOW_MS - 1L)
        val atBoundary = PowerHistoryEntry("45.10", withinWindow.fetchedAt + POWER_HISTORY_REPLACE_WINDOW_MS)

        val step1 = mergePowerHistoryEntries(emptyList(), first)
        assertEquals(listOf(first), step1)

        val step2 = mergePowerHistoryEntries(step1, withinWindow)
        assertEquals(listOf(withinWindow), step2)

        val step3 = mergePowerHistoryEntries(step2, atBoundary)
        assertEquals(listOf(withinWindow, atBoundary), step3)
    }

    @Test
    fun `mergePowerHistoryEntries caps retained history at 60 entries in ascending order`() {
        val base = 1_800_000_000_000L
        val stepMs = 9L * 60L * 60L * 1000L
        var history = emptyList<PowerHistoryEntry>()
        for (i in 1..65) {
            val kwh = String.format(java.util.Locale.US, "%.2f", 200.0 - i)
            history = mergePowerHistoryEntries(
                existing = history,
                incoming = PowerHistoryEntry(kwh = kwh, fetchedAt = base + i * stepMs),
            )
        }
        assertEquals(60, POWER_HISTORY_MAX_ENTRIES)
        assertEquals(POWER_HISTORY_MAX_ENTRIES, history.size)
        assertEquals("194.00", history.first().kwh)
        assertEquals("135.00", history.last().kwh)
        assertTrue(history.zipWithNext().all { (a, b) -> a.fetchedAt < b.fetchedAt })
    }

    @Test
    fun `file store persists room and ac slots plus histories and recovers from corruption`() {
        val file = File(temp.newFolder(), "tangdaowan-power-history-v1.json")
        val store = FileTangdaowanMeterStore(file)
        val t0 = 1_800_000_000_000L
        val t1 = t0 + 10L * 60L * 60L * 1000L

        val initial = TangdaowanMeterState()
            .withInput(TangdaowanMeterKind.ROOM, "08号楼(8)", "302")
            .withInput(TangdaowanMeterKind.AC, "08号楼空调(48)", "303")
            .withReading(
                PowerSnapshot("08号楼(8)", "301", "40.00", t0),
            )
            .withReading(
                PowerSnapshot("08号楼(8)", "301", "36.50", t1),
            )
            .withReading(
                PowerSnapshot("08号楼空调(48)", "301", "22.10", t1),
            )

        store.save(initial)
        val reloaded = FileTangdaowanMeterStore(file).read()
        assertEquals("08号楼(8)", reloaded.roomInput.building)
        assertEquals("302", reloaded.roomInput.room)
        assertEquals("36.50", reloaded.roomSnapshot?.kwh)
        assertEquals("08号楼空调(48)", reloaded.acInput.building)
        assertEquals("303", reloaded.acInput.room)
        assertEquals("22.10", reloaded.acSnapshot?.kwh)
        assertEquals(2, reloaded.historyFor("08号楼(8)", "301").size)
        assertEquals(1, reloaded.historyFor("08号楼空调(48)", "301").size)

        file.writeText("{not-valid-json")
        val corrupted = FileTangdaowanMeterStore(file).read()
        assertNull(corrupted.roomSnapshot)
        assertNull(corrupted.acSnapshot)
        assertTrue(corrupted.series.isEmpty())
    }

    @Test
    fun `service isolates room and ac meters seeds legacy cache and clears history safely`() = runBlocking {
        val snapshotFile = File(temp.newFolder(), "power-reading-v1.json")
        val metersFile = File(temp.newFolder(), "tangdaowan-power-history-v1.json")
        val legacySnapshot = PowerSnapshot("08号楼(8)", "301", "55.00", 1_700_000_000_000L)
        PowerSnapshotStore(snapshotFile).save(legacySnapshot)

        val inputStore = FakePowerInputStore()
        var refreshCallbacks = 0
        var fetchCounter = 0
        val service = PowerService(
            repositoryProvider = {
                PowerReadingRepository(PowerSnapshotStore(snapshotFile)) { building, room ->
                    fetchCounter++
                    val kwh = if (isAcBuilding(building)) BigDecimal("18.40") else BigDecimal("51.20")
                    ElectricityResult.Success(
                        ElectricityReading(
                            building = building,
                            room = room,
                            systemNo = "sys-$fetchCounter",
                            kwh = kwh,
                        ),
                    )
                }
            },
            electricity = TangdaowanElectricityService(),
            input = inputStore,
            onSnapshotChanged = { refreshCallbacks++ },
            tangdaowanMetersProvider = { FileTangdaowanMeterStore(metersFile) },
        )

        // First load seeds from existing legacy power-reading-v1.json.
        val seeded = service.loadTangdaowanMeters()
        assertEquals("55.00", seeded.roomSnapshot?.kwh)
        assertEquals(1, seeded.historyFor("08号楼(8)", "301").size)

        // Querying ROOM >8h after legacy snapshot appends a 2nd history point.
        service.queryTangdaowan(TangdaowanMeterKind.ROOM, "08号楼(8)", "301")
        assertEquals(2, service.tangdaowanMeters.value.historyFor("08号楼(8)", "301").size)
        assertEquals("51.20", service.tangdaowanMeters.value.roomSnapshot?.kwh)

        // Querying AC keeps ROOM slot & history untouched.
        service.queryTangdaowan(TangdaowanMeterKind.AC, "08号楼空调(48)", "301")
        val afterAc = service.tangdaowanMeters.value
        assertEquals("51.20", afterAc.roomSnapshot?.kwh)
        assertEquals("18.40", afterAc.acSnapshot?.kwh)
        assertEquals(2, afterAc.historyFor("08号楼(8)", "301").size)
        assertEquals(1, afterAc.historyFor("08号楼空调(48)", "301").size)

        // Clearing ROOM history keeps ROOM input/snapshot and AC history intact.
        service.clearTangdaowanHistory("08号楼(8)", "301")
        val afterClearHistory = service.tangdaowanMeters.value
        assertTrue(afterClearHistory.historyFor("08号楼(8)", "301").isEmpty())
        assertEquals("08号楼(8)", afterClearHistory.roomInput.building)
        assertEquals("51.20", afterClearHistory.roomSnapshot?.kwh)
        assertEquals(1, afterClearHistory.historyFor("08号楼空调(48)", "301").size)
        assertFalse(afterClearHistory.roomInput.isEmpty)
        assertEquals(2, refreshCallbacks)
    }

    @Test
    fun `upgrade and widget refresh preserve the saved draft while recording the queried room`() = runBlocking {
        val files = temp.newFolder()
        val snapshotFile = files.resolve("power-reading-v1.json")
        val metersFile = files.resolve("tangdaowan-power-history-v1.json")
        val building = "08号楼(8)"
        PowerSnapshotStore(snapshotFile).save(PowerSnapshot(building, "301", "55.00", 1_700_000_000_000L))
        val legacy = FakePowerInputStore().apply { save(building, "302") }

        fun reopen() = fixtureService(snapshotFile, FileTangdaowanMeterStore(metersFile), legacy)

        val service = reopen()
        assertEquals("301", service.refreshCurrent()?.room)
        assertEquals("302", service.loadTangdaowanMeters().roomInput.room)
        assertEquals("301", service.loadTangdaowanMeters().roomSnapshot?.room)
        assertEquals(2, service.loadTangdaowanMeters().historyFor(building, "301").size)
        service.saveTangdaowanInput(TangdaowanMeterKind.ROOM, building, "303")
        service.refreshCurrent()
        assertEquals("303", reopen().loadTangdaowanMeters().roomInput.room)
        val wrongMeter = runCatching { service.queryTangdaowan(TangdaowanMeterKind.AC, building, "301") }
        assertTrue(wrongMeter.exceptionOrNull() is ElectricityException)
        assertNull(service.tangdaowanMeters.value.acSnapshot)
    }

    @Test
    fun `a history clear only takes effect after persistence and skips a previous widget read`() = runBlocking {
        val building = "08号楼(8)"
        val room = "301"
        val snapshotFile = temp.newFolder().resolve("power-reading-v1.json")
        PowerSnapshotStore(snapshotFile).save(PowerSnapshot(building, room, "55.00", 1_700_000_000_000L))
        val store = object : TangdaowanMeterStore {
            val persisted = InMemoryTangdaowanMeterStore()
            var rejectWrite = false
            override fun read(): TangdaowanMeterState = persisted.read()
            override fun save(state: TangdaowanMeterState) {
                if (rejectWrite) throw IOException("write rejected")
                persisted.save(state)
            }
        }
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        val service = fixtureService(snapshotFile, store) { selectedBuilding, selectedRoom ->
            refreshStarted.complete(Unit)
            releaseRefresh.await()
            syntheticReading(selectedBuilding, selectedRoom)
        }
        service.loadTangdaowanMeters()
        store.rejectWrite = true
        val failed = runCatching { service.clearTangdaowanHistory(building, room) }
        assertTrue(failed.exceptionOrNull() is IOException)
        assertEquals(1, store.read().historyFor(building, room).size)
        assertEquals(1, service.tangdaowanMeters.value.historyFor(building, room).size)

        store.rejectWrite = false
        val refresh = async { service.refreshCurrent() }
        refreshStarted.await()
        try {
            service.clearTangdaowanHistory(building, room)
        } finally {
            releaseRefresh.complete(Unit)
        }
        assertEquals("19.00", refresh.await()?.kwh)
        assertTrue(service.tangdaowanMeters.value.historyFor(building, room).isEmpty())
        assertTrue(store.read().historyFor(building, room).isEmpty())
        service.refreshCurrent()
        assertEquals(1, store.read().historyFor(building, room).size)
    }

    @Test
    fun `clearing one room history keeps an in flight sample for another room on the same meter`() = runBlocking {
        val building = "08号楼(8)"
        val snapshotFile = temp.newFolder().resolve("power-reading-v1.json")
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        var refreshing = false
        val service = fixtureService(snapshotFile, InMemoryTangdaowanMeterStore()) { selectedBuilding, selectedRoom ->
            if (refreshing) {
                refreshStarted.complete(Unit)
                releaseRefresh.await()
                ElectricityResult.Success(
                    ElectricityReading(selectedBuilding, selectedRoom, "fixture", BigDecimal("16.00")),
                )
            } else {
                syntheticReading(selectedBuilding, selectedRoom)
            }
        }
        service.queryTangdaowan(TangdaowanMeterKind.ROOM, building, "301")
        service.queryTangdaowan(TangdaowanMeterKind.ROOM, building, "302")
        refreshing = true
        val refresh = async { service.refreshCurrent() }
        refreshStarted.await()
        try {
            service.clearTangdaowanHistory(building, "301")
        } finally {
            releaseRefresh.complete(Unit)
        }
        assertEquals("16.00", refresh.await()?.kwh)
        val state = service.tangdaowanMeters.value
        assertTrue(state.historyFor(building, "301").isEmpty())
        assertEquals("16.00", state.historyFor(building, "302").single().kwh)
    }

    @Test
    fun `clearing one meter invalidates its pending refresh and preserves other meter and history`() = runBlocking {
        val building = "08号楼(8)"
        val acBuilding = "08号楼空调(48)"
        val room = "301"
        val files = temp.newFolder()
        val snapshotFile = files.resolve("power-reading-v1.json")
        val metersFile = files.resolve("tangdaowan-power-history-v1.json")
        val store = FileTangdaowanMeterStore(metersFile)
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        var pauseFetch = false
        val service = fixtureService(snapshotFile, store) { selectedBuilding, selectedRoom ->
            if (pauseFetch) {
                refreshStarted.complete(Unit)
                releaseRefresh.await()
            }
            syntheticReading(selectedBuilding, selectedRoom)
        }
        service.queryTangdaowan(TangdaowanMeterKind.AC, acBuilding, room)
        service.queryTangdaowan(TangdaowanMeterKind.ROOM, building, room)
        pauseFetch = true
        val refresh = async { runCatching { service.refreshCurrent() } }
        refreshStarted.await()
        try {
            service.clearTangdaowanSlot(TangdaowanMeterKind.ROOM)
        } finally {
            releaseRefresh.complete(Unit)
        }
        assertTrue(refresh.await().exceptionOrNull() is RefreshInvalidatedException)

        val reopened = fixtureService(snapshotFile, FileTangdaowanMeterStore(metersFile))
        val state = reopened.loadTangdaowanMeters()
        assertNull(reopened.cached())
        assertTrue(state.roomInput.isEmpty)
        assertNull(state.roomSnapshot)
        assertEquals(1, state.historyFor(building, room).size)
        assertEquals(acBuilding, state.acInput.building)
        assertEquals(acBuilding, state.acSnapshot?.building)
        assertEquals(1, state.historyFor(acBuilding, room).size)
    }

    @Test
    fun `delta and elapsed formatting helpers produce clean readable copy`() {
        assertEquals("-3.45 度", formatKwhDeltaShort("20.00", "16.55"))
        assertEquals("+50.00 度", formatKwhDeltaShort("10.00", "60.00"))
        assertEquals("无变化", formatKwhDeltaShort("10.00", "10.00"))
        assertNull(formatKwhDeltaShort("invalid", "10.00"))

        val t0 = 1_800_000_000_000L
        assertEquals(
            "较上次 -2.50 度 · 间隔 12 小时",
            formatDeltaSummary(
                PowerHistoryEntry("20.00", t0),
                PowerHistoryEntry("17.50", t0 + 12L * 3_600_000L),
            ),
        )
        assertEquals("45 分钟", formatElapsedCompact(45L * 60_000L))
        assertEquals("1 天 4 小时", formatElapsedCompact(28L * 3_600_000L))
        assertEquals("5 天", formatElapsedCompact(5L * 24L * 3_600_000L))
    }

    private class FakePowerInputStore : PowerInputStore {
        private val state = MutableStateFlow(PowerInput())
        override val input: Flow<PowerInput> = state
        override suspend fun save(building: String, room: String) {
            state.value = PowerInput(building, room)
        }
        override suspend fun clear() {
            state.value = PowerInput()
        }
    }

    private fun fixtureService(
        snapshotFile: File,
        store: TangdaowanMeterStore,
        legacy: PowerInputStore = FakePowerInputStore(),
        fetch: suspend (String, String) -> ElectricityResult = ::syntheticReading,
    ) = PowerService(
        repositoryProvider = { PowerReadingRepository(PowerSnapshotStore(snapshotFile), fetch = fetch) },
        electricity = TangdaowanElectricityService(),
        input = legacy,
        onSnapshotChanged = {},
        tangdaowanMetersProvider = { store },
    )

    private fun syntheticReading(building: String, room: String): ElectricityResult =
        ElectricityResult.Success(ElectricityReading(building, room, "fixture", BigDecimal("19.00")))
}
