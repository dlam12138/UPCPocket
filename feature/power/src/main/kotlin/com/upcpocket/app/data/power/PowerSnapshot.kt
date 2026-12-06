package com.upcpocket.app.data.power

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 宿舍剩余电量的“最后一次成功查询”快照（支持唐岛湾与古镇口西区本科生）。
 *
 * 只保存桌面组件和离线查看真正需要的最小信息：校区、楼号、房间号、剩余电量与成功时间；
 * 古镇口另保存学校公开的 `roomId` 以便桌面组件一键刷新。
 * 不保存原始 HTML、表单会话或任何个人账号；单位固定为“度”，由界面渲染，不写进数值。
 *
 * 校验：
 *  - 楼号/房间号非空且有长度上限；
 *  - 古镇口快照额外要求 `roomId` 非空且有长度上限；
 *  - 电量是有限十进制字符串，不接受 NaN/Infinity/科学计数法；
 *  - 时间必须为正。
 */
@Serializable
data class PowerSnapshot(
    val building: String,
    val room: String,
    val kwh: String,
    val fetchedAt: Long,
    val campus: PowerCampus = PowerCampus.TANGDAOWAN,
    val roomId: String = "",
    val collectTime: String = "",
) {
    fun matches(
        building: String,
        room: String,
        campus: PowerCampus = PowerCampus.TANGDAOWAN,
    ): Boolean = this.campus == campus &&
        this.building == building.trim() &&
        this.room == room.trim()

    fun matchesGuzhenkou(roomId: String): Boolean =
        this.campus == PowerCampus.GUZHENKOU &&
            this.roomId.isNotBlank() &&
            this.roomId == roomId.trim()

    companion object {
        const val MAX_TARGET_LENGTH = 64
        const val MAX_KWH_LENGTH = 32
        private val KWH = Regex("-?[0-9]{1,16}(?:\\.[0-9]{1,8})?")

        fun valid(
            building: String,
            room: String,
            kwh: String,
            fetchedAt: Long,
            campus: PowerCampus = PowerCampus.TANGDAOWAN,
            roomId: String = "",
        ): Boolean =
            building.isNotBlank() && building.length <= MAX_TARGET_LENGTH &&
                room.isNotBlank() && room.length <= MAX_TARGET_LENGTH &&
                kwh.length <= MAX_KWH_LENGTH && KWH.matches(kwh) &&
                fetchedAt > 0 &&
                (campus == PowerCampus.TANGDAOWAN || (roomId.isNotBlank() && roomId.length <= MAX_TARGET_LENGTH))
    }
}

/** 本机读取状态；缺文件与损坏/读取失败不能混成同一个空结果。 */
sealed interface PowerSnapshotCacheRead {
    data object NoFile : PowerSnapshotCacheRead
    data object ReadError : PowerSnapshotCacheRead
    data class Ready(val snapshot: PowerSnapshot) : PowerSnapshotCacheRead
}

/** 应用私有、不参与备份的快照文件。 */
class PowerSnapshotStore(file: File) {
    private val atomic = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): PowerSnapshotCacheRead {
        val text = try {
            atomic.openRead().use { input ->
                val bytes = input.readBytes()
                require(bytes.size <= 4096)
                bytes.toString(Charsets.UTF_8)
            }
        } catch (_: FileNotFoundException) {
            return if (hasAnyArtifact()) PowerSnapshotCacheRead.ReadError else PowerSnapshotCacheRead.NoFile
        } catch (_: Exception) {
            return PowerSnapshotCacheRead.ReadError
        }

        val snapshot = runCatching { json.decodeFromString<PowerSnapshot>(text) }.getOrNull()
            ?: return PowerSnapshotCacheRead.ReadError
        if (!PowerSnapshot.valid(
                building = snapshot.building,
                room = snapshot.room,
                kwh = snapshot.kwh,
                fetchedAt = snapshot.fetchedAt,
                campus = snapshot.campus,
                roomId = snapshot.roomId,
            )
        ) {
            return PowerSnapshotCacheRead.ReadError
        }
        return PowerSnapshotCacheRead.Ready(snapshot)
    }

    /** Compatibility reader for existing consumers that only accept a nullable snapshot. */
    fun load(): PowerSnapshot? = when (val read = read()) {
        PowerSnapshotCacheRead.NoFile,
        PowerSnapshotCacheRead.ReadError -> null
        is PowerSnapshotCacheRead.Ready -> read.snapshot
    }

    fun save(value: PowerSnapshot) {
        require(
            PowerSnapshot.valid(
                building = value.building,
                room = value.room,
                kwh = value.kwh,
                fetchedAt = value.fetchedAt,
                campus = value.campus,
                roomId = value.roomId,
            ),
        )
        val stream = atomic.startWrite()
        try {
            stream.write(json.encodeToString(value).toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (failure: Exception) {
            atomic.failWrite(stream)
            throw failure
        }
    }

    fun clear() = atomic.delete()

    internal fun clearVerified() {
        clear()
        if (hasAnyArtifact()) throw IOException("本机电量快照未能清除")
    }

    private fun hasAnyArtifact(): Boolean {
        val base = atomic.baseFile
        return base.exists() || File(base.path + ".bak").exists() || File(base.path + ".new").exists()
    }
}
