package com.upcpocket.app.ui.calendar

import android.content.Context
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.json.JSONObject

internal data class CalendarTerm(val id: String, val title: String, val shortTitle: String, val start: LocalDate,
    val end: LocalDate, val weeks: Int, val kind: String) {
    fun contains(date: LocalDate) = date >= start && date <= end
    fun week(date: LocalDate): Int? = if (contains(date)) (ChronoUnit.DAYS.between(start, date) / 7).toInt() + 1 else null
}

internal data class CalendarEvent(val title: String, val start: LocalDate, val end: LocalDate, val audience: String,
    val shortLabel: String, val category: String, val suspendClasses: Boolean, val termId: String, val milestone: Boolean) {
    fun contains(date: LocalDate) = date >= start && date <= end
}
internal data class CalendarNote(val termId: String, val text: String)
internal data class CalendarPeriod(val period: Int, val start: String, val end: String, val session: String)
internal data class CalendarData(val academicYear: String, val publishedAt: String, val officialUrl: String, val officialListUrl: String,
    val terms: List<CalendarTerm>, val events: List<CalendarEvent>, val notes: List<CalendarNote>, val schedule: List<CalendarPeriod>) {
    fun term(date: LocalDate) = terms.firstOrNull { it.contains(date) }
    fun events(date: LocalDate) = events.filter { it.contains(date) }
    fun milestones(group: String) = events.filter { it.milestone && (group == "all" || it.termId == group) }.sortedBy { it.start }
}

internal fun parseCalendar(text: String): CalendarData {
    val root = JSONObject(text)
    val terms = root.getJSONArray("terms").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let {
        CalendarTerm(it.getString("id"), it.getString("title"), it.getString("shortTitle"), LocalDate.parse(it.getString("start")),
            LocalDate.parse(it.getString("end")), it.getInt("weeks"), it.getString("kind"))
    } } }
    val events = root.getJSONArray("events").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let {
        CalendarEvent(it.getString("title"), LocalDate.parse(it.getString("start")), LocalDate.parse(it.getString("end")),
            it.optString("audience"), it.optString("shortLabel"), it.optString("category"), it.optBoolean("suspendClasses"),
            it.optString("termId"), it.optBoolean("milestone"))
    } } }
    val notes = root.getJSONArray("notes").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { CalendarNote(it.getString("termId"), it.getString("text")) } } }
    val schedule = root.getJSONArray("classSchedule").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { CalendarPeriod(it.getInt("period"), it.getString("start"), it.getString("end"), it.getString("session")) } } }
    return CalendarData(root.getString("academicYear"), root.getString("publishedAt"), root.getString("officialUrl"), root.getString("officialListUrl"), terms, events, notes, schedule)
}

internal fun loadCalendar(context: Context): CalendarData = context.assets.open("academic-calendar-2026-2027.json").bufferedReader(Charsets.UTF_8).use { parseCalendar(it.readText()) }

internal fun calendarWeekLabel(term: CalendarTerm?, date: LocalDate, exam: Boolean = false): String {
    val number = term?.week(date) ?: return ""
    if (exam) return "考$number"
    return when (term.id) { "winter" -> "寒$number"; "summer_term" -> "小$number"; "summer" -> "暑$number"; else -> "${number}周" }
}
