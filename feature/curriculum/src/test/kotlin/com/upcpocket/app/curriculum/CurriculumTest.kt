package com.upcpocket.app.curriculum

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class CurriculumTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun assetsRoot(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("feature/curriculum/src/main/assets"),
        )
        return candidates.firstOrNull { File(it, "curriculum/index.json").exists() }
            ?: error("Cannot locate feature/curriculum/src/main/assets from ${File(".").absolutePath}")
    }

    private fun assetReader(): CurriculumAssetReader {
        val root = assetsRoot()
        return CurriculumAssetReader { rel ->
            File(root, rel).readText(Charsets.UTF_8)
        }
    }

    @Test
    fun realCurriculumAssetsPassDecimalConservationAndSourceTraceability() = runTest {
        val repo = CurriculumRepository(assetReader())
        val index = repo.loadIndex()
        assertEquals(1, index.schemaVersion)
        assertTrue(index.disclaimer.contains("教务处"))
        assertTrue(index.sources.isNotEmpty())
        assertTrue(index.cohorts.any { it.cohort == "2025" })
        assertTrue(index.cohorts.any { it.cohort == "2026" })

        val sourceById = index.sources.associateBy { it.sourceId }
        for (source in index.sources) {
            assertTrue("Invalid PDF URL: ${source.officialUrl}", isAllowedUpcHttpsUrl(source.officialUrl))
            source.sourcePageUrl?.let { pageUrl ->
                assertTrue("Invalid sourcePageUrl: $pageUrl", isAllowedUpcHttpsUrl(pageUrl))
            }
            assertEquals(64, source.pdfSha256.length)
            assertTrue(source.pageCount >= 1)
        }

        val seenMajorIds = mutableSetOf<String>()
        var totalMajors = 0

        for (cohort in index.cohorts) {
            assertTrue(cohort.colleges.isNotEmpty())
            for (college in cohort.colleges) {
                val shard = repo.loadCollegeShard(college.shardFile)
                assertEquals(cohort.cohort, shard.cohort)
                assertEquals(college.collegeId, shard.collegeId)
                assertEquals(college.majorCount, shard.majors.size)
                totalMajors += shard.majors.size

                for (major in shard.majors) {
                    assertTrue("Duplicate majorId ${major.majorId}", seenMajorIds.add(major.majorId))
                    val src = requireNotNull(sourceById[major.sourceId]) {
                        "Unknown sourceId=${major.sourceId}"
                    }
                    assertTrue(
                        "Out-of-bounds pdfPage=${major.pdfPage} for ${major.majorId} (max ${src.pageCount})",
                        major.pdfPage in 1..src.pageCount,
                    )
                    val jumpUrl = requireNotNull(buildOfficialPdfPageUrl(src, major.pdfPage))
                    assertTrue(jumpUrl.endsWith("#page=${major.pdfPage}"))

                    for (stat in major.nonAdditiveStats) {
                        assertFalse("nonAdditiveStat must not be includedInTotal", stat.includedInTotal)
                    }
                    major.secondClassroom?.let { sc ->
                        assertFalse("secondClassroom must not be includedInTotal", sc.includedInTotal)
                    }

                    if (major.verificationStatus == "verified") {
                        assertTrue(
                            "Verified major ${major.majorId} failed BigDecimal conservation",
                            CurriculumCreditFormat.isCreditConserved(major),
                        )
                    }
                }
            }
        }
        assertTrue("Expected >= 100 majors across 2025/2026, found $totalMajors", totalMajors >= 100)
    }

    @Test
    fun nullCreditsRenderAsPendingNeverZero() {
        assertEquals("待核对", CurriculumCreditFormat.formatValueOrPending(null))
        assertEquals("待核对", CurriculumCreditFormat.formatValueOrPending(""))
        assertEquals("166 学分", CurriculumCreditFormat.formatValueOrPending("166.0"))
        assertEquals("45.25 学分", CurriculumCreditFormat.formatValueOrPending("45.250"))
        assertNotEquals("0 学分", CurriculumCreditFormat.formatValueOrPending(null))

        val missingCreditsMajor = CurriculumMajor(
            majorId = "test-null-credits",
            majorName = "测试待核对专业",
            programType = "普通本科",
            graduationMinCredits = null,
            verificationStatus = "needs_review",
            verificationNote = "待进一步核对",
            additiveModules = listOf(AdditiveCreditModule(name = "通识必修课程", minCredits = null)),
            nonAdditiveStats = listOf(NonAdditiveCreditStat(name = "实践教学", credits = "40", includedInTotal = false)),
            secondClassroom = SecondClassroomRule(minCredits = null, includedInTotal = false, ruleText = "按学校细则审核"),
            sourceId = "2026_pe",
            pdfPage = 5,
        )
        val entry = CurriculumMajorEntry(
            cohort = "2026",
            cohortLabel = "2026 级",
            collegeId = "pe",
            collegeName = "石油工程学院",
            major = missingCreditsMajor,
        )

        composeRule.setContent {
            MaterialTheme {
                MajorCreditDetailView(
                    entry = entry,
                    source = CurriculumSource(
                        sourceId = "2026_pe",
                        cohort = "2026",
                        title = "测试官方 PDF",
                        officialUrl = "https://pe.upc.edu.cn/test.pdf",
                        pdfSha256 = "0".repeat(64),
                        pageCount = 20,
                        checkedOn = "2026-12-02",
                    ),
                    disclaimer = "以教务处最新公开文本及本人教务系统执行计划为准",
                    onOpenUrl = {},
                )
            }
        }

        composeRule.onNodeWithTag("curriculum_graduation_credits").assertTextEquals("待核对")
        composeRule.onNodeWithText("打开官方 PDF（PDF 第 5 页）").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("以教务处最新公开文本及本人教务系统执行计划为准").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun curriculumScreenSupportsCohortSwitchSearchAndDrillDown() = runTest {
        val repo = CurriculumRepository(
            assetReader = assetReader(),
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val index = repo.loadIndex()

        composeRule.setContent {
            MaterialTheme {
                CurriculumScreen(
                    index = index,
                    repository = repo,
                    onBack = {},
                )
            }
        }

        // Starts on 2026 级
        composeRule.onNodeWithText("2026 级").assertIsDisplayed()
        composeRule.onNodeWithText("2025 级").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2025 级覆盖说明").assertIsDisplayed()

        // Cross-cohort search finds majors cleanly
        composeRule.onNodeWithTag("curriculum_search_field").performTextInput("资源勘查工程")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("2026 级 · 地球科学与技术学院", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("2026 级 · 地球科学与技术学院", substring = true)
            .onFirst()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_graduation_credits").assertIsDisplayed()
        composeRule.onNodeWithText("课程模块学分构成（计入毕业总学分）").performScrollTo().assertIsDisplayed()
        assertEquals(BigDecimal("166").compareTo(BigDecimal("166.0")), 0)
    }
}
