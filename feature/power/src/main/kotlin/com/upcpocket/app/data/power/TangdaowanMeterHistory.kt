package com.upcpocket.app.data.power

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val POWER_HISTORY_MAX_ENTRIES: Int = 60
const val POWER_HISTORY_REPLACE_WINDOW_MS: Long = 8L * 60L * 60L * 1000L
const val POWER_HISTORY_MAX_SERIES: Int = 20

/** 唐岛湾宿舍表计类型：寝室电量与空调电量在学校下拉列表中以“空调”字样区分。 */
enum class TangdaowanMeterKind(val label: String) {
    ROOM("寝室电量"),
    AC("空调电量"),
}

/** 学校楼号是否为唐岛湾空调表（如“08号楼空调(48)”）。 */
fun isAcBuilding(building: String): Boolean = building.contains("空调")

/** 根据楼号归类表计类型。 */
fun meterKindOf(building: String): TangdaowanMeterKind =
    if (isAcBuilding(building)) TangdaowanMeterKind.AC else TangdaowanMeterKind.ROOM

/** 按表计类型过滤学校返回的真实楼号列表。 */
fun filterBuildingsForMeter(
    buildings: List<String>,
    kind: TangdaowanMeterKind,
): List<String> = buildings.filter { meterKindOf(it) == kind }

/**
 * 去掉学校楼号末尾的编号括号（如 `08号楼(8)` -> `08号楼`），仅用于紧凑摘要展示；
 * 实际查询和持久化始终使用学校返回的完整楼号字符串。
 */
fun stripBuildingCodeSuffix(building: String): String =
    building.trim()
        .replace(Regex("[（(][^()（）]*[）)]\\s*$"), "")
        .trim()

private fun normalizedBaseBuilding(building: String): String =
    stripBuildingCodeSuffix(building)
        .replace("空调", "")
        .trim()

/**
 * 根据另一类表的楼号，在学校返回的真实楼号列表里查找配对楼号
 * （例如 `08号楼(8)` <-> `08号楼空调(48)`）。
 *
 * 找不到真实配对时（如 01–03 号楼、研究生楼无空调表）返回 null，不编造楼号。
 */
fun inferPairedBuilding(
    sourceBuilding: String,
    targetKind: TangdaowanMeterKind,
    allBuildings: List<String>,
): String? {
    val base = normalizedBaseBuilding(sourceBuilding)
    if (base.isBlank() || allBuildings.isEmpty()) return null
    val candidates = allBuildings.filter { meterKindOf(it) == targetKind }
    return candidates.firstOrNull { normalizedBaseBuilding(it) == base }
}

/** 单个唐岛湾表计槽位的本机输入（楼号＋房间号，不含学号或个人凭据）。 */
@Serializable
data class TangdaowanMeterInput(
    val building: String = "",
    val room: String = "",
) {
    val isEmpty: Boolean get() = building.isBlank() && room.isBlank()
}

/** 单次成功查询的剩余电量采样点。 */
@Serializable
data class PowerHistoryEntry(
    val kwh: String,
    val fetchedAt: Long,
)

/** 单个（楼号＋房间号）目标的最近查询历史（按时间升序，最多保留 60 条）。 */
@Serializable
data class PowerHistorySeries(
    val building: String,
    val room: String,
    val entries: List<PowerHistoryEntry> = emptyList(),
) {
    fun matches(building: String, room: String): Boolean =
        this.building == building.trim() && this.room == room.trim()
}

/**
 * 合并一条新的成功电量记录到目标历史中：
 *  - 若最新记录存在，且新记录在 8 小时内（`0 <= new - latest < 8h`），原地替换最新记录；
 *  - 否则追加为新记录，并最多保留最近 60 条（按时间升序）。
 */
fun mergePowerHistoryEntries(
    existing: List<PowerHistoryEntry>,
    incoming: PowerHistoryEntry,
    replaceWindowMs: Long = POWER_HISTORY_REPLACE_WINDOW_MS,
    maxEntries: Int = POWER_HISTORY_MAX_ENTRIES,
): List<PowerHistoryEntry> {
    val sorted = existing
        .filter { isValidHistoryEntry(it) }
        .sortedBy { it.fetchedAt }
    if (sorted.isEmpty()) return listOf(incoming)
    val latest = sorted.last()
    val elapsed = incoming.fetchedAt - latest.fetchedAt
    val merged = when {
        elapsed in 0L until replaceWindowMs -> sorted.dropLast(1) + incoming
        elapsed >= replaceWindowMs -> sorted + incoming
        else -> {
            // 系统时钟回拨：按时间排序并替换同时间戳点，保持 X 轴单调递增。
            (sorted.filterNot { it.fetchedAt == incoming.fetchedAt } + incoming)
                .sortedBy { it.fetchedAt }
        }
    }
    return merged.takeLast(maxEntries.coerceAtLeast(1))
}

