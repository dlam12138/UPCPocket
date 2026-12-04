package com.upcpocket.app.timetable

import com.upcpocket.app.platform.diagnostics.DiagnosticDetail
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TimetableProtocolTest {

    private fun fixture(name: String): String =
        javaClass.getResource("/$name")!!.readText()

    private fun term(): TimetableTerm =
        TimetableProtocol.parseIndex(fixture("timetable_index.json"))
            .find("2026-2027", "1")!!

    private fun failCode(code: TimetableErrorCode, block: () -> Unit) {
        try {
            block()
            fail("expected $code")
        } catch (failure: TimetableParseException) {
            assertEquals(code, failure.code)
        }
    }

    @Test
    fun indexTermsAndCurrentWeek() {
        val index = TimetableProtocol.parseIndex(fixture("timetable_index.json"))
        assertEquals(listOf("1", "2"), index.terms.map { it.term })
        assertEquals(8, index.currentWeek)
        assertEquals(6, index.currentWeekday)
        assertEquals(LocalDate.parse("2026-10-25"), index.currentWeekdays!!.first())
        assertEquals(19, index.find("2026-2027", "1")!!.totalWeeks)
    }

    @Test
    fun invalidHistoricalTermIsSkippedWithoutDroppingCurrentTerm() {
        val index = TimetableProtocol.parseIndex(
            mutateIndexRoot { root ->
                val d = root["d"]!!.jsonObject.toMutableMap()
                val terms = d["termInfo"]!!.jsonArray.toMutableList()
                val historical = terms[1].jsonObject.toMutableMap()
                historical["countweek"] = JsonPrimitive("0")
                terms[1] = JsonObject(historical)
                d["termInfo"] = JsonArray(terms)
                root["d"] = JsonObject(d)
            },
        )
        assertEquals(1, index.terms.size)
        assertEquals("2026-2027", index.terms.single().year)
        assertTrue(index.compatibility.contains(TimetableCompatibility.INDEX_TERM_SKIPPED))
    }

    @Test
    fun duplicateTermIsSkipped() {
        val index = TimetableProtocol.parseIndex(
            mutateIndexRoot { root ->
                val d = root["d"]!!.jsonObject.toMutableMap()
                val terms = d["termInfo"]!!.jsonArray.toMutableList()
                terms += terms[0]
                d["termInfo"] = JsonArray(terms)
                root["d"] = JsonObject(d)
            },
        )
        assertEquals(2, index.terms.size)
        assertTrue(index.compatibility.contains(TimetableCompatibility.INDEX_TERM_SKIPPED))
    }

    @Test
    fun missingCurrentTermIsFatalInsteadOfFallingBackToHistory() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseIndex(
                mutateIndexRoot { root ->
                    val d = root["d"]!!.jsonObject.toMutableMap()
                    val params = d["params"]!!.jsonObject.toMutableMap()
                    params["year"] = JsonPrimitive("2099-2100")
                    d["params"] = JsonObject(params)
                    root["d"] = JsonObject(d)
                },
            )
        }
    }

    @Test
    fun invalidCurrentWeekIsIgnoredNotFatal() {
        val index = TimetableProtocol.parseIndex(
            mutateIndexRoot { root ->
                val d = root["d"]!!.jsonObject.toMutableMap()
                val params = d["params"]!!.jsonObject.toMutableMap()
                params["week"] = JsonPrimitive(0)
                d["params"] = JsonObject(params)
                root["d"] = JsonObject(d)
            },
        )
        assertNull(index.currentWeek)
        assertTrue(index.compatibility.contains(TimetableCompatibility.INDEX_CURRENT_IGNORED))
    }

    @Test
    fun oneDigitDateFieldsAreAccepted() {
        val index = TimetableProtocol.parseIndex(
            mutateIndexRoot { root ->
                val d = root["d"]!!.jsonObject.toMutableMap()
                val terms = d["termInfo"]!!.jsonArray.toMutableList()
                val first = terms[0].jsonObject.toMutableMap()
                first["startday"] = JsonPrimitive("2026-9-6")
                terms[0] = JsonObject(first)
                d["termInfo"] = JsonArray(terms)
                root["d"] = JsonObject(d)
            },
        )
        assertEquals(LocalDate.parse("2026-09-06"), index.terms.first().startDay)
    }

    @Test
    fun weekSundayFirstAndWeekdayFromExplicitDate() {
        val week = TimetableProtocol.parseWeek(fixture("timetable_week_08.json"), term(), 8)
        assertEquals(
            listOf(
                "2026-10-25", "2026-10-26", "2026-10-27", "2026-10-28",
                "2026-10-29", "2026-10-30", "2026-10-31",
            ),
            week.dates.map(LocalDate::toString),
        )
        val sunday = week.meetings.first { it.courseName == "示例课程日" }
        assertEquals(7, sunday.weekday)
        assertEquals(10, sunday.startPeriod)
        assertEquals(LocalDate.parse("2026-10-25"), sunday.date)
    }

    @Test
    fun nonContiguousPeriodsAreSplitAndSourceIsRetained() {
        val week = TimetableProtocol.parseWeek(fixture("timetable_week_08.json"), term(), 8)
        val split = week.meetings.filter { it.courseName == "示例课程C" }
        assertEquals(2, split.size)
        assertEquals(listOf(listOf(1), listOf(3)), split.map { it.periods })
        assertEquals(setOf("lessArr_split_noncontiguous"), split.map { it.sectionsSource }.toSet())
        assertTrue(split.all { it.sourcePeriods == listOf(1, 3) })
    }

    @Test
    fun sameNameDifferentIdentityIsNotMerged() {
        val week = TimetableProtocol.parseWeek(fixture("timetable_week_08.json"), term(), 8)
        val same = week.meetings.filter { it.courseName == "示例课程A" }
        assertEquals(2, same.size)
        assertEquals(setOf("SYN-A", "SYN-A2"), same.mapNotNull { it.courseId }.toSet())
        assertEquals(setOf("教师甲", "教师丁"), same.mapNotNull { it.teacher }.toSet())
    }

    @Test
    fun emptyWeekIsValidOnlyWhenComplete() {
        val week = TimetableProtocol.parseWeek(
            fixture("timetable_week_09_empty.json"),
            term(),
            9,
        )
        assertTrue(week.complete)
        assertTrue(week.isEmpty)
        assertEquals(LocalDate.parse("2026-11-01"), week.dates.first())
    }

    @Test
    fun requestedWeekFarFromDatesStillFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(fixture("timetable_week_08.json"), term(), 1)
        }
    }

    @Test
    fun oneWeekCalendarOffsetStillFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(fixture("timetable_week_08.json"), term(), 9)
        }
    }

    @Test
    fun courseWeekListExcludingRequestedWeekFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateDayEntry(day = 1, cell = "c_6") { entry ->
                    entry["week"] = JsonPrimitive("9")
                },
                term(),
                8,
            )
        }
    }

    @Test
    fun weekLabelsKeepAndroidSpacingAndSuffixRules() {
        val valid = mutateDayEntry(day = 1, cell = "c_6") {
            it["week"] = JsonPrimitive("0-3，8，8；18－25周")
            it["week_type"] = JsonPrimitive("7")
        }
        val meeting = TimetableProtocol.parseWeek(valid, term(), 8).meetings
            .first { it.courseName == "示例课程A" }
        assertEquals(listOf(1, 2, 3, 8, 18, 19), meeting.weeks)
        assertEquals("0-3，8，8；18－25周", meeting.weekLabel)
        assertEquals("7", meeting.weekType)
        listOf("1 - 8周", "1-8周周").forEach { label ->
            val raw = mutateDayEntry(day = 1, cell = "c_6") { it["week"] = JsonPrimitive(label) }
            val error = assertThrows(TimetableParseException::class.java) {
                TimetableProtocol.parseWeek(raw, term(), 8)
            }
            assertEquals(TimetableErrorCode.SCHEMA_CHANGED, error.code)
            assertEquals(DiagnosticDetail.WEEK_PARSE_WEEK_LABEL, error.detail)
        }
    }

    @Test
    fun unicodeDecimalDatesAndWeekLabelsKeepAndroidCompatibility() {
        val raw = mutateRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            d["weekdays"] = JsonArray(d["weekdays"]!!.jsonArray.map { day ->
                JsonPrimitive(day.jsonPrimitive.content.map { char ->
                    if (char in '0'..'9') '０' + (char - '0') else char
                }.joinToString(""))
            })
            val classes = d["classes"]!!.jsonArray.toMutableList()
            val day = classes[1].jsonObject.toMutableMap()
            val entries = day["c_6"]!!.jsonArray.toMutableList()
            val entry = entries[0].jsonObject.toMutableMap()
            entry["week"] = JsonPrimitive("１-８周，８")
            entries[0] = JsonObject(entry)
            day["c_6"] = JsonArray(entries)
            classes[1] = JsonObject(day)
            d["classes"] = JsonArray(classes)
            root["d"] = JsonObject(d)
        }
        val week = TimetableProtocol.parseWeek(raw, term(), 8)
        assertEquals(LocalDate.parse("2026-10-25"), week.dates.first())
        val meeting = week.meetings.first { it.courseName == "示例课程A" }
        assertEquals((1..8).toList(), meeting.weeks)
        assertEquals("１-８周，８", meeting.weekLabel)

        listOf("１ - ８周", "１-８周周", "８～９").forEach { label ->
            val invalid = mutateDayEntry(day = 1, cell = "c_6") { it["week"] = JsonPrimitive(label) }
            val error = assertThrows(TimetableParseException::class.java) {
                TimetableProtocol.parseWeek(invalid, term(), 8)
            }
            assertEquals(TimetableErrorCode.SCHEMA_CHANGED, error.code)
            assertEquals(DiagnosticDetail.WEEK_PARSE_WEEK_LABEL, error.detail)
        }
        val invalidDate = mutateRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            val days = d["weekdays"]!!.jsonArray.toMutableList()
            days[0] = JsonPrimitive("２０２６-０２-２９")
            d["weekdays"] = JsonArray(days)
            root["d"] = JsonObject(d)
        }
        val error = assertThrows(TimetableParseException::class.java) {
            TimetableProtocol.parseWeek(invalidDate, term(), 8)
        }
        assertEquals(TimetableErrorCode.SCHEMA_CHANGED, error.code)
        assertEquals(DiagnosticDetail.WEEK_PARSE_DATES, error.detail)
    }

    @Test
    fun dateFailuresKeepDiagnosticPriority() {
        val brokenDates = mutateRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            val days = d["weekdays"]!!.jsonArray.toMutableList()
            days[0] = JsonPrimitive("2026-10-18")
            d["weekdays"] = JsonArray(days)
            root["d"] = JsonObject(d)
        }
        val datesError = assertThrows(TimetableParseException::class.java) {
            TimetableProtocol.parseWeek(brokenDates, term(), 8)
        }
        assertEquals(DiagnosticDetail.WEEK_PARSE_DATES, datesError.detail)
        val alignError = assertThrows(TimetableParseException::class.java) {
            TimetableProtocol.parseWeek(fixture("timetable_week_08.json"), term(), 9)
        }
        assertEquals(DiagnosticDetail.WEEK_PARSE_DATE_ALIGN, alignError.detail)
        val classesError = assertThrows(TimetableParseException::class.java) {
            TimetableProtocol.parseWeek(mutateRoot { root ->
                val d = root["d"]!!.jsonObject.toMutableMap()
                d["classes"] = JsonArray(d["classes"]!!.jsonArray.take(6))
                d["weekdays"] = JsonArray(emptyList())
                root["d"] = JsonObject(d)
            }, term(), 8)
        }
        assertEquals(DiagnosticDetail.WEEK_PARSE_CLASSES, classesError.detail)
    }

    @Test
    fun invalidIndexWeekdaysAreIgnoredAndDateTextIsTrimmed() {
        val index = TimetableProtocol.parseIndex(mutateIndexRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            val days = d["weekdays"]!!.jsonArray.toMutableList()
            days[0] = JsonPrimitive("2026-02-29")
            d["weekdays"] = JsonArray(days)
            root["d"] = JsonObject(d)
        })
        assertNull(index.currentWeekdays)
        assertTrue(index.compatibility.contains(TimetableCompatibility.INDEX_CURRENT_IGNORED))
        val raw = mutateRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            d["weekdays"] = JsonArray(d["weekdays"]!!.jsonArray.map { JsonPrimitive("  ${it.jsonPrimitive.content}  ") })
            root["d"] = JsonObject(d)
        }
        assertEquals(LocalDate.parse("2026-10-25"), TimetableProtocol.parseWeek(raw, term(), 8).dates.first())
    }

    @Test
    fun missingCourseNameFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateDayEntry(day = 1, cell = "c_6") { it.remove("course_name") },
                term(),
                8,
            )
        }
    }

    @Test
    fun missingWeekFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateDayEntry(day = 1, cell = "c_6") { it.remove("week") },
                term(),
                8,
            )
        }
    }

    @Test
    fun missingLessArrFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateDayEntry(day = 1, cell = "c_6") { it.remove("lessArr") },
                term(),
                8,
            )
        }
    }

    @Test
    fun duplicatePeriodsAreDeduped() {
        val parsed = TimetableProtocol.parseWeek(
            mutateDayEntry(day = 1, cell = "c_6") { entry ->
                entry["lessArr"] = JsonArray(listOf(JsonPrimitive(6), JsonPrimitive(6)))
                entry["totalLength"] = JsonPrimitive(2)
            },
            term(),
            8,
        )
        val course = parsed.meetings.first { it.courseName == "示例课程A" }
        assertEquals(listOf(6), course.periods)
        assertTrue(parsed.compatibility.contains(TimetableCompatibility.DUPLICATE_PERIODS_DEDUPED))
    }

    @Test
    fun unorderedPeriodsPreserveSourceAndUseDistinctLength() {
        val sourcePeriods = listOf(14, 6, 5, 5, 9)
        val parsed = TimetableProtocol.parseWeek(
            mutateDayEntry(day = 1, cell = "c_6") { entry ->
                entry["lessArr"] = JsonArray(sourcePeriods.map(::JsonPrimitive))
                entry["totalLength"] = JsonPrimitive(4)
                entry["order"] = JsonPrimitive(5)
            },
            term(),
            8,
        )
        val meetings = parsed.meetings.filter { it.courseId == "SYN-A" }
        assertEquals(listOf(listOf(5, 6), listOf(9), listOf(14)), meetings.map { it.periods })
        assertTrue(meetings.all { it.sourcePeriods == sourcePeriods })
        assertTrue(meetings.all { it.sectionsSource == "lessArr_split_noncontiguous" })
        assertTrue(TimetableCompatibility.DUPLICATE_PERIODS_DEDUPED in parsed.compatibility)
        assertTrue(TimetableCompatibility.CELL_START_IGNORED in parsed.compatibility)
        assertFalse(TimetableCompatibility.TOTAL_LENGTH_IGNORED in parsed.compatibility)
        assertFalse(TimetableCompatibility.ORDER_IGNORED in parsed.compatibility)
    }

    @Test
    fun emptyAndOutOfRangePeriodsKeepTheirDiagnostics() {
        val cases = listOf(
            emptyList<Int>() to DiagnosticDetail.WEEK_PARSE_LESS_ARR,
            listOf(6, 15) to DiagnosticDetail.WEEK_PARSE_PERIOD_RANGE,
        )
        for ((periods, detail) in cases) {
            val raw = mutateDayEntry(day = 1, cell = "c_6") { entry ->
                entry["lessArr"] = JsonArray(periods.map(::JsonPrimitive))
            }
            val failure = assertThrows(TimetableParseException::class.java) {
                TimetableProtocol.parseWeek(raw, term(), 8)
            }
            assertEquals(TimetableErrorCode.SCHEMA_CHANGED, failure.code)
            assertEquals(detail, failure.detail)
        }
    }

    @Test
    fun redundantMetadataContradictionsAreAcceptedAndMarked() {
        val totalLength = TimetableProtocol.parseWeek(
            mutateDayEntry(day = 1, cell = "c_6") { it["totalLength"] = JsonPrimitive(1) },
            term(),
            8,
        )
        assertTrue(totalLength.compatibility.contains(TimetableCompatibility.TOTAL_LENGTH_IGNORED))

        val order = TimetableProtocol.parseWeek(
            mutateDayEntry(day = 1, cell = "c_6") { it["order"] = JsonPrimitive(7) },
            term(),
            8,
        )
        assertTrue(order.compatibility.contains(TimetableCompatibility.ORDER_IGNORED))

        val weekday = TimetableProtocol.parseWeek(
            mutateDayEntry(day = 1, cell = "c_6") { it["weekday"] = JsonPrimitive("2") },
            term(),
            8,
        )
        assertTrue(weekday.compatibility.contains(TimetableCompatibility.WEEKDAY_IGNORED))

        val cell = TimetableProtocol.parseWeek(
            mutateCellKey(day = 1, from = "c_6", to = "c_7"),
            term(),
            8,
        )
        val course = cell.meetings.first { it.courseName == "示例课程A" }
        assertEquals(6, course.startPeriod)
        assertTrue(cell.compatibility.contains(TimetableCompatibility.CELL_START_IGNORED))
    }

    @Test
    fun weekRangesAndIntegralFloatsAreAccepted() {
        val parsed = TimetableProtocol.parseWeek(
            mutateDayEntry(day = 1, cell = "c_6") { entry ->
                entry["week"] = JsonPrimitive("6-9")
                entry["lessArr"] = JsonArray(
                    listOf(JsonPrimitive(6.0), JsonPrimitive(7.0)),
                )
                entry["order"] = JsonPrimitive(6.0)
                entry["totalLength"] = JsonPrimitive(2.0)
            },
            term(),
            8,
        )
        val course = parsed.meetings.first { it.courseName == "示例课程A" }
        assertEquals(listOf(6, 7, 8, 9), course.weeks)
        assertEquals(listOf(6, 7), course.periods)
        assertTrue(parsed.compatibility.contains(TimetableCompatibility.INTEGRAL_FLOAT_ACCEPTED))
    }

    @Test
    fun nullDayFailsInsteadOfLookingEmpty() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateRoot { root ->
                    val d = root["d"]!!.jsonObject.toMutableMap()
                    val classes = d["classes"]!!.jsonArray.toMutableList()
                    classes[6] = JsonNull
                    d["classes"] = JsonArray(classes)
                    root["d"] = JsonObject(d)
                },
                term(),
                8,
            )
        }
    }

    @Test
    fun outOfRangeCellWithEntryFails() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateRoot { root ->
                    val d = root["d"]!!.jsonObject.toMutableMap()
                    val classes = d["classes"]!!.jsonArray.toMutableList()
                    classes[0] = JsonObject(
                        classes[0].jsonObject.toMutableMap().apply {
                            put(
                                "c_15",
                                JsonArray(
                                    listOf(
                                        JsonObject(
                                            mapOf(
                                                "course_name" to JsonPrimitive("越界课程"),
                                                "lessArr" to JsonArray(
                                                    listOf(JsonPrimitive(15)),
                                                ),
                                                "week" to JsonPrimitive("8"),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                        },
                    )
                    d["classes"] = JsonArray(classes)
                    root["d"] = JsonObject(d)
                },
                term(),
                8,
            )
        }
    }

    @Test
    fun nonCellMetadataKeyIsIgnored() {
        val parsed = TimetableProtocol.parseWeek(
            mutateRoot { root ->
                val d = root["d"]!!.jsonObject.toMutableMap()
                val classes = d["classes"]!!.jsonArray.toMutableList()
                val sunday = classes[0].jsonObject.toMutableMap()
                sunday["date_label"] = JsonPrimitive("metadata")
                classes[0] = JsonObject(sunday)
                d["classes"] = JsonArray(classes)
                root["d"] = JsonObject(d)
            },
            term(),
            8,
        )
        assertEquals(6, parsed.meetings.size)
    }

    @Test
    fun nonConsecutiveDatesAndNonSevenDaysFail() {
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateRoot { root ->
                    val d = root["d"]!!.jsonObject.toMutableMap()
                    val days = d["weekdays"]!!.jsonArray.toMutableList()
                    days[6] = JsonPrimitive("2026-11-02")
                    d["weekdays"] = JsonArray(days)
                    root["d"] = JsonObject(d)
                },
                term(),
                8,
            )
        }
        failCode(TimetableErrorCode.SCHEMA_CHANGED) {
            TimetableProtocol.parseWeek(
                mutateRoot { root ->
                    val d = root["d"]!!.jsonObject.toMutableMap()
                    d["classes"] = JsonArray(d["classes"]!!.jsonArray.take(6))
                    root["d"] = JsonObject(d)
                },
                term(),
                8,
            )
        }
    }

    @Test
    fun missingTeacherAndLocationAreShownAsMissingNotInvented() {
        val raw = mutateDayEntry(day = 1, cell = "c_6") { entry ->
            entry.remove("teacher")
            entry.remove("location")
        }
        val week = TimetableProtocol.parseWeek(raw, term(), 8)
        val meeting = week.meetings.first { it.courseName == "示例课程A" && it.teacher == null }
        assertNull(meeting.teacher)
        assertNull(meeting.location)
        assertNull(meeting.credit)
        assertNull(meeting.examType)
    }

    @Test
    fun weekTypeIsPreservedWithoutInference() {
        val raw = mutateDayEntry(day = 1, cell = "c_6") { it["week_type"] = JsonPrimitive("7") }
        val week = TimetableProtocol.parseWeek(raw, term(), 8)
        assertEquals("7", week.meetings.first { it.courseName == "示例课程A" }.weekType)
    }

    @Test
    fun authAndUpstreamBusinessErrorsAreDistinct() {
        failCode(TimetableErrorCode.AUTH_REQUIRED) {
            TimetableProtocol.parseIndex("""{"e":10013,"m":"expired","d":{}}""")
        }
        failCode(TimetableErrorCode.UPSTREAM_ERROR) {
            TimetableProtocol.parseIndex("""{"e":403,"m":"forbidden","d":{}}""")
        }
    }

    @Test
    fun crossMonthAndYearUseExplicitTermStartNotGuessedCalendar() {
        val index = TimetableProtocol.parseIndex(fixture("timetable_index.json"))
        val spring = index.find("2026-2027", "2")!!
        val week1 = emptyWeekPayload("2027-02-21")
        val parsed = TimetableProtocol.parseWeek(week1, spring, 1)
        assertEquals(LocalDate.parse("2027-02-21"), parsed.dates.first())
        assertEquals(LocalDate.parse("2027-02-27"), parsed.dates.last())

        val autumn = index.find("2026-2027", "1")!!
        val week19 = emptyWeekPayload("2027-01-10")
        val parsed19 = TimetableProtocol.parseWeek(week19, autumn, 19)
        assertEquals(LocalDate.parse("2027-01-10"), parsed19.dates.first())
        assertEquals(LocalDate.parse("2027-01-16"), parsed19.dates.last())
    }

    @Test
    fun overlappingCoursesAreBothPreserved() {
        val raw = mutateRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            val classes = d["classes"]!!.jsonArray.toMutableList()
            val monday = classes[1].jsonObject.toMutableMap()
            val existing = monday["c_6"]!!.jsonArray.toMutableList()
            existing += JsonObject(
                mapOf(
                    "course_id" to JsonPrimitive("SYN-OVERLAP"),
                    "course_name" to JsonPrimitive("重叠课程"),
                    "teacher" to JsonPrimitive("教师乙"),
                    "location" to JsonPrimitive("教学楼B-202"),
                    "weekday" to JsonPrimitive("1"),
                    "week" to JsonPrimitive("8"),
                    "week_type" to JsonPrimitive("0"),
                    "lessArr" to JsonArray(listOf(JsonPrimitive(6), JsonPrimitive(7))),
                    "order" to JsonPrimitive(6),
                    "totalLength" to JsonPrimitive(2),
                ),
            )
            monday["c_6"] = JsonArray(existing)
            classes[1] = JsonObject(monday)
            d["classes"] = JsonArray(classes)
            root["d"] = JsonObject(d)
        }
        val week = TimetableProtocol.parseWeek(raw, term(), 8)
        val overlap = week.meetings.filter { it.weekday == 1 && it.startPeriod == 6 }
        assertEquals(2, overlap.size)
        assertEquals(setOf("示例课程A", "重叠课程"), overlap.map { it.courseName }.toSet())
    }

    private fun emptyWeekPayload(firstDate: String): String {
        val first = LocalDate.parse(firstDate)
        val days = (0..6).map { JsonPrimitive(first.plusDays(it.toLong()).toString()) }
        return JsonObject(
            mapOf(
                "e" to JsonPrimitive(0),
                "d" to JsonObject(
                    mapOf(
                        "classes" to JsonArray((0..6).map { JsonObject(emptyMap()) }),
                        "weekdays" to JsonArray(days),
                    ),
                ),
            ),
        ).toString()
    }

    private fun mutateIndexRoot(block: (MutableMap<String, JsonElement>) -> Unit): String {
        val root = Json.parseToJsonElement(fixture("timetable_index.json")).jsonObject
            .toMutableMap()
        block(root)
        return JsonObject(root).toString()
    }

    private fun mutateRoot(block: (MutableMap<String, JsonElement>) -> Unit): String {
        val root = Json.parseToJsonElement(fixture("timetable_week_08.json")).jsonObject
            .toMutableMap()
        block(root)
        return JsonObject(root).toString()
    }

    private fun mutateDayEntry(
        day: Int,
        cell: String,
        mutate: (MutableMap<String, JsonElement>) -> Unit,
    ): String = mutateRoot { root ->
        val d = root["d"]!!.jsonObject.toMutableMap()
        val classes = d["classes"]!!.jsonArray.toMutableList()
        val dayObject = classes[day].jsonObject.toMutableMap()
        val entries = dayObject[cell]!!.jsonArray.toMutableList()
        val entry = entries[0].jsonObject.toMutableMap()
        mutate(entry)
        entries[0] = JsonObject(entry)
        dayObject[cell] = JsonArray(entries)
        classes[day] = JsonObject(dayObject)
        d["classes"] = JsonArray(classes)
        root["d"] = JsonObject(d)
    }

    private fun mutateCellKey(day: Int, from: String, to: String): String =
        mutateRoot { root ->
            val d = root["d"]!!.jsonObject.toMutableMap()
            val classes = d["classes"]!!.jsonArray.toMutableList()
            val dayObject = classes[day].jsonObject.toMutableMap()
            val value = dayObject.remove(from)!!
            dayObject[to] = value
            classes[day] = JsonObject(dayObject)
            d["classes"] = JsonArray(classes)
            root["d"] = JsonObject(d)
        }
}
