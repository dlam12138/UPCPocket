package com.upcpocket.app.campusassistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

@Composable
internal fun AssistantCurriculumSearch(value: JsonObject) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val matches = value.objects("matches")
        if (matches.isEmpty()) Text("未找到匹配的公开培养方案。")
        AssistantResultList(matches) { major ->
            ResultEntry(
                title = major.text("majorName"),
                details = listOfNotNull(
                    major.text("cohort")?.let { "$it 级" },
                    major.text("collegeName"),
                    major.text("majorCode"),
                    major.text("programType"),
                    major.text("graduationMinCredits")?.let { "毕业最低 $it 学分" },
                    major.text("courseCount")?.takeIf { it != "0" }?.let { "$it 门课程" },
                    major.curriculumStatus(),
                ),
            )
        }
        if (value.flag("truncated")) ResultHint("还有匹配项，请补充入学年级或专业关键词。")
        value.text("checkedOn")?.let { ResultHint("资料核对日期 $it") }
    }
}

@Composable
internal fun AssistantCurriculumPlan(value: JsonObject) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ResultEntry(
            title = value.text("majorName"),
            details = listOfNotNull(
                value.text("cohort")?.let { "$it 级" },
                value.text("collegeName"),
                value.text("graduationMinCredits")?.let { "毕业最低 $it 学分" },
                value.text("recommendedTotalCredits")?.let { "建议总学分 $it" },
                value.curriculumStatus(),
            ),
        )
        value.text("verificationNote")?.let { ResultHint(it) }
        value.text("checkedOn")?.let { ResultHint("资料核对日期 $it") }
        value.text("disclaimer")?.let { ResultHint(it) }

        value.objects("additiveModules").takeIf { it.isNotEmpty() }?.let { modules ->
            Text("模块学分", style = MaterialTheme.typography.titleSmall)
            for (module in modules) {
                val label = listOfNotNull(module.text("name"), module.text("minCredits")?.let { "最低 $it 学分" })
                if (label.isNotEmpty()) ResultHint(label.joinToString(" · "))
            }
        }
        value.objects("directions").takeIf { it.isNotEmpty() }?.let { directions ->
            Text("专业方向", style = MaterialTheme.typography.titleSmall)
            for (direction in directions) {
                ResultEntry(direction.text("name"), listOfNotNull(direction.text("code"), direction.text("note")))
            }
        }
        val courses = value.objects("courses")
        if (courses.isNotEmpty()) {
            val total = value.text("totalMatched") ?: courses.size.toString()
            Text("课程 · $total 门匹配", style = MaterialTheme.typography.titleSmall)
            AssistantResultList(courses) { course ->
                ResultEntry(
                    title = course.text("courseName"),
                    details = listOfNotNull(
                        course.text("courseCode"),
                        course.text("credits")?.let { "$it 学分" },
                        course.text("semesterRaw") ?: course.strings("semesters").takeIf { it.isNotEmpty() }?.joinToString("、")?.let { "学期 $it" },
                        when {
                            course.flag("needsReview") -> "性质待核"
                            course.flag("required") -> "必修"
                            else -> "选修"
                        },
                        "核心".takeIf { course.flag("isCore") },
                        "实践".takeIf { course.flag("isPractice") },
                        course.text("groupTitle"),
                    ),
                )
                course.text("note")?.let { ResultHint(it) }
            }
        } else if (value.text("detailStatus") != "summary_only") {
            ResultHint("当前条件下未找到课程。")
        }
        if (value.flag("truncated")) ResultHint("本次返回 ${courses.size} 门，请按学期、方向或课名细查。")
        val notes = value.strings("trackRules") + value.strings("notes")
        if (notes.isNotEmpty()) {
            Text("方案说明", style = MaterialTheme.typography.titleSmall)
            AssistantResultList(notes) { ResultHint(it) }
        }
    }
}