internal fun isValidHistoryEntry(entry: PowerHistoryEntry): Boolean =
    PowerSnapshot.valid(
        building = "b",
        room = "r",
        kwh = entry.kwh,
        fetchedAt = entry.fetchedAt,
    )

/**
 * 唐岛湾双表（房间电 / 空调电）与本地查询历史状态。
 *
 * 与 `power-reading-v1.json` 互相独立：保留桌面组件与首页单快照兼容面，
 * 房间电与空调电各自保存草稿和最新读数，每个查询目标保留最多 60 条历史。
 */
@Serializable
data class TangdaowanMeterState(
    val roomInput: TangdaowanMeterInput = TangdaowanMeterInput(),
    val acInput: TangdaowanMeterInput = TangdaowanMeterInput(),
    val roomSnapshot: PowerSnapshot? = null,
    val acSnapshot: PowerSnapshot? = null,
    val series: List<PowerHistorySeries> = emptyList(),
    val legacyImported: Boolean = false,
) {
    fun inputFor(kind: TangdaowanMeterKind): TangdaowanMeterInput = when (kind) {
        TangdaowanMeterKind.ROOM -> roomInput
        TangdaowanMeterKind.AC -> acInput
    }

    fun snapshotFor(kind: TangdaowanMeterKind): PowerSnapshot? = when (kind) {
        TangdaowanMeterKind.ROOM -> roomSnapshot
        TangdaowanMeterKind.AC -> acSnapshot
    }

    fun historyFor(building: String, room: String): List<PowerHistoryEntry> {
        val targetBuilding = building.trim()
        val targetRoom = room.trim()
        if (targetBuilding.isBlank() || targetRoom.isBlank()) return emptyList()
        return series.firstOrNull { it.matches(targetBuilding, targetRoom) }?.entries.orEmpty()
    }

    fun withInput(kind: TangdaowanMeterKind, building: String, room: String): TangdaowanMeterState {
        val updated = TangdaowanMeterInput(building = building.trim(), room = room.trim())
        return when (kind) {
            TangdaowanMeterKind.ROOM -> copy(roomInput = updated)
            TangdaowanMeterKind.AC -> copy(acInput = updated)
        }
    }

    fun withReading(
        snapshot: PowerSnapshot,
        recordHistory: Boolean = true,
    ): TangdaowanMeterState {
        if (snapshot.campus != PowerCampus.TANGDAOWAN) return this
        val targetBuilding = snapshot.building.trim()
        val targetRoom = snapshot.room.trim()
        if (!PowerSnapshot.valid(targetBuilding, targetRoom, snapshot.kwh, snapshot.fetchedAt)) {
            return this
        }
        val normalizedSnapshot = snapshot.copy(building = targetBuilding, room = targetRoom)
        val updatedSeries = if (recordHistory) {
            val incoming = PowerHistoryEntry(kwh = normalizedSnapshot.kwh, fetchedAt = normalizedSnapshot.fetchedAt)
            val entries = mergePowerHistoryEntries(historyFor(targetBuilding, targetRoom), incoming)
            (series.filterNot { it.matches(targetBuilding, targetRoom) } +
                PowerHistorySeries(building = targetBuilding, room = targetRoom, entries = entries))
                .takeLast(POWER_HISTORY_MAX_SERIES)
        } else {
            series
        }
        val kind = meterKindOf(targetBuilding)
        return when (kind) {
            TangdaowanMeterKind.ROOM -> copy(roomSnapshot = normalizedSnapshot, series = updatedSeries)
            TangdaowanMeterKind.AC -> copy(acSnapshot = normalizedSnapshot, series = updatedSeries)
        }
    }

    fun withoutHistory(building: String, room: String): TangdaowanMeterState {
        val targetBuilding = building.trim()
        val targetRoom = room.trim()
        if (targetBuilding.isBlank() || targetRoom.isBlank()) return this
        return copy(series = series.filterNot { it.matches(targetBuilding, targetRoom) })
    }

    fun withoutSlot(kind: TangdaowanMeterKind): TangdaowanMeterState = when (kind) {
        TangdaowanMeterKind.ROOM -> copy(roomInput = TangdaowanMeterInput(), roomSnapshot = null)
        TangdaowanMeterKind.AC -> copy(acInput = TangdaowanMeterInput(), acSnapshot = null)
    }

    fun sanitized(): TangdaowanMeterState {
        fun sanitizeInput(kind: TangdaowanMeterKind, value: TangdaowanMeterInput): TangdaowanMeterInput {
            val b = value.building.trim().take(PowerSnapshot.MAX_TARGET_LENGTH)
            val r = value.room.trim().take(PowerSnapshot.MAX_TARGET_LENGTH)
            if (b.isNotEmpty() && meterKindOf(b) != kind) return TangdaowanMeterInput()
            return TangdaowanMeterInput(building = b, room = r)
        }

        fun sanitizeSnapshot(kind: TangdaowanMeterKind, value: PowerSnapshot?): PowerSnapshot? = value?.takeIf {
            it.campus == PowerCampus.TANGDAOWAN &&
                meterKindOf(it.building) == kind &&
                PowerSnapshot.valid(it.building, it.room, it.kwh, it.fetchedAt)
        }

        val cleanSeries = series.mapNotNull { item ->
            val b = item.building.trim()
            val r = item.room.trim()
            if (b.isBlank() || b.length > PowerSnapshot.MAX_TARGET_LENGTH ||
                r.isBlank() || r.length > PowerSnapshot.MAX_TARGET_LENGTH
            ) {
                return@mapNotNull null
            }
            val cleanEntries = item.entries
                .filter { isValidHistoryEntry(it) }
                .sortedBy { it.fetchedAt }
                .takeLast(POWER_HISTORY_MAX_ENTRIES)
            if (cleanEntries.isEmpty()) null else PowerHistorySeries(b, r, cleanEntries)
        }.takeLast(POWER_HISTORY_MAX_SERIES)

        return TangdaowanMeterState(
            roomInput = sanitizeInput(TangdaowanMeterKind.ROOM, roomInput),
            acInput = sanitizeInput(TangdaowanMeterKind.AC, acInput),
            roomSnapshot = sanitizeSnapshot(TangdaowanMeterKind.ROOM, roomSnapshot),
            acSnapshot = sanitizeSnapshot(TangdaowanMeterKind.AC, acSnapshot),
            series = cleanSeries,
            legacyImported = legacyImported,
        )
    }
}

