package com.upcpocket.app.curriculum

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class CurriculumTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun resolveMovedMajorUsesSameCohortSummaryShardsAndPreservesTargetIdentity() = runTest {
        val reads = mutableListOf<String>()
        val index = """{"schemaVersion":2,"dataVersion":"fixture","checkedOn":"","disclaimer":"","sources":[],"cohorts":[{"cohort":"2024","label":"2024级","coverageType":"full","coverageNote":"","colleges":[{"collegeId":"old","collegeName":"旧学院","shardFile":"old.json","majorCount":0},{"collegeId":"new","collegeName":"新学院","shardFile":"new.json","majorCount":1}]},{"cohort":"2025","label":"2025级","coverageType":"full","coverageNote":"","colleges":[{"collegeId":"other","collegeName":"其他","shardFile":"other.json","majorCount":0}]}]}"""
        val empty = """{"cohort":"2024","collegeId":"old","collegeName":"旧学院","majors":[]}"""
        val moved = """{"cohort":"2024","collegeId":"new","collegeName":"新学院","majors":[{"majorId":"stable-id","majorName":"专业","programType":"本科","verificationStatus":"verified","sourceId":"source","pdfPage":1,"detailRef":"details/major.json","detailStatus":"complete"}]}"""
        fun repository() = CurriculumRepository(CurriculumAssetReader { path ->
            reads.add(path)
            when (path) {
                "curriculum/index.json" -> index
                "curriculum/old.json" -> empty
                "curriculum/new.json" -> moved
                else -> error("Unexpected asset read: $path")
            }
        }, Dispatchers.Unconfined, Dispatchers.Unconfined)

        val current = repository().resolveMajor("2024", "new", "stable-id")!!
        assertEquals("新学院", current.collegeName)
        assertEquals(listOf("curriculum/index.json", "curriculum/new.json"), reads)
        reads.clear()
        val repo = repository()
        val restored = repo.resolveMajor("2024", "old", "stable-id")!!
        assertEquals(current, restored)
        assertEquals(listOf("curriculum/index.json", "curriculum/old.json", "curriculum/new.json"), reads)
        val oldTarget = CurriculumTarget("2024", "old", "stable-id", "direction-a")
        assertTrue(oldTarget.matches(restored))
        assertEquals("direction-a", oldTarget.takeIf { it.matches(restored) }?.directionCode)
        assertFalse(oldTarget.copy(cohort = "2025").matches(restored))
        assertFalse(oldTarget.copy(majorId = "other").matches(restored))
        repo.resolveMajor("2024", "old", "stable-id")
        assertEquals(3, reads.size)
        assertEquals(null, repo.resolveMajor("2023", "old", "stable-id"))
    }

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
    fun progressReviewIsCollapsedAndExpandsToItsActualItems() {
        val repo = CurriculumRepository(assetReader())
        val major = kotlinx.coroutines.runBlocking {
            repo.loadCollegeShard("2024/computer.json").majors.first { it.majorName == "计算机科学与技术" && it.programType == "普通本科" }
        }
        val target = CurriculumTarget("2024", "computer", major.majorId)
        val sample = CurriculumGrade(null, "示例待核课程", java.math.BigDecimal("1"), null, CurriculumGradeOutcome.REVIEW)
        val presenter = CurriculumProgressPresenter(repo, null)
        composeRule.setContent {
            MaterialTheme { presenter.SummaryContent(target, CurriculumGradeCache.Ready(listOf(sample), false), {}, false) }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("未归类 / 待核对（1 门）›").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("示例待核课程 · 1 学分").assertDoesNotExist()
        composeRule.onNodeWithText("未归类 / 待核对（1 门）›").performClick()
        composeRule.onNodeWithText("示例待核课程 · 1 学分").assertExists()
    }

    @Test
    fun progressReviewManualAssignmentSavesAndUpdatesPersistedFlow() {
        val repo = CurriculumRepository(assetReader())
        val (collegeId, major) = kotlinx.coroutines.runBlocking {
            repo.loadIndex().cohorts.first { it.cohort == "2024" }.colleges
                .firstNotNullOf { entry ->
                    repo.loadCollegeShard("2024/${entry.collegeId}.json").majors
                        .firstOrNull { it.majorName.contains("化学化工类") && it.programType == "本研一体" }
                        ?.let { entry.collegeId to it }
                }
        }
        val target = CurriculumTarget("2024", collegeId, major.majorId)
        val sample = CurriculumGrade("MGMT001", "管理学基础", java.math.BigDecimal("2"), null, CurriculumGradeOutcome.PASSED)
        val assignments = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())
        val saved = mutableListOf<Triple<String, String, String?>>()
        val links = CurriculumProgressLinks(
            kotlinx.coroutines.flow.MutableStateFlow(target),
            {},
            { CurriculumGradeCache.Ready(listOf(sample), false) },
            { null },
            manualAssignments = assignments,
            saveManualAssignment = { t, courseKey, moduleKey ->
                saved += Triple(courseKey, t.majorId, moduleKey)
                val next = assignments.value.toMutableMap()
                val bucket = next[t.progressStorageKey()].orEmpty().toMutableMap()
                if (moduleKey == null) bucket.remove(courseKey) else bucket[courseKey] = moduleKey
                if (bucket.isEmpty()) next.remove(t.progressStorageKey()) else next[t.progressStorageKey()] = bucket
                assignments.value = next
            },
        )
        val presenter = CurriculumProgressPresenter(repo, links)
        composeRule.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    presenter.SummaryContent(target, CurriculumGradeCache.Ready(listOf(sample), false), {}, false)
                }
            }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("未归类 / 待核对（1 门）›").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("未归类 / 待核对（1 门）›").performScrollTo().performClick()
        composeRule.onNodeWithText("手动归类").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("本科阶段必修课程") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(hasText("本科阶段必修课程") and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntil(5_000) { saved.isNotEmpty() }
        composeRule.runOnIdle {
            assertEquals(1, saved.size)
            assertEquals("under_required", saved.single().third)
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("已手动归类（1 门）⌄").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun targetDetailShowsClearWithoutSelfNavigation() {
        val repo = CurriculumRepository(assetReader())
        val major = kotlinx.coroutines.runBlocking { repo.loadCollegeShard("2024/computer.json").majors.first() }
        val target = CurriculumTarget("2024", "computer", major.majorId)
        var clears = 0
        val links = CurriculumProgressLinks(kotlinx.coroutines.flow.MutableStateFlow(target), {}, { CurriculumGradeCache.Missing }, { null }, { clears++ })
        val presenter = CurriculumProgressPresenter(repo, links)
        composeRule.setContent { MaterialTheme { presenter.SummaryContent(target, CurriculumGradeCache.Missing, {}, false) } }
        composeRule.onNodeWithText("查看目标方案").assertDoesNotExist()
        composeRule.onNodeWithText("清除目标").performClick()
        composeRule.runOnIdle { assertEquals(1, clears) }
    }

    @Test
    fun official2023DetailShowsGeneralElectivesWithoutAMajorCourseGroup() = runTest {
        val repo = CurriculumRepository(assetReader(), Dispatchers.Unconfined, Dispatchers.Unconfined)
        val major = repo.loadCollegeShard("2023/pe.json").majors.first { it.majorName == "石油工程" }
        val detail = requireNotNull(repo.loadMajorDetail(major))
        assertFalse(detail.courseGroups.any { it.category == "general_elective" })
        val entry = requireNotNull(repo.resolveMajor("2023", "pe", major.majorId))
        val source = repo.loadIndex().sources.single { it.sourceId == major.sourceId }

        composeRule.setContent {
            MaterialTheme { MajorDetailWorkspace(entry, source, "", repo, {}) }
        }
        val detailList = composeRule.onNodeWithTag("curriculum_detail_lazy_column")
        detailList.performScrollToNode(hasTestTag("curriculum_ge_expand_button"))
        composeRule.onNodeWithTag("curriculum_ge_expand_button").performClick()
        detailList.performScrollToNode(hasText("国际交流与全球视野 (35)"))
        composeRule.onNodeWithText("国际交流与全球视野 (35)").performClick()
        detailList.performScrollToNode(hasText("国际交流与全球视野（35 门）"))
        composeRule.onNodeWithText("国际交流与全球视野（35 门）").assertIsDisplayed()
        detailList.performScrollToNode(hasText("新闻英语"))
        composeRule.onNodeWithText("新闻英语").assertIsDisplayed()
    }

    @Test
    fun official2023CoursesPreserveSeriesAndCountAcrossVerifiedDirections() = runTest {
        val repo = CurriculumRepository(assetReader())
        suspend fun load(college: String, name: String): Pair<CurriculumMajor, CurriculumMajorDetail> {
            val major = repo.loadCollegeShard("2023/$college.json").majors.single { it.majorName == name }
            return major to requireNotNull(repo.loadMajorDetail(major))
        }
        fun CurriculumMajorDetail.course(code: String): CourseOffering =
            courseGroups.flatMap { it.courses }.single { it.courseCode == code }
        fun grade(code: String) = CurriculumGrade(code, code, java.math.BigDecimal("2"), "选修", CurriculumGradeOutcome.PASSED)

        val (materials, materialsDetail) = load("mse", "材料成型及控制工程")
        assertEquals(
            mapOf("A" to "焊接工艺及质量控制", "B" to "高效焊接与智能焊接"),
            materialsDetail.directions.associate { it.code to it.name },
        )
        val series = materialsDetail.course("SCC210421020")
        val common = materialsDetail.course("MAT220431020")
        assertTrue(series.directionCodes.isEmpty())
        assertTrue(series.note.orEmpty().contains("工程力学及数学系列"))
        assertTrue(common.directionCodes.isEmpty())
        assertTrue(common.note.orEmpty().contains("专业公选课"))
        val materialsProgress = calculateCurriculumProgress(
            materials, materialsDetail, null, null, "A", listOf(grade("SCC210421020"), grade("MAT220431020")),
        )
        assertEquals("4", materialsProgress.categories.single { it.name == "选修课程" }.earned.toPlainString())
        assertTrue(materialsProgress.review.isEmpty())

        val (_, electronics) = load("ocean", "电子信息工程")
        assertEquals(
            mapOf("A" to "信号与信息处理方向", "B" to "电子系统设计方向"),
            electronics.directions.associate { it.code to it.name },
        )
        assertEquals(listOf("A"), electronics.course("OSI225621020").directionCodes)
        assertEquals(listOf("B"), electronics.course("OSI320121020").directionCodes)

        val (automation, automationDetail) = load("auto", "自动化")
        assertEquals(listOf("A"), automationDetail.course("CTL120921020").directionCodes)
        assertEquals(listOf("B"), automationDetail.course("CTL124421020").directionCodes)
        val automationProgress = calculateCurriculumProgress(
            automation, automationDetail, null, null, "A", listOf(grade("CTL120921020"), grade("CTL124421020")),
        )
        assertEquals("4", automationProgress.categories.single { it.name == "选修课程" }.earned.toPlainString())
        assertTrue(automationProgress.review.isEmpty())
    }

    @Test
    fun targetDetailInitialDirectionSelectsTheCourseFilter() {
        val repo = CurriculumRepository(assetReader())
        val entry = kotlinx.coroutines.runBlocking {
            val major = repo.loadCollegeShard("2026/geori.json").majors.first { it.majorName == "资源勘查工程" && it.programType == "普通本科" }
            requireNotNull(repo.resolveMajor("2026", "geori", major.majorId))
        }
        composeRule.setContent {
            MaterialTheme { MajorDetailWorkspace(entry, null, "", repo, {}, initialDirection = "A") }
        }
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("学期/方向").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("学期/方向").performClick()
        composeRule.onAllNodesWithText("A·", substring = true).onFirst().assertIsSelected()
    }

    @Test
    fun curriculumHomeViewTargetCarriesItsDirectionToDetail() {
        val repo = CurriculumRepository(assetReader())
        val (index, entry) = kotlinx.coroutines.runBlocking {
            val index = repo.loadIndex()
            val major = repo.loadCollegeShard("2026/geori.json").majors.first { it.majorName == "资源勘查工程" && it.programType == "普通本科" }
            index to requireNotNull(repo.resolveMajor("2026", "geori", major.majorId))
        }
        val target = CurriculumTarget("2026", "geori", entry.major.majorId, "A")
        val links = CurriculumProgressLinks(kotlinx.coroutines.flow.MutableStateFlow(target), {}, { CurriculumGradeCache.Missing }, { null })
        val presenter = CurriculumProgressPresenter(repo, links)
        composeRule.setContent { MaterialTheme { CurriculumScreen(index, repo, {}, links, presenter) } }
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("查看目标方案").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("查看目标方案").performClick()
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("学期/方向").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("学期/方向").performClick()
        composeRule.onAllNodesWithText("A·", substring = true).onFirst().assertIsSelected()
    }

    @Test
    fun realCurriculumAssetsPassV2SchemaConservationCatalogAnd6Regressions() = runTest {
        val repo = CurriculumRepository(assetReader())
        val index = repo.loadIndex()
        assertEquals(2, index.schemaVersion)
        assertTrue(index.disclaimer.contains("教务处"))
        assertNotNull(index.courseCatalogFile)
        assertTrue(index.generalElectiveFiles.containsKey("2024"))
        assertTrue(index.generalElectiveFiles.containsKey("2025"))
        assertTrue(index.generalElectiveFiles.containsKey("2026"))
        assertTrue(index.sources.isNotEmpty())

        val catalog = repo.loadCourseCatalog()
        assertTrue("Expected >= 3500 shared course codes", catalog.courses.size >= 3500)

        val ge2024 = requireNotNull(repo.loadGeneralElectives("2024"))
        val ge2025 = requireNotNull(repo.loadGeneralElectives("2025"))
        val ge2026 = requireNotNull(repo.loadGeneralElectives("2026"))
        assertTrue(ge2024.snapshotNotice.contains("教务系统"))
        assertTrue(ge2025.snapshotNotice.contains("教务系统"))
        assertTrue(ge2026.snapshotNotice.contains("教务系统"))
        assertEquals(5, ge2024.modules.size)
        assertEquals(5, ge2025.modules.size)
        assertEquals(5, ge2026.modules.size)
        assertTrue(ge2024.modules.sumOf { it.courses.size } >= 300)
        assertTrue(ge2025.modules.sumOf { it.courses.size } >= 300)
        assertTrue(ge2026.modules.sumOf { it.courses.size } >= 280)

        val ge2023 = requireNotNull(repo.loadGeneralElectives("2023"))
        assertTrue("Invalid 2023 GE URL: ${ge2023.officialUrl}", isAllowedUpcHttpsUrl(ge2023.officialUrl))
        assertEquals(listOf(60, 56, 35, 127, 32), ge2023.modules.map { it.courses.size })
        assertEquals("国际交流与全球视野", ge2023.modules[2].moduleName)
        val calligraphy = ge2023.modules[0].courses.first { it.courseCode == "SHL222831020" }
        assertTrue(calligraphy.isCore20)
        assertEquals("核心课程 · 艺术课程", calligraphy.note)
        assertTrue(ge2023.modules[0].courses.any { it.courseCode == "ETC020731015" && it.pdfPage == 20 })
        assertTrue(ge2023.modules[1].courses.any { it.courseCode == "MRX420431020" && it.pdfPage == 21 })
        assertTrue(ge2023.modules[3].courses.any { it.courseCode == "GEO123631020" && it.pdfPage == 22 })

        val sourceById = index.sources.associateBy { it.sourceId }
        for (source in index.sources) {
            if (source.officialUrl != null) {
                assertTrue("Invalid PDF URL: ${source.officialUrl}", isAllowedUpcHttpsUrl(source.officialUrl))
                assertEquals(64, source.pdfSha256.length)
            } else {
                assertFalse(
                    "Supplemental source ${source.sourceId} without officialUrl must declare sourceEdition",
                    source.sourceEdition.isNullOrBlank(),
                )
            }
            if (source.sourceId == "2023_official") {
                assertFalse(source.sourceEdition.isNullOrBlank())
                assertEquals(754, source.pageCount)
            }
            source.sourcePageUrl?.let { pageUrl ->
                assertTrue("Invalid sourcePageUrl: $pageUrl", isAllowedUpcHttpsUrl(pageUrl))
            }
            assertTrue(source.pageCount >= 1)
        }

        val seenMajorIds = mutableSetOf<String>()
        val loadedAll = mutableListOf<Triple<String, CurriculumMajor, CurriculumMajorDetail>>()

        for (cohort in index.cohorts) {
            assertTrue(cohort.colleges.isNotEmpty())
            for (ext in cohort.externalLinks) {
                assertTrue("Invalid ext URL: ${ext.officialUrl}", isAllowedUpcHttpsUrl(ext.officialUrl))
            }
            for (college in cohort.colleges) {
                val shard = repo.loadCollegeShard(college.shardFile)
                assertEquals(cohort.cohort, shard.cohort)
                assertEquals(college.collegeId, shard.collegeId)
                assertEquals(college.majorCount, shard.majors.size)

                for (major in shard.majors) {
                    assertTrue("Duplicate majorId ${major.majorId}", seenMajorIds.add(major.majorId))
                    val src = requireNotNull(sourceById[major.sourceId]) {
                        "Unknown sourceId=${major.sourceId}"
                    }
                    assertTrue(
                        "Out-of-bounds pdfPage=${major.startPdfPage} for ${major.majorId} (max ${src.pageCount})",
                        major.startPdfPage in 1..src.pageCount,
                    )
                    if (src.officialUrl != null) {
                        val jumpUrl = requireNotNull(buildOfficialPdfPageUrl(src, major.startPdfPage))
                        assertTrue(jumpUrl.endsWith("#page=${major.startPdfPage}"))
                    } else {
                        assertEquals(null, buildOfficialPdfPageUrl(src, major.startPdfPage))
                    }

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

                    val detail = requireNotNull(repo.loadMajorDetail(major)) {
                        "Missing detail shard for ${major.majorId}"
                    }
                    for (group in detail.courseGroups) {
                        for (offering in group.courses) {
                            offering.courseCode?.let { code ->
                                assertTrue(
                                    "Code $code missing in shared catalog",
                                    catalog.courses.containsKey(code),
                                )
                            }
                        }
                    }
                    loadedAll.add(Triple(cohort.cohort, major, detail))
                }
            }
        }
        assertEquals(248, loadedAll.count { it.first != "2023" })
        assertEquals(69, loadedAll.count { it.first == "2023" })
        val petroleum2023 = loadedAll.first { (cohort, major, _) -> cohort == "2023" && major.majorName == "石油工程" }.second
        assertEquals("172", petroleum2023.graduationMinCredits)
        assertEquals(85, petroleum2023.startPdfPage)
        val software2023 = loadedAll.first { (cohort, major, _) ->
            cohort == "2023" && major.majorName == "软件工程"
        }.second
        assertEquals("verified", software2023.verificationStatus)
        assertEquals("32.5", software2023.additiveModules.first { it.name == "选修课程" }.minCredits)

        fun findMajor(cohort: String, nameSub: String, ptype: String? = null): Pair<CurriculumMajor, CurriculumMajorDetail> {
            val match = loadedAll.firstOrNull { (c, m, _) ->
                c == cohort && nameSub in m.majorName && (ptype == null || m.programType == ptype)
            } ?: error("Cannot find ($cohort, $nameSub, $ptype)")
            return match.second to match.third
        }

        for ((name, expected) in listOf("电子信息工程" to "30", "软件工程" to "32.5")) {
            val (major, detail) = findMajor("2023", name, "普通本科")
            assertTrue("$name credit summary should be verified", CurriculumCreditFormat.isVerified(major))
            val progress = calculateCurriculumProgress(major, detail, catalog, ge2023, null, emptyList())
            val elective = progress.categories.single { it.name == "选修课程" }
            assertEquals("$name elective requirement", expected, elective.required?.toPlainString())
        }

        // Regression 1: 2026 Computer Science
        val (_, csDetail) = findMajor("2026", "计算机科学与技术", "普通本科")
        val csMajorCodes = csDetail.courseGroups.filter { it.scope == "major" }
            .flatMap { it.courses }.mapNotNull { it.courseCode }.toSet()
        assertTrue("2026 CS expected >= 84 major coded courses, got ${csMajorCodes.size}", csMajorCodes.size >= 84)
        assertTrue(
            csDetail.courseGroups.flatMap { it.courses }.any {
                it.courseCode == "CST220311080" && it.credits == "8" && it.weeksText == "16周" && "8" in it.semesters
            },
        )
        val csMinor = csDetail.courseGroups.first { it.scope == "minor" }
        assertEquals("45", csMinor.minCredits)
        assertEquals(26, csMinor.courses.size)

        // Regression 2: 2026 Software Engineering retains 81.5 vs 18.5 conflict
        val (seMajor, seDetail) = findMajor("2026", "软件工程")
        assertEquals("needs_review", seMajor.verificationStatus)
        assertTrue(seDetail.conflicts.any { it.summaryValue == "81.5" && it.detailValue == "18.5" })

        // Regression 3: 2026 Resource Exploration Engineering
        val (_, resDetail) = findMajor("2026", "资源勘查工程", "普通本科")
        val resMajorCodes = resDetail.courseGroups.filter { it.scope == "major" }
            .flatMap { it.courses }.mapNotNull { it.courseCode }.toSet()
        assertTrue("2026 Res expected >= 94 major coded courses, got ${resMajorCodes.size}", resMajorCodes.size >= 94)
        assertEquals(listOf("A", "B", "C", "D"), resDetail.directions.map { it.code })
        assertEquals("11.5", resDetail.courseGroups.first { it.category == "major_elective" }.minCredits)

        // Regression 4: 2026 Petroleum Engineering ord startPdfPage=8 & Benyan M stage separation
        val (peOrd, _) = findMajor("2026", "石油工程", "普通本科")
        assertEquals(8, peOrd.startPdfPage)
        val (peBy, peByDetail) = findMajor("2026", "石油工程类（未来本研")
        assertTrue(peBy.trackRules.any { "156.5" in it })
        assertTrue(peBy.trackRules.any { "157" in it })
        assertTrue(
            peByDetail.courseGroups.filter { it.scope == "postgrad" }
                .flatMap { it.courses }
                .any { it.courseCode == "SCC252411020" && it.stage == "M" && "6" in it.semesters },
        )
        assertFalse(
            peByDetail.courseGroups.filter { it.scope == "major" }
                .flatMap { it.courses }
                .any { it.courseCode == "SCC252411020" },
        )

        // Regression 5: 2025 Architecture 5-year, >= 97 courses, sem 9/10 & S1..S4
        val (archMajor, archDetail) = findMajor("2025", "建筑学")
        assertEquals("5年", archMajor.studyYears)
        val archCodes = archDetail.courseGroups.filter { it.scope == "major" }
            .flatMap { it.courses }.mapNotNull { it.courseCode }.toSet()
        assertTrue(archCodes.size >= 97)
        val archSems = archDetail.courseGroups.flatMap { it.courses }.flatMap { it.semesters }.toSet()
        assertTrue(setOf("9", "10", "S1", "S2", "S3", "S4").all { it in archSems })

        // Regression 6: Carbon note + Music verified + 2026 Huicui externalLink
        val (_, carbonDetail) = findMajor("2026", "碳储科学与工程")
        assertTrue(
            carbonDetail.courseGroups.flatMap { it.courses }.any {
                it.courseCode == "SPE111411020" && it.needsReview && it.note.orEmpty().contains("记得修改2027")
            },
        )
        val (musicMajor, musicDetail) = findMajor("2026", "音乐学")
        assertEquals("verified", musicMajor.verificationStatus)
        assertEquals(listOf("A", "B", "C"), musicDetail.directions.map { it.code })
        val cohort2026 = index.cohorts.first { it.cohort == "2026" }
        assertEquals(14, cohort2026.colleges.size)
        assertTrue(cohort2026.externalLinks.any { it.collegeId == "huicui" && isAllowedUpcHttpsUrl(it.officialUrl) })

        // Regression 7: 2024 cohort & newly added 2026 colleges (mse/ocean/sci/sem)
        val cohort2024 = index.cohorts.first { it.cohort == "2024" }
        assertEquals(14, cohort2024.colleges.size)
        val (cs2024Major, cs2024Detail) = findMajor("2024", "计算机科学与技术", "普通本科")
        assertEquals("verified", cs2024Major.verificationStatus)
        assertTrue(cs2024Detail.courseGroups.flatMap { it.courses }.isNotEmpty())
        val (chemicalCombined, chemicalDetail) = findMajor("2024", "化学化工类", "本研一体")
        assertEquals(2, calculateCurriculumProgress(chemicalCombined, chemicalDetail, null, null, null, emptyList()).categories.size)
        assertEquals(6, calculateCurriculumProgress(cs2024Major, cs2024Detail, null, null, null, emptyList()).categories.size)

        val (mse2026Major, _) = findMajor("2026", "材料科学与工程", "普通本科")
        assertEquals("verified", mse2026Major.verificationStatus)
        val (eim2025Major, eim2025Detail) = findMajor("2025", "电子信息材料", "普通本科")
        assertEquals("verified", eim2025Major.verificationStatus)
        assertEquals("080421T", eim2025Major.majorCode)
        assertEquals("166", eim2025Major.graduationMinCredits)
        assertEquals(85, eim2025Major.courseCount)
        val eim2025Courses = eim2025Detail.courseGroups.flatMap { it.courses }
        assertEquals(10, eim2025Courses.count { it.isCore })
        assertTrue(eim2025Courses.any { it.courseCode == "SEM234311020" && it.semesters == listOf("3") })
        val eimAiDesign = eim2025Courses.single { it.courseCode == "MAT602011020" }
        assertTrue(catalog.resolveName(eimAiDesign.courseCode, eimAiDesign.nameOverride, eimAiDesign.englishNameOverride).first.contains("人工智能+"))
        assertEquals(6, calculateCurriculumProgress(eim2025Major, eim2025Detail, catalog, ge2025, null, emptyList()).categories.size)
        val (ocean2026Major, _) = findMajor("2026", "测绘工程", "普通本科")
        assertEquals("verified", ocean2026Major.verificationStatus)
    }

    @Test
    fun outerSearchReadsZeroDetailsAndDetailLruAndRetryBehaveSafely() = runTest {
        val delegate = assetReader()
        val detailReads = AtomicInteger(0)
        val catalogReads = AtomicInteger(0)
        val geReads = AtomicInteger(0)
        val failDetailOnce = AtomicInteger(1)

        val countingReader = CurriculumAssetReader { path ->
            when {
                path.startsWith("curriculum/details/") -> {
                    if (failDetailOnce.getAndDecrement() == 1) {
                        throw IOException("Transient read error on $path")
                    }
                    detailReads.incrementAndGet()
                }
                path.endsWith("course_catalog.json") -> catalogReads.incrementAndGet()
                path.startsWith("curriculum/general_electives/") -> geReads.incrementAndGet()
            }
            delegate.readText(path)
        }

        val repo = CurriculumRepository(
            assetReader = countingReader,
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
            detailShardCacheCapacity = 2,
        )

        val index = repo.loadIndex()
        val computerCollege = index.cohorts.first { it.cohort == "2026" }.colleges.first { it.collegeId == "computer" }
        val shard = repo.loadCollegeShard(computerCollege.shardFile)
        val results = repo.searchMajors("计算机")
        assertTrue(results.isNotEmpty())
        assertEquals(0, detailReads.get())
        assertEquals(0, catalogReads.get())
        assertEquals(0, geReads.get())

        val csMajor = shard.majors.first { "计算机科学与技术" in it.majorName && it.programType == "普通本科" }
        val transientFailed = runCatching { repo.loadMajorDetail(csMajor) }.exceptionOrNull()
        assertTrue(transientFailed is IOException)
        val loadedCs = requireNotNull(repo.loadMajorDetail(csMajor))
        assertEquals(csMajor.majorId, loadedCs.majorId)
        assertEquals(1, detailReads.get())

        // Repeat read hits LRU cache (still 1)
        repo.loadMajorDetail(csMajor)
        assertEquals(1, detailReads.get())

        // Load two more distinct detail shards -> evicts first (capacity = 2)
        val peMajor = repo.loadCollegeShard("2026/pe.json").majors.first()
        val cjMajor = repo.loadCollegeShard("2026/cj.json").majors.first()
        repo.loadMajorDetail(peMajor)
        repo.loadMajorDetail(cjMajor)
        assertEquals(3, detailReads.get())

        // Reading csMajor again misses cache because capacity=2 evicted it
        repo.loadMajorDetail(csMajor)
        assertEquals(4, detailReads.get())
    }

    @Test
    fun rapidMajorSwitchCancellationDoesNotPolluteState() = runTest {
        val delegate = assetReader()
        val slowReader = CurriculumAssetReader { path ->
            if (path == "curriculum/details/2026/pe.json") {
                Thread.sleep(60)
            }
            delegate.readText(path)
        }
        val repo = CurriculumRepository(assetReader = slowReader)
        val peMajor = repo.loadCollegeShard("2026/pe.json").majors.first()
        val csMajor = repo.loadCollegeShard("2026/computer.json").majors.first()

        var latestVisibleMajorId: String? = null
        val job1 = launch(Dispatchers.IO) {
            val d = repo.loadMajorDetail(peMajor)
            latestVisibleMajorId = d?.majorId
        }
        delay(10)
        job1.cancelAndJoin()
        val csLoaded = async(Dispatchers.IO) { repo.loadMajorDetail(csMajor) }.await()
        latestVisibleMajorId = csLoaded?.majorId
        assertEquals(csMajor.majorId, latestVisibleMajorId)
    }

    @Test
    fun nullCreditsRenderAsPendingNeverZero() {
        assertEquals("待核对", CurriculumCreditFormat.formatValueOrPending(null))
        assertEquals("待核对", CurriculumCreditFormat.formatValueOrPending(""))
        assertEquals("166 学分", CurriculumCreditFormat.formatValueOrPending("166.0"))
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
            startPdfPage = 5,
            endPdfPage = 10,
            detailRef = null,
            detailStatus = "summary_only",
        )
        val entry = CurriculumMajorEntry(
            cohort = "2026",
            cohortLabel = "2026 级",
            collegeId = "pe",
            collegeName = "石油工程学院",
            major = missingCreditsMajor,
        )
        val repo = CurriculumRepository(assetReader = assetReader())

        composeRule.setContent {
            MaterialTheme {
                MajorDetailWorkspace(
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
                    repository = repo,
                    onOpenUrl = {},
                )
            }
        }

        composeRule.onNodeWithTag("curriculum_graduation_credits").assertTextEquals("待核对")
        composeRule.onNodeWithTag("curriculum_tab_prose").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("打开官方 PDF（PDF 第 5 页）").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("以教务处最新公开文本及本人教务系统执行计划为准").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun backDuringRestoredDetailLookupDoesNotReopenDetail() = runTest {
        val initial = CurriculumRepository(assetReader(), Dispatchers.Unconfined, Dispatchers.Unconfined)
        val index = initial.loadIndex()
        var repository by mutableStateOf(initial)
        var hostBackCount = 0
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MaterialTheme { CurriculumScreen(index = index, repository = repository, onBack = { hostBackCount++ }) }
        }
        composeRule.onNodeWithTag("curriculum_search_field").performTextInput("计算机科学与技术")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true).onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertIsDisplayed()

        val reads = AtomicInteger()
        val delegate = assetReader()
        fun delayedRepository() = CurriculumRepository(
            CurriculumAssetReader { path -> reads.incrementAndGet(); delegate.readText(path) },
            StandardTestDispatcher(testScheduler), Dispatchers.Unconfined,
        )
        composeRule.runOnIdle { repository = delayedRepository() }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        assertEquals(0, reads.get())
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("返回").performClick()
        composeRule.waitForIdle()
        assertEquals(0, hostBackCount)
        repeat(4) { advanceUntilIdle(); composeRule.waitForIdle() }
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertDoesNotExist()
        composeRule.onNodeWithTag("curriculum_search_field").assertTextContains("计算机科学与技术")
    }

    @Test
    fun changedSearchDuringRestoredLookupDoesNotReopenDetail() = runTest {
        val initial = CurriculumRepository(assetReader(), Dispatchers.Unconfined, Dispatchers.Unconfined)
        val index = initial.loadIndex()
        var repository by mutableStateOf(initial)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MaterialTheme { CurriculumScreen(index = index, repository = repository, onBack = {}) }
        }
        composeRule.onNodeWithTag("curriculum_search_field").performTextInput("计算机科学与技术")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true).onFirst().performClick()
        composeRule.waitForIdle()
        val reads = AtomicInteger()
        val delegate = assetReader()
        fun delayedRepository() = CurriculumRepository(
            CurriculumAssetReader { path -> reads.incrementAndGet(); delegate.readText(path) },
            StandardTestDispatcher(testScheduler), Dispatchers.Unconfined,
        )
        // First verify the paused dispatcher can complete a normal restoration.
        composeRule.runOnIdle { repository = delayedRepository() }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        assertEquals(0, reads.get())
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertDoesNotExist()
        repeat(6) { advanceUntilIdle(); composeRule.waitForIdle() }
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertIsDisplayed()
        assertTrue(reads.get() > 0)

        reads.set(0)
        composeRule.runOnIdle { repository = delayedRepository() }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        assertEquals(0, reads.get())
        composeRule.onNodeWithTag("curriculum_search_field").performTextClearance()
        composeRule.onNodeWithTag("curriculum_search_field").performTextInput("新的搜索")
        repeat(6) { advanceUntilIdle(); composeRule.waitForIdle() }
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertDoesNotExist()
        composeRule.onNodeWithTag("curriculum_search_field").assertTextContains("新的搜索")
    }

    @Test
    fun curriculumScreenSupports4TabsCourseSearchAndGeneralElectives() = runTest {
        val repo = CurriculumRepository(
            assetReader = assetReader(),
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val index = repo.loadIndex()

        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MaterialTheme {
                CurriculumScreen(
                    index = index,
                    repository = repo,
                    onBack = {},
                )
            }
        }

        // Outer cohort switch (2026 -> 2025 -> 2024)
        composeRule.onNodeWithText("2026 级").assertIsDisplayed()
        composeRule.onNodeWithText("2025 级").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2025 级覆盖说明").assertIsDisplayed()
        composeRule.onNodeWithText("2024 级").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2024 级覆盖说明").assertIsDisplayed()

        // Cross-cohort search -> select 2026 计算机科学与技术
        composeRule.onNodeWithTag("curriculum_search_field").performTextInput("计算机科学与技术")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true)
            .onFirst()
            .performClick()
        composeRule.waitForIdle()

        // Restore a search result from another cohort/college without losing its source.
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertIsDisplayed()

        // Default tab is 「课程」 with top-bar「核对原文」
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertIsDisplayed()
        composeRule.onNodeWithTag("curriculum_course_search_field").assertIsDisplayed()

        // Intra-major search by code finds CST220311080 (毕业设计)
        composeRule.onNodeWithTag("curriculum_course_search_field").performTextInput("CST220311080")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasText("毕业设计", substring = true))
        composeRule.onAllNodesWithText("毕业设计", substring = true).onFirst().assertIsDisplayed()

        // Recreate with a non-default subpage and filter; both survive independently.
        composeRule.onNodeWithTag("curriculum_detail_lazy_column").performScrollToIndex(1)
        composeRule.onNodeWithTag("curriculum_tab_semesters").performClick()
        composeRule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        composeRule.onNodeWithTag("curriculum_tab_courses").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column").performScrollToIndex(2)
        composeRule.onNodeWithTag("curriculum_course_search_field").assertTextContains("CST220311080")

        // Clear search and expand General Electives directory snapshot
        composeRule.onNodeWithTag("curriculum_detail_lazy_column").performScrollToIndex(2)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_course_search_field").performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasTestTag("curriculum_ge_expand_button"))
        composeRule.onNodeWithTag("curriculum_ge_expand_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasText("发布快照", substring = true))
        composeRule.onAllNodesWithText("发布快照", substring = true).onFirst().assertIsDisplayed()

        // Switch across 学期 / 学分 / 说明 tabs
        composeRule.onNodeWithTag("curriculum_detail_lazy_column").performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasText("第 1 学期", substring = true))
        composeRule.onAllNodesWithText("第 1 学期", substring = true).onFirst().assertIsDisplayed()

        composeRule.onNodeWithTag("curriculum_detail_lazy_column").performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_credits").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasText("课程模块学分构成", substring = true))
        composeRule.onAllNodesWithText("课程模块学分构成", substring = true).onFirst().assertIsDisplayed()

        composeRule.onNodeWithTag("curriculum_detail_lazy_column").performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_prose").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasText("官方培养方案原文溯源", substring = true))
        composeRule.onAllNodesWithText("官方培养方案原文溯源", substring = true).onFirst().assertIsDisplayed()

        // Returning from a search result restores the original search, not a college list.
        composeRule.onNodeWithContentDescription("返回").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_search_field").assertTextContains("计算机科学与技术")
        composeRule.onAllNodesWithText("2026 级 · 青岛软件学院", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun restoredDetailScrollWaitsForFreshRepositoryAndExpandedElectives() = runTest {
        fun freshRepository() = CurriculumRepository(
            assetReader = assetReader(),
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val initialRepository = freshRepository()
        val index = initialRepository.loadIndex()
        val entry = initialRepository.searchMajors("计算机科学与技术", null)
            .first { it.cohort == "2026" && it.collegeId == "computer" }
        var repository by mutableStateOf(initialRepository)
        var active by mutableStateOf(true)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            CompositionLocalProvider(LocalPluginPageActive provides active) {
                MaterialTheme {
                    MajorDetailWorkspace(
                        entry = entry,
                        source = index.sources.firstOrNull { it.sourceId == entry.major.sourceId },
                        disclaimer = index.disclaimer,
                        repository = repository,
                        onOpenUrl = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasTestTag("curriculum_ge_expand_button"))
        composeRule.onNodeWithTag("curriculum_ge_expand_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_detail_lazy_column")
            .performScrollToNode(hasText("发布快照", substring = true))
        composeRule.onAllNodesWithText("发布快照", substring = true).onFirst().assertIsDisplayed()

        // No cache belongs to the replacement repository, and the inactive placeholder
        // must not measure or truncate the saved real-list position.
        composeRule.runOnIdle { active = false; repository = freshRepository() }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.runOnIdle { active = true }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("发布快照", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h900dp")
    fun dispatcherPreservesSourceOnCancelAndUsesActualPaneGate() = runTest {
        val reads = AtomicInteger()
        val root = assetsRoot()
        val repo = CurriculumRepository(
            assetReader = CurriculumAssetReader { path ->
                reads.incrementAndGet()
                File(root, path).readText(Charsets.UTF_8)
            },
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val index = repo.loadIndex()
        val college = index.cohorts.first().colleges.first()
        val major = repo.loadCollegeShard(college.shardFile).majors.first()
        val entry = CurriculumMajorEntry(index.cohorts.first().cohort, index.cohorts.first().label, college.collegeId, college.collegeName, major)
        val collegeKey = majorOrigin(entry, search = false)
        val searchKey = majorOrigin(entry, search = true)
        assertNotEquals(collegeKey, searchKey)
        assertNotEquals(collegeKey, majorOrigin(entry.copy(cohort = "other"), false))
        var width by mutableFloatStateOf(719f)
        var fontScale by mutableFloatStateOf(1.25f)
        var exits = 0
        var active by mutableStateOf(true)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale), LocalPluginPageActive provides active) {
                MaterialTheme {
                    BackHandler { exits++ }
                    val openGrades = remember(width) {
                        object : () -> Unit { override fun invoke() = Unit }
                    }
                    Box(Modifier.requiredWidth(width.dp).fillMaxHeight()) {
                        CurriculumScreen(index, repo, onBack = { exits++ }, onOpenGrades = openGrades)
                    }
                }
            }
        }
        val collegeTag = "curriculum_college_${college.collegeId}"
        val majorTag = "curriculum_major_${major.majorId}"
        composeRule.onNodeWithTag(collegeTag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(majorTag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").performClick()
        composeRule.waitForIdle()
        // The same detail composition keeps its subpage through both pane transitions.
        composeRule.runOnIdle { width = 720f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        val readsBeforeFontChange = reads.get()
        composeRule.runOnIdle { fontScale = 1.26f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        composeRule.runOnIdle { fontScale = 1.25f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        assertEquals(readsBeforeFontChange, reads.get())
        composeRule.runOnIdle { width = 719f }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        val readsBeforePause = reads.get()
        composeRule.runOnIdle { active = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { active = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        assertEquals(readsBeforePause, reads.get())
        val readsBeforeCancel = reads.get()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            val dispatcher = composeRule.activity.onBackPressedDispatcher
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.runOnUiThread {
            assertEquals(readsBeforeCancel, reads.get())
            composeRule.activity.onBackPressedDispatcher.dispatchOnBackCancelled()
        }
        composeRule.mainClock.advanceTimeBy(1000L)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_verify_original_button").assertIsDisplayed()
        assertEquals(readsBeforeCancel, reads.get())
        assertEquals(0, exits)

        // A restored detail has no in-memory shared origin; its back preview must still be safe.
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        val readsBeforeRestoredPreview = reads.get()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            val dispatcher = composeRule.activity.onBackPressedDispatcher
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.runOnUiThread {
            assertEquals(readsBeforeRestoredPreview, reads.get())
            composeRule.activity.onBackPressedDispatcher.dispatchOnBackCancelled()
        }
        composeRule.mainClock.advanceTimeBy(1000L)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curriculum_tab_semesters").assertIsSelected()
        assertEquals(readsBeforeRestoredPreview, reads.get())
        assertEquals(0, exits)

        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(majorTag).assertIsFocused()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(collegeTag).assertIsFocused()

        // Exactly 720dp at 1.25 uses the wide pane and delegates system back to the host.
        composeRule.runOnIdle { width = 720f }
        composeRule.onNodeWithTag(collegeTag).performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, exits)

        // A larger font makes the same width narrow again; back returns to the college list.
        composeRule.runOnIdle { fontScale = 1.26f }
        composeRule.waitForIdle()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(collegeTag).assertIsFocused()
        assertEquals(1, exits)

        // Inactive destinations do not consume back or start additional reads.
        composeRule.onNodeWithTag(collegeTag).performClick()
        composeRule.waitForIdle()
        val readsBeforeInactive = reads.get()
        composeRule.runOnIdle { active = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(2, exits)
        assertEquals(readsBeforeInactive, reads.get())
        composeRule.runOnIdle { active = true; width = 720f; fontScale = 1.25f }
        composeRule.waitForIdle()

        // A college selected in wide mode remains in the back stack while search is visible.
        composeRule.onNodeWithTag("curriculum_search_field").performTextInput("计算机")
        composeRule.waitForIdle()
        composeRule.runOnIdle { fontScale = 1.26f }
        composeRule.waitForIdle()
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(2, exits)
        composeRule.onNodeWithTag("curriculum_search_field").assertTextContains("计算机")
        composeRule.onNodeWithTag("curriculum_search_field").performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(collegeTag).assertIsDisplayed()
    }

}