@Composable
internal fun AssistantGradesResult(value: JsonObject) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val coverage = listOfNotNull(
            value.text("缓存完整性"),
            value.text("已同步学期数")?.let { "$it 个学期" },
            value.text("已同步课程数")?.let { "$it 门课" },
        )
        if (coverage.isNotEmpty()) ResultHint(coverage.joinToString(" · "))
        for (key in listOf("总GPA", "必修GPA", "均分", "已获学分", "修读学分", "通过率")) {
            value.text(key)?.let { statistic ->
                val label = if (key == "通过率") {
                    statistic.toDoubleOrNull()?.takeIf { it in 0.0..1.0 }?.let { "${(it * 100).roundToInt()}%" } ?: statistic
                } else statistic
                Text("$key $label", style = MaterialTheme.typography.bodyMedium)
            }
        }
        val courses = value.objects("课程列表")
        if (courses.isNotEmpty()) {
            val total = value.text("totalMatched") ?: courses.size.toString()
            Text("课程 · $total 门匹配", style = MaterialTheme.typography.titleSmall)
            AssistantResultList(courses) { course ->
                ResultEntry(
                    title = course.text("课程名称"),
                    details = listOfNotNull(
                        course.text("学期"),
                        course.text("学分")?.let { "$it 学分" },
                        course.text("课程类别"),
                        course.text("考核类别"),
                        course.text("成绩")?.let { "成绩 $it" },
                        course.text("通过状态"),
                    ),
                )
            }
        }
        if (value.flag("truncated")) ResultHint("本次返回 ${courses.size} 门，请按学期或课名细查。")
    }
}

@Composable
internal fun AssistantCalendarResult(value: JsonObject) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val coverage = listOfNotNull(value.text("coverageStart"), value.text("coverageEnd"))
        ResultEntry(value.text("academicYear")?.let { "$it 学年" }, coverage.takeIf { it.size == 2 }
            ?.let { listOf("覆盖 ${it.joinToString(" 至 ")}") }.orEmpty())
        value.text("audience")?.let { ResultHint(it) }
        value.text("date")?.let { date ->
            val term = (value["term"] as? JsonObject)?.text("title")
            val week = value.text("week")?.let { "第 $it 周" }
            Text(listOfNotNull(date, term, week).joinToString(" · "))
        }
        val terms = value.objects("terms")
        if (terms.isNotEmpty()) {
            Text("学期与假期", style = MaterialTheme.typography.titleSmall)
            for (term in terms) CalendarDateEntry(term, term.text("weeks")?.let { "$it 周" })
        }
        val events = value.objects("events")
        if (events.isNotEmpty()) {
            Text("关键安排", style = MaterialTheme.typography.titleSmall)
            AssistantResultList(events) { event -> CalendarDateEntry(event, event.text("audience")) }
        } else {
            ResultHint("这次查询没有匹配的校历事件。")
        }
        val notes = value.objects("notes").mapNotNull { it.text("text") }
        if (notes.isNotEmpty()) {
            Text("校历备注", style = MaterialTheme.typography.titleSmall)
            AssistantResultList(notes) { ResultHint(it) }
        }
        val periods = value.objects("classSchedule")
        if (periods.isNotEmpty()) {
            Text("上课节次", style = MaterialTheme.typography.titleSmall)
            AssistantResultList(periods) { period ->
                val time = listOfNotNull(period.text("start"), period.text("end")).joinToString("–")
                val details = listOfNotNull(period.text("period")?.let { "第 $it 节" }, time.takeIf { it.isNotEmpty() }, period.text("session"))
                ResultHint(details.joinToString(" · "))
            }
        }
    }
}

@Composable
private fun CalendarDateEntry(value: JsonObject, extra: String?) {
    val dates = listOfNotNull(value.text("start"), value.text("end")).distinct().joinToString(" 至 ")
    ResultEntry(value.text("title"), listOfNotNull(dates.takeIf { it.isNotEmpty() }, extra))
}

@Composable
private fun ResultEntry(title: String?, details: List<String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (details.isNotEmpty()) ResultHint(details.joinToString(" · "))
    }
}

@Composable
private fun ResultHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun <T> AssistantResultList(items: List<T>, content: @Composable (T) -> Unit) {
    val previewCount = 6
    var expanded by remember(items) { mutableStateOf(false) }
    val limit = if (expanded) items.size else minOf(items.size, previewCount)
    for (i in 0 until limit) content(items[i])
    if (items.size > previewCount) {
        AssistantDisclosureButton(expanded = expanded, onToggle = { expanded = !expanded }) {
            Text(if (expanded) "收起" else "查看其余 ${items.size - previewCount} 项")
        }
    }
}

private fun JsonObject.curriculumStatus(): String? = when {
    text("detailStatus") == "summary_only" -> "仅收录方案摘要"
    text("detailStatus") == "partial" -> "课程明细仅部分收录"
    text("verificationStatus") == "needs_review" -> "方案待核对"
    else -> null
}

private fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.strings(key: String): List<String> = (this[key] as? JsonArray).orEmpty().mapNotNull {
    (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
}
private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