/** 唐岛湾双表与本地历史存储边界。 */
interface TangdaowanMeterStore {
    fun read(): TangdaowanMeterState
    fun save(state: TangdaowanMeterState)
}

/** 内存实现：供单元测试与未注入文件存储的场景使用。 */
class InMemoryTangdaowanMeterStore(
    initial: TangdaowanMeterState = TangdaowanMeterState(),
) : TangdaowanMeterStore {
    @Volatile
    private var state: TangdaowanMeterState = initial.sanitized()

    override fun read(): TangdaowanMeterState = state

    override fun save(state: TangdaowanMeterState) {
        this.state = state.sanitized()
    }
}

/** 应用私有、不参与备份的唐岛湾双表与历史文件存储。 */
class FileTangdaowanMeterStore(private val file: File) : TangdaowanMeterStore {
    private val atomic = AtomicFile(file)
    private val pending = File(file.path + ".new")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun read(): TangdaowanMeterState {
        val text = try {
            atomic.openRead().use { input ->
                val bytes = input.readBytes()
                require(bytes.size <= MAX_FILE_BYTES)
                bytes.toString(Charsets.UTF_8)
            }
        } catch (_: FileNotFoundException) {
            return TangdaowanMeterState()
        } catch (_: Exception) {
            return TangdaowanMeterState()
        }
        return runCatching { json.decodeFromString<TangdaowanMeterState>(text).sanitized() }
            .getOrDefault(TangdaowanMeterState())
    }

    override fun save(state: TangdaowanMeterState) {
        val clean = state.sanitized()
        val payload = json.encodeToString(clean).toByteArray(Charsets.UTF_8)
        require(payload.size <= MAX_FILE_BYTES)
        try {
            file.absoluteFile.parentFile?.let { Files.createDirectories(it.toPath()) }
            pending.outputStream().use { stream ->
                stream.write(payload)
                stream.fd.sync()
            }
            Files.move(
                pending.toPath(),
                file.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            pending.delete()
        }
    }

    companion object {
        private const val MAX_FILE_BYTES = 131_072
    }
}
