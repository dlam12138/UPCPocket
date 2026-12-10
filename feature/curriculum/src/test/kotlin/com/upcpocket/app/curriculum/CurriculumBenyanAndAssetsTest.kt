package com.upcpocket.app.curriculum

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

class CurriculumBenyanAndAssetsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun assetsDir(): File {
        val candidates = listOf(
            File("src/main/assets/curriculum"),
            File("feature/curriculum/src/main/assets/curriculum"),
        )
        return candidates.first { File(it, "index.json").exists() }
    }

    private fun benyanMajorFixture(
        directions: List<CurriculumDirection> = emptyList(),
        groups: List<CurriculumCourseGroup>,
    ): Pair<CurriculumMajor, CurriculumMajorDetail> {
        val major = CurriculumMajor(
            majorId = "2024-cce-test",
            majorName = "化学化工类本研一体班",
            programType = "本研一体",
            verificationStatus = "verified",
            graduationMinCredits = "155",
            additiveModules = listOf(
                AdditiveCreditModule("本科阶段必修课程", "140"),
                AdditiveCreditModule("本科阶段选修课程", "15"),
            ),
            sourceId = "2024_benyan",
            pdfPage = 1,
            startPdfPage = 1,
            endPdfPage = 5,
            detailRef = "details/2024/cce.json",
            detailStatus = "complete",
            courseCount = groups.sumOf { it.courses.size },
        )
        val detail = CurriculumMajorDetail(
            majorId = major.majorId,
            sourceId = major.sourceId,
            startPdfPage = 1,
            endPdfPage = 5,
            detailStatus = "complete",
            directions = directions,
            courseGroups = groups,
        )
        return major to detail
    }

    @Test
    fun `combined benyan accepts non-direction placeholders, other category, and practice courses`() {
        val (major, detail) = benyanMajorFixture(
            groups = listOf(
                CurriculumCourseGroup(
                    groupId = "g1",
                    title = "公共必修课程",
                    scope = "major",
                    category = "other",
                    courses = listOf(
                        CourseOffering("c1", "SPO1001", nameOverride = "体育（4-1）", credits = "1", required = true, note = "方向：公共课程"),
                    ),
                ),
                CurriculumCourseGroup(
                    groupId = "g2",
                    title = "专业实践环节",
                    scope = "major",
                    category = "practice",
                    courses = listOf(
                        CourseOffering("c2", "CHE2001", nameOverride = "实验室安全与环保", credits = "1", required = true, note = "方向：不分方向"),
                    ),
                ),
                CurriculumCourseGroup(
                    groupId = "g3",
                    title = "专业选修课程",
                    scope = "major",
                    category = "major_elective",
                    courses = listOf(
                        CourseOffering("c3", "CHE3001", nameOverride = "绿色化工前沿", credits = "2", required = false, note = "方向：专业课程"),
                    ),
                ),
            ),
        )
        val grades = listOf(
            CurriculumGrade("SPO1001", "体育（4-1）", BigDecimal("1"), "必修", CurriculumGradeOutcome.PASSED),
            CurriculumGrade("CHE2001", "实验室安全与环保", BigDecimal("1"), "必修", CurriculumGradeOutcome.PASSED),
            CurriculumGrade("CHE3001", "绿色化工前沿", BigDecimal("2"), "选修", CurriculumGradeOutcome.PASSED),
        )
        val progress = calculateCurriculumProgress(major, detail, null, null, null, grades)
        assertTrue("Expected zero review courses, got ${progress.review}", progress.review.isEmpty())
        assertEquals(BigDecimal("2"), progress.categories.first { "必修" in it.name }.earned)
        assertEquals(BigDecimal("2"), progress.categories.first { "选修" in it.name }.earned)
    }

    @Test
    fun `explicit grade nature disambiguates name-only grade between major required and general elective`() {
        val major = CurriculumMajor(
            majorId = "test-nature",
            majorName = "测试专业",
            programType = "普通本科",
            verificationStatus = "verified",
            graduationMinCredits = "10",
            additiveModules = listOf(
                AdditiveCreditModule("专业基础课程", "4"),
                AdditiveCreditModule("通识选修课程", "2"),
                AdditiveCreditModule("科研训练", "4"),
            ),
            sourceId = "s",
            pdfPage = 1,
            startPdfPage = 1,
            endPdfPage = 1,
            detailRef = "d",
            detailStatus = "complete",
            courseCount = 2,
        )
        val detail = CurriculumMajorDetail(
            majorId = major.majorId,
            sourceId = "s",
            startPdfPage = 1,
            endPdfPage = 1,
            detailStatus = "complete",
            courseGroups = listOf(
                CurriculumCourseGroup(
                    groupId = "g1",
                    title = "专业基础课程",
                    scope = "major",
                    category = "foundation",
                    courses = listOf(CourseOffering("c1", "REQ1001", nameOverride = "石油工业概论", credits = "2", required = true)),
                ),
                CurriculumCourseGroup(
                    groupId = "g2",
                    title = "科研训练",
                    scope = "major",
                    category = "research_training",
                    courses = listOf(CourseOffering("c2", "RES1001", nameOverride = "科研方法训练", credits = "4", required = true)),
                ),
            ),
        )
        val generalElectives = GeneralElectiveCatalog(
            cohort = "2025",
            sourceId = "ge",
            sourceTitle = "通识",
            officialUrl = "https://jwc.upc.edu.cn/",
            checkedOn = "2026-12-03",
            snapshotNotice = "",
            modules = listOf(
                GeneralElectiveModule(
                    moduleId = "m1",
                    moduleName = "科学",
                    courses = listOf(GeneralElectiveCourse("GE1001", "石油工业概论", "2", pdfPage = 1)),
                ),
            ),
        )

        // With explicit 必修 nature, 石油工业概论 goes to 专业基础课程 instead of being killed by GE namesake.
        val reqProgress = calculateCurriculumProgress(
            major, detail, null, generalElectives, null,
            listOf(
                CurriculumGrade(null, "石油工业概论", BigDecimal("2"), "必修", CurriculumGradeOutcome.PASSED),
                CurriculumGrade("RES1001", "科研方法训练", BigDecimal("4"), "必修", CurriculumGradeOutcome.PASSED),
            ),
        )
        assertTrue(reqProgress.review.isEmpty())
        assertEquals(BigDecimal("2"), reqProgress.categories.first { it.name == "专业基础课程" }.earned)
        assertEquals(BigDecimal("4"), reqProgress.categories.first { it.name == "科研训练" }.earned)

        // With explicit 通识选修 nature, 石油工业概论 goes to 通识选修课程.
        val geProgress = calculateCurriculumProgress(
            major, detail, null, generalElectives, null,
            listOf(CurriculumGrade(null, "石油工业概论", BigDecimal("2"), "通识选修", CurriculumGradeOutcome.PASSED)),
        )
        assertTrue(geProgress.review.isEmpty())
        assertEquals(BigDecimal("2"), geProgress.categories.first { it.name == "通识选修课程" }.earned)
    }

    @Test
    fun `rebuilt curriculum assets pass integrity, english split, benyan completeness, and additive module checks`() {
        val dir = assetsDir()
        val index = json.decodeFromString<CurriculumIndex>(File(dir, "index.json").readText())
        val catalogObj = json.parseToJsonElement(File(dir, requireNotNull(index.courseCatalogFile)).readText()).jsonObject["courses"]!!.jsonObject

        // 1. Clean catalog names (no glued English or broken HTML entities)
        for ((code, arr) in catalogObj) {
            val zh = arr.jsonArray[0].jsonPrimitive.content
            assertFalse("Catalog $code still contains unescaped entity: $zh", zh.contains("&#") || zh.contains("&nbsp") || zh.contains("&quot"))
            assertFalse("Catalog $code still glued: $zh", zh.contains("Physical Education") || zh.contains("Graduation Project"))
        }

        // Verify key pure-Chinese lookup names exist in catalog
        val sportEntries = catalogObj.entries.filter { it.value.jsonArray[0].jsonPrimitive.content.contains("体育（4-1）") }
        assertTrue("Expected pure-Chinese 体育（4-1） in catalog", sportEntries.isNotEmpty())
        for ((code, pair) in sportEntries) {
            assertEquals("体育（4-1）", pair.jsonArray[0].jsonPrimitive.content)
        }

        var benyan2024MajorCourses = 0
        var benyan2025MajorCourses = 0
        var allMajorsCount = 0
        val targetsFound = mutableMapOf<String, CurriculumMajor>()

        for (cohort in index.cohorts) {
            for (col in cohort.colleges) {
                val shard = json.decodeFromString<CurriculumCollegeShard>(File(dir, col.shardFile).readText())
                val detailFile = File(dir, "details/${cohort.cohort}/${col.collegeId}.json")
                val detailShard = json.decodeFromString<CurriculumDetailShard>(detailFile.readText())
                val detailMap = detailShard.majors.associateBy { it.majorId }
                for (m in shard.majors) {
                    allMajorsCount++
                    val dm = detailMap.getValue(m.majorId)
                    val isBenyan = m.programType == "本研一体" || "本研" in m.majorName
                    if (cohort.cohort == "2024" && isBenyan) benyan2024MajorCourses += m.courseCount
                    if (cohort.cohort == "2025" && isBenyan) benyan2025MajorCourses += m.courseCount
                    if (m.majorName.contains("数力拔尖") || m.majorName == "能源储运类本研一体班" || (cohort.cohort == "2024" && m.majorName in setOf("地质学", "车辆工程", "市场营销", "法学"))) {
                        targetsFound["${cohort.cohort}:${m.majorName}"] = m
                    }
                    if (!(cohort.cohort == "2026" && col.collegeId == "sci" && m.majorName == "物理类")) {
                        assertTrue("${cohort.cohort} ${m.majorName} missing additiveModules", m.additiveModules.isNotEmpty())
                    }
                    for (g in dm.courseGroups) {
                        if (isBenyan && g.scope == "major") {
                            assertTrue("${m.majorId} has cat='other' in ${g.title}", g.category != "other")
                        }
                        for (off in g.courses) {
                            if ("专业必修" in g.title) {
                                assertTrue("${m.majorId} ${off.courseCode} required=false inside 专业必修", off.required)
                            }
                            val note = off.note.orEmpty()
                            assertFalse("${m.majorId} invalid 方向：公共课程", "方向：公共课程" in note)
                            assertFalse("${m.majorId} invalid 方向：专业课程", "方向：专业课程" in note)
                            assertFalse("${m.majorId} invalid 方向：不分方向", "方向：不分方向" in note)
                        }
                    }
                }
            }
        }

        assertEquals(316, allMajorsCount)
        assertTrue("2024 benyan major course count regressed: $benyan2024MajorCourses", benyan2024MajorCourses >= 1200)
        assertTrue("2025 benyan major course count regressed: $benyan2025MajorCourses", benyan2025MajorCourses >= 1400)
        assertTrue(targetsFound.getValue("2025:能源储运类本研一体班").additiveModules.isNotEmpty())
        assertTrue(targetsFound.getValue("2024:法学").additiveModules.any { "通识选修" in it.name })
        assertTrue(targetsFound.getValue("2025:数力拔尖班（实验）").additiveModules.any { "专业必修" in it.name })
    }
}
