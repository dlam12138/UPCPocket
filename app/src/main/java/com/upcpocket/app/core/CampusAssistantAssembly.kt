package com.upcpocket.app.core

import android.content.Context
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.campusassistant.*
import com.upcpocket.app.card.*
import com.upcpocket.app.classroom.ClassroomCapabilities
import com.upcpocket.app.data.classroom.*
import com.upcpocket.app.data.chaoxing.ChaoxingSeatKind
import com.upcpocket.app.data.chaoxing.ChaoxingSessionExpiredException
import com.upcpocket.app.data.library.LibrarySessionExpiredException
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.TangdaowanMeterKind
import com.upcpocket.app.data.power.meterKindOf
import com.upcpocket.app.timetable.*
import com.upcpocket.app.directory.*
import com.upcpocket.app.library.*
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.runtime.ActivePlugins
import com.upcpocket.app.power.*
import java.net.URI
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.*
import kotlinx.coroutines.flow.first
import com.upcpocket.app.data.prefs.UiPrefsStore
import com.upcpocket.app.data.prefs.PreferredCampus

/** Host-only bridges: capabilities are resolved from the final active plugin set on every call. */
internal class CampusAssistantAssembly(
    context: Context,
    private val account: SchoolAccountReferenceReader,
    private val active: () -> ActivePlugins,
) {
    private val preferences = UiPrefsStore(context)
    private suspend fun preferredCampus() = preferences.preferredCampusFlow().first()
    val meterDirectory: CampusMeterDirectory = object : CampusMeterDirectory {
        private fun reader() = active().capability(PowerCapabilities.dormMeter)
            ?: throw IllegalStateException("Power capability unavailable")

        override suspend fun tangdaowanBuildings(kind: String): List<CampusMeterOption> {
            val meterKind = TangdaowanMeterKind.entries.firstOrNull { it.name == kind }
                ?: throw IllegalArgumentException("Invalid meter kind")
            return reader().tangdaowanBuildings(meterKind).map { CampusMeterOption(it, it) }
        }

        override suspend fun buildings(): List<CampusMeterOption> =
            reader().guzhenkouBuildings().map { CampusMeterOption(it.id, it.name) }

        override suspend fun floors(buildingId: String): List<CampusMeterOption> =
            reader().guzhenkouFloors(buildingId).map { CampusMeterOption(it.value, it.name) }

        override suspend fun rooms(buildingId: String, floor: String): List<CampusMeterOption> =
            reader().guzhenkouRooms(buildingId, floor).map { CampusMeterOption(it.id, it.name) }
    }
    val libraryDirectory: CampusLibraryDirectory = object : CampusLibraryDirectory {
        override suspend fun libraries(): List<String> {
            val reader = active().capability(LibraryCapabilities.query)
                ?: throw IllegalStateException("Library capability unavailable")
            val buildings = reader.filters().buildings.map { it.name.trim() }.filter { it.isNotEmpty() }
            return (listOf("古镇口东区", "求是") + buildings).distinct()
        }
    }
    private data class MeterState(val selection: CampusMeterSelection?, val revision: Long, val auto: Boolean)
    @Volatile private var meterState = MeterState(null, 0, true)
    @Synchronized fun confirmMeter(selection: CampusMeterSelection) {
        val valid = selection.takeIf {
            it.campus in setOf("TDW", "GZK") && it.building.isNotBlank() && it.room.isNotBlank() &&
                it.building.length <= 64 && it.room.length <= 64 &&
                (it.campus != "TDW" || (it.meterKind in setOf("ROOM", "AC") && meterKindOf(it.building.trim()).name == it.meterKind)) &&
                (it.campus != "GZK" || listOf(it.roomId, it.buildingId, it.floor).all { field -> field.isNotBlank() && field.length <= 64 })
        }
        meterState = MeterState(valid, meterState.revision + 1, false)
    }
    @Synchronized fun clearMeter() { meterState = MeterState(null, meterState.revision + 1, false) }
    @Synchronized fun resetMeter() { meterState = MeterState(null, meterState.revision + 1, true) }
    private fun selection(meter: DormMeter): CampusMeterSelection = when (meter) {
        is DormMeter.Tangdaowan -> CampusMeterSelection("TDW", meter.building, meter.room, "", meterKind = meter.kind.name)
        is DormMeter.Guzhenkou -> CampusMeterSelection("GZK", meter.building, meter.room, meter.roomId, meter.buildingId, meter.floor)
    }

    private data class Proof(val reference: Any?, val meter: CampusMeterSelection?, val access: ToolAccess, val revision: Long = 0)
    private val guard = object : AccessGuard {
        override suspend fun capture(definition: ToolDefinition, arguments: JsonObject): AccessDecision {
            return when (definition.access) {
                ToolAccess.PUBLIC -> AccessDecision.Allowed(Proof(null, null, ToolAccess.PUBLIC))
                ToolAccess.CURRENT_ACCOUNT -> {
                    val ref = account.accountReference.value
                    if (account.state.value.blocksPersonalSessions || ref == null)
                        AccessDecision.Denied(ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.OPEN_SCHOOL_ACCOUNT))
                    else AccessDecision.Allowed(Proof(ref, null, ToolAccess.CURRENT_ACCOUNT))
                }
                ToolAccess.CONFIRMED_METER -> {
                    val state = meterState
                    if (state.auto) {
                        val kind = arguments["meterKind"]?.jsonPrimitive?.content?.let(TangdaowanMeterKind::valueOf)
                        val saved = active().capability(PowerCapabilities.dormMeter)?.savedDefaultMeter(kind)?.let(::selection)
                        if (meterState != state) return AccessDecision.Denied(ToolResult.Unavailable(ToolError.CONTEXT_CHANGED))
                        return if (saved == null) AccessDecision.Denied(ToolResult.NeedInput(setOf(InputField.METER)))
                        else AccessDecision.Allowed(Proof(null, saved, ToolAccess.CONFIRMED_METER, state.revision))
                    }
                    val meter = state.selection
                    if (meter == null) AccessDecision.Denied(ToolResult.NeedInput(setOf(InputField.METER)))
                    else AccessDecision.Allowed(Proof(null, meter, ToolAccess.CONFIRMED_METER, state.revision))
                }
            }
        }
        override suspend fun isCurrent(proof: Any): Boolean {
            val p = proof as? Proof ?: return false
            return when (p.access) {
                ToolAccess.PUBLIC -> true
                ToolAccess.CURRENT_ACCOUNT -> !account.state.value.blocksPersonalSessions && account.accountReference.value == p.reference
                ToolAccess.CONFIRMED_METER -> {
                    val state = meterState
                    if (state.revision != p.revision) false
                    else if (!state.auto) state.selection == p.meter
                    else {
                        val kind = p.meter?.takeIf { it.campus == "TDW" }?.meterKind?.let(TangdaowanMeterKind::valueOf)
                        val saved = active().capability(PowerCapabilities.dormMeter)?.savedDefaultMeter(kind)?.let(::selection)
                        meterState == state && saved == p.meter
                    }
                }
            }
        }
    }

    private fun schema(properties: JsonObject = buildJsonObject {}, required: List<String> = emptyList()) = buildJsonObject {
        put("type", "object"); put("properties", properties); put("additionalProperties", false)
        put("required", JsonArray(required.map(::JsonPrimitive)))
    }
    private fun stringField(max: Int = 100) = buildJsonObject { put("type", "string"); put("minLength", 1); put("maxLength", max) }
    private fun source(id: String, link: String?, coverage: String, fetched: Instant? = null, state: CacheState = CacheState.LIVE) =
        ToolSource(id, link?.let(URI::create), coverage, Instant.now(), fetched, null, null, state)
    private fun definition(id: String, schema: JsonObject, access: ToolAccess, network: ToolNetworkScope,
        required: Map<String, InputField> = emptyMap()) = ToolDefinition(id, schema, access, network, if (id == "timetable.day") 15_000 else 8000, required)
    private fun item(definition: ToolDefinition, block: suspend (JsonObject) -> ToolResult<JsonObject>) = object : ReadOnlyTool {
        override val definition = definition
        override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> = try { block(arguments) } catch (failure: LibraryQueryAuthException) {
            when (failure.reason) {
                LibraryQueryAuthFailure.ACCOUNT_REQUIRED -> ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.OPEN_SCHOOL_ACCOUNT)
                LibraryQueryAuthFailure.INTERACTION_REQUIRED -> {
                    val name = arguments["library"]?.jsonPrimitive?.content.orEmpty()
                    val chaoxing = definition.id == "library.availability" && (name.contains("古镇口") || name.contains("求是") || (name.isBlank() && preferredCampus() == PreferredCampus.GUZHENKOU))
                    ToolResult.Unavailable(ToolError.INTERACTION_REQUIRED, recovery = if (chaoxing) RecoveryAction.SIGN_IN_CHAOXING else RecoveryAction.SIGN_IN_LIBSEAT)
                }
                LibraryQueryAuthFailure.UNAVAILABLE -> ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE)
            }
        }
    }
    private fun meter(selection: CampusMeterSelection): DormMeter = if (selection.campus == "TDW")
        DormMeter.Tangdaowan(selection.building.trim(), selection.room.trim(), TangdaowanMeterKind.valueOf(selection.meterKind))
    else DormMeter.Guzhenkou(selection.building.trim(), selection.room.trim(), selection.roomId.trim(), selection.buildingId.trim(), selection.floor.trim())
    private fun powerValue(snapshot: PowerSnapshot, state: CacheState): ToolResult.Value<JsonObject> {
        val measured = runCatching { LocalDateTime.parse(snapshot.collectTime, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            .atZone(ZoneId.of("Asia/Shanghai")).toInstant() }.getOrNull()
        val src = source("学校宿舍电量", null, "所选宿舍；抄表时间以学校返回为准", Instant.ofEpochMilli(snapshot.fetchedAt), state)
            .copy(measuredAt = measured?.let(SourceTime::At))
        return ToolResult.Value(buildJsonObject {
            put("所选宿舍", "${snapshot.building} ${snapshot.room}"); put("表计", if (snapshot.campus.name == "TANGDAOWAN") if (meterKindOf(snapshot.building).name == "AC") "空调电量" else "寝室电量" else "古镇口电表"); put("剩余电量", snapshot.kwh + " 度")
            put("抄表时间", snapshot.collectTime.ifBlank { "来源未提供" })
        }, src)
    }
    private fun cardValue(result: CurrentCardBalanceResult.Balance): ToolResult.Value<JsonObject> = ToolResult.Value(buildJsonObject {
        fun money(cents: Long) = "${java.math.BigDecimal.valueOf(cents, 2).toPlainString()} 元"
        put("余额", money(result.balanceCents + result.transitionCents))
        if (result.transitionCents != 0L) { put("卡内余额", money(result.balanceCents)); put("过渡余额", money(result.transitionCents)) }
    }, source("校园卡", null, "当前账号本人", Instant.ofEpochMilli(result.fetchedAt), if (result.stale) CacheState.STALE else CacheState.LIVE),
        if (result.stale) ToolError.CAMPUS_NETWORK_REQUIRED else null)
    val registry: ToolRegistry = ToolRegistry(listOf(
        AcademicCalendarReader(context), LaundryGuideReader(),
        item(definition("directory.search", schema(buildJsonObject { put("office", stringField()) }, listOf("office")), ToolAccess.PUBLIC,
            ToolNetworkScope.OFFLINE_LOCAL, mapOf("office" to InputField.OFFICE))) { args ->
            val reader = active().capability(DirectoryCapabilities.publicReader)
                ?: return@item ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val entries = reader.search(args.getValue("office").jsonPrimitive.content, null)
            val faculty = reader.searchFaculty(args.getValue("office").jsonPrimitive.content)
            val src = source("学校公开通讯录", "https://www.upc.edu.cn/", "公开办公信息", state = CacheState.VERSIONED_ASSET)
            if (entries.isEmpty() && faculty.isEmpty()) ToolResult.Empty(src) else ToolResult.Value(buildJsonObject {
                put("单位", buildJsonArray { entries.take(50).forEach { e -> add(buildJsonObject {
                    put("名称", e.unit); put("办公室", e.office.orEmpty()); put("地点", e.address)
                    put("办公电话", e.phones.joinToString("、")); put("核对日期", e.checkedOn)
                    put("来源", e.sources.joinToString("、"))
                }) } })
                put("教师", buildJsonArray { faculty.take(50).forEach { f -> add(buildJsonObject {
                    put("姓名", f.name); put("学院", f.college); put("部门", f.department.orEmpty())
                    put("职称", f.title.orEmpty()); put("官方主页", f.officialProfileUrl.orEmpty())
                    put("来源", f.source.orEmpty()); put("核对日期", f.checkedOn)
                }) } })
            }, src)
        },
        item(definition("classroom.free", schema(buildJsonObject {
            put("campus", buildJsonObject { put("type", "string"); put("enum", JsonArray(listOf(JsonPrimitive("TDW"), JsonPrimitive("GZK")))) })
            put("date", buildJsonObject { put("type", "string"); put("format", "date") })
            put("building", stringField(40))
            put("periods", buildJsonObject { put("type", "array"); put("minItems", 1); put("maxItems", 13); put("items", buildJsonObject { put("type", "integer"); put("minimum", 1); put("maximum", 13) }) })
        }, listOf("periods")), ToolAccess.PUBLIC, ToolNetworkScope.PUBLIC_INTERNET,
            mapOf("periods" to InputField.PERIOD))) { args ->
            val reader = active().capability(ClassroomCapabilities.free) ?: return@item ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val date = args["date"]?.jsonPrimitive?.content?.let(LocalDate::parse) ?: LocalDate.now(ZoneId.of("Asia/Shanghai"))
            val today = LocalDate.now(ZoneId.of("Asia/Shanghai"))
            val periods = args.getValue("periods").jsonArray.map { it.jsonPrimitive.int }.sorted()
            if (date < today.minusDays(1) || date > today.plusDays(30) || periods.distinct() != periods || periods.zipWithNext().any { (a,b) -> b != a + 1 })
                return@item ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
            val building = args["building"]?.jsonPrimitive?.content.orEmpty()
            val inferred = when {
                building.contains("卓越", ignoreCase = true) -> "GZK"
                listOf("南教", "东环", "东廊", "西环", "讲堂", "工科", "基础", "逸夫").any { building.contains(it) } -> "TDW"
                else -> null
            }
            val campusCode = args["campus"]?.jsonPrimitive?.content ?: inferred ?: when (preferredCampus()) {
                PreferredCampus.TANGDAOWAN -> "TDW"
                PreferredCampus.GUZHENKOU -> "GZK"
                PreferredCampus.ALL -> return@item ToolResult.NeedInput(setOf(InputField.CAMPUS))
            }
            val campus = if (campusCode == "TDW") FreeClassroomCampus.TANGDAOWAN else FreeClassroomCampus.GUZHENKOU
            val result = reader.query(FreeClassroomQuery(campus, date, periods = periods.toSet()))
            val src = source("教务空闲教室", "https://app.upc.edu.cn/freeclass/", "教务排课显示空闲，不代表现场人数", result.fetchedAt)
            val rooms = result.availableRooms.filter { classroomBuildingMatches(it, args["building"]?.jsonPrimitive?.content) }
            if (rooms.isEmpty()) ToolResult.Empty(src) else ToolResult.Value(buildJsonObject {
                put("楼栋", buildJsonArray { rooms.take(100).groupBy { it.building }.forEach { (building, rooms) -> add(buildJsonObject {
                    put("名称", building); put("教室", buildJsonArray { rooms.forEach { add(it.name) } })
                }) } })
            }, src)
        },
        item(definition("timetable.day", schema(buildJsonObject {
            put("date", buildJsonObject { put("type", "string"); put("format", "date") })
        }), ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.PUBLIC_INTERNET)) { args ->
            val reader = active().capability(TimetableCapabilities.day) ?: return@item ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val date = args["date"]?.jsonPrimitive?.content?.let(LocalDate::parse) ?: LocalDate.now(ZoneId.of("Asia/Shanghai"))
            when (val day = reader.queryDay(date)) {
                TimetableDayResult.NotSynced -> ToolResult.Unavailable(ToolError.NOT_SYNCED, recovery = RecoveryAction.OPEN_TIMETABLE)
                TimetableDayResult.ReadError -> ToolResult.Unavailable(ToolError.RESPONSE_INVALID, recovery = RecoveryAction.OPEN_TIMETABLE)
                TimetableDayResult.AccountChanged -> ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
                TimetableDayResult.OutOfTerm -> ToolResult.Empty(source("教务课表", null, "该日期不在学期内"))
                is TimetableDayResult.Unavailable -> when (day.reason) {
                    TimetableDayFailure.INTERACTION_REQUIRED -> ToolResult.Unavailable(ToolError.INTERACTION_REQUIRED, recovery = RecoveryAction.OPEN_TIMETABLE)
                    TimetableDayFailure.AUTH_REQUIRED -> ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.OPEN_SCHOOL_ACCOUNT)
                    TimetableDayFailure.NETWORK_UNAVAILABLE -> ToolResult.Unavailable(ToolError.OFFLINE, recovery = RecoveryAction.OPEN_TIMETABLE)
                    TimetableDayFailure.OTHER -> ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE, recovery = RecoveryAction.OPEN_TIMETABLE)
                }
                is TimetableDayResult.Ready -> {
                    val src = source("教务课表", null, if (day.cacheSaved) "当前账号的完整周课表" else "实时结果未能保存，首页和组件未同步", Instant.ofEpochMilli(day.fetchedAtEpochMillis), if (day.freshness == TimetableDayFreshness.LIVE) CacheState.LIVE else CacheState.STALE)
                    val degraded = when (day.degradedBy) { TimetableDayFailure.INTERACTION_REQUIRED -> ToolError.INTERACTION_REQUIRED; TimetableDayFailure.AUTH_REQUIRED -> ToolError.AUTH_REQUIRED; TimetableDayFailure.NETWORK_UNAVAILABLE -> ToolError.OFFLINE; TimetableDayFailure.OTHER -> ToolError.UPSTREAM_UNAVAILABLE; null -> null }
                    ToolResult.Value(buildJsonObject {
                        put("日期", date.toString()); put("课程", buildJsonArray { day.meetings.forEach { meeting -> add(buildJsonObject {
                            put("课程名称", meeting.courseName); put("地点", meeting.location.orEmpty()); put("开始节", meeting.startPeriod)
                            put("结束节", meeting.endPeriod); put("教师", meeting.teacher.orEmpty())
                        }) } })
                    }, src, degraded)
                }
            }
        },
        object : ReadOnlyTool {
            override val definition = definition("card.balance", schema(), ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE)
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> {
            val reader = active().capability(CardCapabilities.currentBalanceReader) ?: return ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            return when (val result = reader.read()) {
                CurrentCardBalanceResult.VerificationRequired -> ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.OPEN_SCHOOL_ACCOUNT)
                is CurrentCardBalanceResult.Balance -> cardValue(result)
            }
            }
            override suspend fun cachedRead(arguments: JsonObject): ToolResult.Value<JsonObject>? =
                active().capability(CardCapabilities.currentBalanceReader)?.cachedRead()?.let(::cardValue)
        },
        object : ReadOnlyTool {
            override val definition = definition("power.dorm", schema(buildJsonObject { put("meterKind", buildJsonObject { put("type", "string"); put("enum", JsonArray(listOf(JsonPrimitive("ROOM"), JsonPrimitive("AC")))) }) }), ToolAccess.CONFIRMED_METER, ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE)
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> = ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
            override suspend fun executeWithProof(arguments: JsonObject, proof: Any): ToolResult<JsonObject> {
                val reader = active().capability(PowerCapabilities.dormMeter) ?: return ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
                val chosen = (proof as? Proof)?.meter ?: return ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
                if (!guard.isCurrent(proof)) return ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
                return when (val result = reader.read(meter(chosen))) {
                    is DormMeterResult.Reading -> powerValue(result.snapshot, CacheState.LIVE)
                    is DormMeterResult.Ambiguous -> ToolResult.NeedInput(setOf(InputField.METER))
                }
            }
            override suspend fun cachedReadWithProof(arguments: JsonObject, proof: Any): ToolResult.Value<JsonObject>? {
                val reader = active().capability(PowerCapabilities.dormMeter) ?: return null
                val chosen = (proof as? Proof)?.meter ?: return null
                if (!guard.isCurrent(proof)) return null
                return reader.cachedRead(meter(chosen))
                    ?.takeIf { it.fetchedAt <= System.currentTimeMillis() }
                    ?.let { powerValue(it, CacheState.CACHED) }
            }
        },
        item(definition("library.availability", schema(buildJsonObject {
            put("library", stringField()); put("date", buildJsonObject { put("type", "string"); put("format", "date") })
        }), ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE)) { args ->
            val reader = active().capability(LibraryCapabilities.query) ?: return@item ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val library = args["library"]?.jsonPrimitive?.content?.trim() ?: when (preferredCampus()) {
                PreferredCampus.GUZHENKOU -> "古镇口东区"
                PreferredCampus.TANGDAOWAN -> ""
                PreferredCampus.ALL -> return@item ToolResult.NeedInput(setOf(InputField.LIBRARY))
            }
            val date = args["date"]?.jsonPrimitive?.content?.let(LocalDate::parse) ?: LocalDate.now(ZoneId.of("Asia/Shanghai"))
            val today = LocalDate.now(ZoneId.of("Asia/Shanghai"))
            if (date < today || date > today.plusDays(7)) return@item ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
            val kind = when (library) {
                "古镇口东区", "古镇口东区图书馆", "古镇口东区馆" -> ChaoxingSeatKind.SEAT
                "求是", "求是馆", "求是图书馆" -> ChaoxingSeatKind.SEATENGINE
                else -> null
            }
            if (kind != null) {
                val page = try { reader.chaoxingRooms(kind, date.toString()) } catch (_: ChaoxingSessionExpiredException) {
                    return@item ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.SIGN_IN_CHAOXING)
                }
                val src = source("超星图书馆座位", kind.officialUrl, "$library；学校房间时段和统计", Instant.now())
                if (page.rooms.isEmpty()) ToolResult.Empty(src) else ToolResult.Value(buildJsonObject {
                    put("房间", buildJsonArray { page.rooms.forEach { room -> add(buildJsonObject {
                        put("名称", room.name); put("楼层", room.floor); put("容量", room.capacity)
                        put("已用", room.usedCount?.toString() ?: "来源未提供")
                        put("开放时段", "%02d:%02d–%02d:%02d".format(room.startMinute / 60, room.startMinute % 60, room.endMinute / 60, room.endMinute % 60))
                    }) } }); put("页数", page.totalPage)
                }, src)
            } else {
                val available = try { reader.libseatAvailability(library.ifBlank { null }, date.toString()) } catch (_: LibrarySessionExpiredException) {
                    return@item ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.SIGN_IN_LIBSEAT)
                }
                if (available == null) return@item ToolResult.NeedInput(setOf(InputField.LIBRARY, InputField.DATE))
                val rooms = available.rooms
                val src = source("唐岛湾图书馆座位", "https://libseat.upc.edu.cn/", "${available.library}；座位统计以学校返回为准", Instant.now())
                if (rooms.isEmpty()) ToolResult.Empty(src) else ToolResult.Value(buildJsonObject {
                    put("房间", buildJsonArray { rooms.forEach { room -> add(buildJsonObject {
                        put("名称", room.name); put("楼层", room.floorLabel); put("统计", room.remainingLabel)
                    }) } })
                }, src)
            }
        },
        item(definition("library.my_reservations", schema(), ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE)) {
            val reader = active().capability(LibraryCapabilities.query) ?: return@item ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val rows = try { reader.myReservations() } catch (_: LibrarySessionExpiredException) {
                return@item ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.SIGN_IN_LIBSEAT)
            }
            val src = source("图书馆座位", "https://libseat.upc.edu.cn/", "当前账号本人", Instant.now())
            if (rows.isEmpty()) ToolResult.Empty(src) else ToolResult.Value(buildJsonObject {
                put("预约", buildJsonArray { rows.forEach { r -> add(buildJsonObject {
                    put("日期", r.date); put("时间", "${r.begin}–${r.end}"); put("位置", r.location); put("状态", r.statusLabel)
                }) } })
            }, src)
        }
    ))
    val scheduler = ToolScheduler(registry, guard, totalTimeoutMs = 25_000)
}

internal fun classroomBuildingMatches(room: FreeClassroomRoom, requested: String?): Boolean {
    if (requested.isNullOrBlank()) return true
    fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(java.util.Locale.ROOT).filterNot(Char::isWhitespace)
    val query = normalize(requested).replace("教学楼", "").replace("楼", "").replace("区", "")
    if (query.isEmpty()) return false
    val building = normalize(room.building).replace("教学楼", "").replace("楼", "").replace("区", "")
    val roomName = normalize(room.name).replace("教学楼", "").replace("楼", "").replace("区", "")
    val alias = if (query == "南教") "南" else query
    return building.contains(alias) || roomName.contains(alias)
}
