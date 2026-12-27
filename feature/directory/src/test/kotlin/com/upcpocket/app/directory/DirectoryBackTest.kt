package com.upcpocket.app.directory

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DirectoryBackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun openSearchResult(active: MutableState<Boolean> = mutableStateOf(true)) {
        val data = DirectoryData.parse(
            """{"units":[{"id":"unit-a","name":"测试单位","college":false}],
                "offices":[{"id":"office-a","unitId":"unit-a","name":"测试窗口",
                "category":"服务","duties":"独特事项"}]}""",
        )
        rule.setContent {
            CompositionLocalProvider(LocalPluginPageActive provides active.value) {
                MaterialTheme { DirectoryScreen(data, null, onBack = {}, onOpenMap = null) }
            }
        }
        rule.onNodeWithText("搜索单位、事项、楼栋或电话").performTextInput("独特事项")
        rule.onNodeWithText("测试窗口").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("测试窗口").assertIsFocused()
    }

    private fun assertSearchRestored() {
        // The same phrase is present in the outgoing office duties. Wait for the
        // search page itself before checking its query and source row.
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithTag("directory_search_field").fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        rule.onNodeWithText("独特事项").assertIsDisplayed()
        rule.onNodeWithText("测试窗口").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun ordinaryBackRestoresSearchAndSourceFocus() {
        openSearchResult()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        assertSearchRestored()
    }

    @Test
    fun repeatedBackReturnsToEachSourceWithLongTitles() {
        val unit = "很长的测试单位名称用于验证返回时保留真实标题和来源"
        val office = "很长的测试窗口名称用于验证返回时保留真实标题和来源"
        val data = DirectoryData.parse(
            """{"units":[{"id":"u","name":"$unit","college":false}],
                "offices":[{"id":"o","unitId":"u","name":"$office","category":"服务"}]}""",
        )
        rule.setContent { MaterialTheme { DirectoryScreen(data, null, onBack = {}, onOpenMap = null) } }
        rule.onNodeWithText(unit).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(office).performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(office).assertIsDisplayed().assertIsFocused()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(unit).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun cancellingGestureKeepsOfficeAndCompletingRestoresSearch() {
        openSearchResult()
        val dispatcher = rule.activity.onBackPressedDispatcher
        val event = BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT)
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(event) }
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(event) }
            rule.mainClock.advanceTimeBy(32)
            rule.onNodeWithText("校园通讯录").assertDoesNotExist()
            rule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
        rule.onNodeWithText("测试窗口").assertIsDisplayed().assertIsFocused()
        rule.onNodeWithText("职责").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(event) }
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(event) }
            rule.mainClock.advanceTimeBy(32)
            rule.runOnUiThread { dispatcher.onBackPressed() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
        assertSearchRestored()
    }
    @Test
    fun inactivePageDoesNotConsumeBackAndKeepsItsRoute() {
        val active = mutableStateOf(true)
        var forwarded = 0
        rule.activity.onBackPressedDispatcher.addCallback(rule.activity, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { forwarded++ }
        })
        openSearchResult(active)
        rule.runOnIdle { active.value = false }
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.runOnIdle { active.value = true }
        rule.waitForIdle()
        org.junit.Assert.assertEquals(1, forwarded)
        rule.onNodeWithText("职责").assertIsDisplayed()
    }

    @Test
    fun restoredPageReturnsToScrolledSourceAfterGesture() {
        val units = (0 until 40).joinToString(",") {
            """{"id":"unit-$it","name":"单位 $it","college":false}"""
        }
        val data = DirectoryData.parse("""{"units":[$units],"offices":[]}""")
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            MaterialTheme { DirectoryScreen(data, null, onBack = {}, onOpenMap = null) }
        }
        rule.onNodeWithTag("directory_home_list").performScrollToIndex(24)
        rule.onNodeWithText("单位 24").performClick()
        rule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        val dispatcher = rule.activity.onBackPressedDispatcher
        val event = BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT)
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(event) }
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(event) }
            rule.mainClock.advanceTimeBy(32)
            rule.runOnUiThread { dispatcher.onBackPressed() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
        rule.onNodeWithText("单位 24").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun gestureReturnsWhenTheSavedSourceRowIsNoLongerPresent() {
        val data = mutableStateOf(DirectoryData.parse(
            """{"units":[{"id":"u","name":"测试单位","college":false}],"offices":[]}""",
        ))
        rule.setContent { MaterialTheme { DirectoryScreen(data.value, null, onBack = {}, onOpenMap = null) } }
        rule.onNodeWithText("测试单位").performClick()
        rule.waitForIdle()
        rule.runOnIdle { data.value = DirectoryData.parse("""{"units":[],"offices":[]}""") }
        val dispatcher = rule.activity.onBackPressedDispatcher
        val event = BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT)
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(event) }
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(event) }
            rule.mainClock.advanceTimeBy(32)
            rule.onNodeWithText("搜索单位、事项、楼栋或电话").assertDoesNotExist()
            rule.runOnUiThread { dispatcher.onBackPressed() }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
        rule.onNodeWithText("搜索单位、事项、楼栋或电话").assertIsDisplayed()
        rule.onNodeWithText("测试单位").assertDoesNotExist()
    }

    @Test
    fun facultyContentSurvivesInactivePageWithoutReloading() {
        val active = mutableStateOf(true)
        val reads = CopyOnWriteArrayList<String>()
        val repo = FacultyRepository(
            assetReader = { path ->
                reads.add(path)
                File("src/main/assets", path).readText(Charsets.UTF_8)
            },
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val data = DirectoryData.parse("""{"units":[],"offices":[]}""")
        rule.setContent {
            CompositionLocalProvider(LocalPluginPageActive provides active.value) {
                MaterialTheme { DirectoryScreen(data, null, onBack = {}, onOpenMap = null, facultyRepository = repo) }
            }
        }
        rule.onNodeWithText("教师名录").performClick()
        rule.waitUntil(5_000) { reads.any { it != "faculty/index.json" } }
        rule.waitForIdle()
        val loadedReads = reads.toList()
        rule.runOnIdle { active.value = false }
        rule.waitForIdle()
        org.junit.Assert.assertEquals(loadedReads, reads.toList())
        rule.runOnIdle { active.value = true }
        rule.waitForIdle()
        rule.onNodeWithTag("faculty_search_field").assertIsDisplayed()
        org.junit.Assert.assertEquals(loadedReads, reads.toList())
    }

    @Test
    fun mapReturnRestoresOfficeButtonFocusAfterStateRestore() {
        val active = mutableStateOf(true)
        val data = DirectoryData.parse(
            """{"units":[{"id":"u","name":"单位","college":false}],
                "offices":[{"id":"o","unitId":"u","name":"窗口","category":"服务",
                "mapTarget":{"campus":"tdw","placeId":"p","name":"地点"}}]}""",
        )
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            CompositionLocalProvider(LocalPluginPageActive provides active.value) {
                MaterialTheme {
                    DirectoryScreen(data, null, onBack = {}, onOpenMap = { active.value = false })
                }
            }
        }
        rule.onNodeWithText("单位").performClick()
        rule.onNodeWithText("窗口").performClick()
        rule.onNodeWithText("在校园地图查看").performScrollTo().performClick()
        rule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.runOnIdle { active.value = true }
        rule.waitForIdle()
        rule.onNodeWithText("在校园地图查看").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun inactiveFacultyRecompositionUsesCompletedMemorySnapshots() {
        val index = """{"schemaVersion":1,"dataVersion":"1","checkedOn":"2026-01-01",
            "sourceNote":"fixture","totalCount":1,"colleges":[{"collegeId":"c",
            "collegeName":"测试学院","shortName":"测试","officialRosterUrl":"https://upc.edu.cn/",
            "shardFile":"c.json","count":1,"coverageStatus":"indexed"}]}"""
        val shard = """{"collegeId":"c","checkedOn":"2026-01-01",
            "rosterSourceUrl":"https://upc.edu.cn/","faculty":[{"facultyId":"1","name":"张三",
            "pinyin":"zhangsan","initials":"zs"}]}"""
        val reads = CopyOnWriteArrayList<String>()
        val repo = FacultyRepository(
            assetReader = { path ->
                reads.add(path)
                when (path) { "faculty/index.json" -> index; "faculty/c.json" -> shard; else -> error(path) }
            },
            ioDispatcher = Dispatchers.Unconfined,
            searchDispatcher = Dispatchers.Unconfined,
        )
        val active = mutableStateOf(true)
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            MaterialTheme { FacultyDirectoryPane(repo, active = active.value) }
        }
        rule.waitUntil(5_000) { reads.contains("faculty/c.json") }
        rule.onNodeWithTag("faculty_search_field").performTextInput("张三")
        rule.waitUntil(5_000) { repo.peekSearch("张三", null) != null }
        rule.waitForIdle()
        val loadedReads = reads.toList()
        rule.runOnIdle { active.value = false }
        rule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onAllNodesWithText("张三").assertCountEquals(2)
        org.junit.Assert.assertEquals(loadedReads, reads.toList())
        org.junit.Assert.assertNotNull(repo.peekSearch("张三", null))
    }

}
