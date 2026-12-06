package com.upcpocket.app.data.classroom

import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** 单节占用状态；只来自学校 `detail` 接口的明确数据。 */
data class FreeClassroomPeriodSlot(
    val period: Int,
    val occupied: Boolean,
    val label: String? = null,
)

/** 某天该教室的一段排课/借用安排。 */
data class FreeClassroomDayCourse(
    val periods: List<Int>,
    val name: String,
)

/** 单间教室当日 1–13 节的完整只读安排。 */
data class FreeClassroomDaySchedule(
    val roomCode: String,
    val date: LocalDate,
    val weekLabel: String?,
    val slots: List<FreeClassroomPeriodSlot>,
    val courses: List<FreeClassroomDayCourse>,
)

fun interface FreeClassroomDetailRepository {
    suspend fun queryDetail(roomCode: String, date: LocalDate): FreeClassroomDaySchedule
}

/**
 * 单间教室当日排课明细协议（`https://app.upc.edu.cn/freeclass/wap/default/detail`）。
 *
 * 2026-12-06 核对公开页面前端脚本与只读响应：
 * - 请求：POST 表单 `code=<教室代码>&date=<yyyy-MM-dd>`，免登录，不携带账号或 Cookie；
 * - 响应：`e == 0`，`d.weekdays` 为当周 7 个 ISO 日期（周日至周六），`d.kclist` 以 `"1"`..`"7"`
 *   对应 `weekdays[0..6]`；每天对象包含 `c_1`..`c_13`，空数组 `[]` 表示该节空闲，对象含
 *   `name`、`lessArr`（或 `order` + `totalLength`）表示占用。
 * - 任何业务错误、日期不在返回周内、缺少当日对象或未能覆盖完整 1–13 节的畸形响应均视为失败，
 *   绝不把缺失字段猜成“空闲”。
 */
internal object FreeClassroomDetailProtocol {
    const val ENDPOINT = "https://app.upc.edu.cn/freeclass/wap/default/detail"
    private val PERIOD_KEY_REGEX = Regex("^c_([1-9]|1[0-3])$")

    fun formBody(roomCode: String, date: LocalDate): String {
        val code = roomCode.trim()
        require(code.isNotEmpty() && code.length <= 100) { "教室代码无效" }
        val encodedCode = URLEncoder.encode(code, "UTF-8")
        val encodedDate = URLEncoder.encode(date.toString(), "UTF-8")
        return "code=$encodedCode&date=$encodedDate"
    }

    fun parse(body: String, roomCode: String, date: LocalDate): FreeClassroomDaySchedule {
        try {
            val root = Json.parseToJsonElement(body) as? JsonObject ?: invalid()
            if ((root["e"] as? JsonPrimitive)?.intOrNull != 0) {
                throw IOException("学校未返回有效的教室安排，请稍后重试")
            }
            val data = root["d"] as? JsonObject ?: invalid()
            val weekdays = data["weekdays"] as? JsonArray ?: invalid()
            val dayIndex = date.dayOfWeek.value % 7
            val weekStart = date.minusDays(dayIndex.toLong())
            if (weekdays.size != 7 || weekdays.indices.any { index ->
                    weekdays[index].nonBlankString() != weekStart.plusDays(index.toLong()).toString()
                }
            ) {
                invalid()
            }

            val kclist = data["kclist"] as? JsonObject ?: invalid()
            val dayKey = (dayIndex + 1).toString()
            val dayObj = kclist[dayKey] as? JsonObject ?: invalid()
            if (dayObj.isEmpty()) invalid()

            val occupiedLabels = mutableMapOf<Int, String>()
            val coveredPeriods = mutableSetOf<Int>()
            val courses = mutableListOf<FreeClassroomDayCourse>()

            for ((key, element) in dayObj.entries) {
                val match = PERIOD_KEY_REGEX.matchEntire(key) ?: continue
                val keyPeriod = match.groupValues[1].toInt()
                when (element) {
                    is JsonArray -> {
                        if (element.isNotEmpty()) invalid()
                        coveredPeriods += keyPeriod
                    }
                    is JsonObject -> {
                        val name = element["name"].nonBlankString() ?: invalid()
                        val periods = parseCoveredPeriods(element)
                        if (keyPeriod !in periods) invalid()
                        coveredPeriods += periods
                        periods.forEach { occupiedLabels[it] = name }
                        courses += FreeClassroomDayCourse(periods = periods, name = name)
                    }
                    else -> invalid()
                }
            }

            if (coveredPeriods != (CLASSROOM_PERIOD_MIN..CLASSROOM_PERIOD_MAX).toSet()) {
                invalid()
            }

            val weekLabel = (data["dateInfo"] as? JsonObject)
                ?.get("name")
                ?.let { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                ?.takeIf { it.isNotEmpty() }

            val slots = (CLASSROOM_PERIOD_MIN..CLASSROOM_PERIOD_MAX).map { period ->
                val label = occupiedLabels[period]
                FreeClassroomPeriodSlot(
                    period = period,
                    occupied = label != null,
                    label = label,
                )
            }
            val orderedCourses = courses
                .distinctBy { it.periods to it.name }
                .sortedBy { it.periods.first() }

            return FreeClassroomDaySchedule(
                roomCode = roomCode.trim(),
                date = date,
                weekLabel = weekLabel,
                slots = slots,
                courses = orderedCourses,
            )
        } catch (e: IOException) {
            throw e
        } catch (_: Exception) {
            invalid()
        }
    }

    private fun JsonElement?.nonBlankString(): String? = (this as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.contentOrNull
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    private fun parseCoveredPeriods(obj: JsonObject): List<Int> {
        val validPeriods = CLASSROOM_PERIOD_MIN..CLASSROOM_PERIOD_MAX
        val lessArr = obj["lessArr"]?.let { it as? JsonArray ?: invalid() }
        if (!lessArr.isNullOrEmpty()) {
            return lessArr.map { element ->
                (element as? JsonPrimitive)?.intOrNull?.takeIf { it in validPeriods } ?: invalid()
            }.distinct().sorted()
        }

        val order = (obj["order"] as? JsonPrimitive)?.intOrNull ?: invalid()
        val length = (obj["totalLength"] as? JsonPrimitive)?.intOrNull ?: invalid()
        if (order !in validPeriods || length !in 1..CLASSROOM_PERIOD_MAX) invalid()
        val end = order + length - 1
        if (end !in validPeriods) invalid()
        return (order..end).toList()
    }

    private fun invalid(): Nothing =
        throw IOException("学校教室安排格式暂不可确认，请稍后重试")
}
