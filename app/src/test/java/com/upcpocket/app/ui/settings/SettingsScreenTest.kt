package com.upcpocket.app.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountErrorCode
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.data.prefs.TodoHostPlacement
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.ui.about.AboutScreen
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], application = Application::class)
class SettingsScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `settings and about display their filing labels and open the official lookup`() {
        AppGraph.init(rule.activity.application)
        val openedUris = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUris.add(uri)
            }
        }
        var showAbout by mutableStateOf(false)
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    if (showAbout) {
                        AboutScreen(onBack = { showAbout = false })
                    } else {
                        SettingsScreen(
                            accountState = SchoolAccountState(),
                            schoolSections = emptyList(),
                            sectionHost = FakeSectionHost(),
                            onBack = {},
                            onOpenAccount = {},
                            onOpenAppearance = {},
                            onOpenWidgets = {},
                            onOpenOfficialWeb = {},
                            onOpenAbout = { showAbout = true },
                        )
                    }
                }
            }
        }

        val filingLink = rule.onNodeWithContentDescription("工信部 ICP 备案查询：蜀ICP备2026078494号-2A")
        filingLink.performScrollTo().assertIsDisplayed().assertHeightIsEqualTo(48.dp)
        rule.onNodeWithText("蜀ICP备2026078494号-2A", useUnmergedTree = true).assertIsDisplayed()
        filingLink.performClick()
        rule.runOnIdle { assertEquals(listOf("https://beian.miit.gov.cn/"), openedUris) }

        rule.onNodeWithText("关于 UPC Pocket").performScrollTo().performClick()
        filingLink.performScrollTo().assertIsDisplayed().assertHeightIsEqualTo(48.dp)
        rule.onNodeWithText("ICP 备案号：蜀ICP备2026078494号-2A", useUnmergedTree = true).assertIsDisplayed()
        filingLink.performClick()
        rule.runOnIdle { assertEquals(listOf("https://beian.miit.gov.cn/", "https://beian.miit.gov.cn/"), openedUris) }
    }

    @Test
    fun `settings groups are compact and missing library plugin leaves no entry`() {
        var officialWebOpened = false
        val accountState = SchoolAccountState(
            status = SchoolAccountStatus.SAVED_UNVERIFIED,
            generation = AccountGeneration(3),
            maskedAccount = "2026***01",
            savedAtEpochMillis = 1_700_000_000_000,
        )
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = accountState,
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = { officialWebOpened = true },
                    onOpenAbout = {},
                )
            }
        }

        rule.onNodeWithText("已保存 · 2026***01").assertIsDisplayed()
        rule.onNodeWithText("校园").assertIsDisplayed()
        rule.onNodeWithText("应用").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("图书馆登录").assertDoesNotExist()
        // 宿主未提供两个可用宿主时不展示位置卡，避免出现无效选项。
        rule.onNodeWithText("日程待办位置").assertDoesNotExist()
        rule.onNodeWithText("桌面组件").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("校园卡 / 电量 / 课表").assertDoesNotExist()
        rule.onNodeWithText("校园官方网页").performScrollTo().performClick()

        assertTrue(officialWebOpened)
    }

    @Test
    fun `reconfiguration status remains visible on the account row`() {
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = SchoolAccountState(
                        status = SchoolAccountStatus.NEEDS_RECONFIGURATION,
                        generation = AccountGeneration(4),
                    ),
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = {},
                    onOpenAbout = {},
                )
            }
        }

        rule.onNodeWithText("需要重新保存账号").assertIsDisplayed()
    }

    @Test
    fun `cleanup failure takes priority over saved account summary`() {
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = SchoolAccountState(
                        status = SchoolAccountStatus.SAVED_UNVERIFIED,
                        generation = AccountGeneration(5),
                        maskedAccount = "2026***01",
                        cleanupRequired = true,
                        errorCode = SchoolAccountErrorCode.CLEANUP_FAILED,
                    ),
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = {},
                    onOpenAbout = {},
                )
            }
        }

        rule.onNodeWithText("清理未完成，请重试。").assertIsDisplayed()
        rule.onNodeWithText("已保存 · 2026***01").assertDoesNotExist()
    }

    @Test
    fun `account storage failure displays its specific message`() {
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = SchoolAccountState(
                        status = SchoolAccountStatus.SAVED_UNVERIFIED,
                        generation = AccountGeneration(6),
                        maskedAccount = "2026***01",
                        errorCode = SchoolAccountErrorCode.STORAGE_FAILED,
                    ),
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = {},
                    onOpenAbout = {},
                )
            }
        }

        rule.onNodeWithText("保存失败，请重试。").assertIsDisplayed()
        rule.onNodeWithText("已保存 · 2026***01").assertDoesNotExist()
    }

    @Test
    fun `todo placement card shows saved host and reports changes`() {
        var changed: TodoHostPlacement? = null
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = SchoolAccountState(
                        status = SchoolAccountStatus.SAVED_UNVERIFIED,
                        generation = AccountGeneration(7),
                    ),
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    todoHostPlacement = TodoHostPlacement.FOCUS,
                    showTodoHostPlacement = true,
                    onTodoHostPlacementChange = { changed = it },
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = {},
                    onOpenAbout = {},
                )
            }
        }

        rule.onNodeWithText("日程待办位置").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("专注页").performScrollTo().assertIsDisplayed().assertIsSelected()
        rule.onNodeWithText("课表页").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()

        assertEquals(TodoHostPlacement.TIMETABLE, changed)
    }

    @Test
    fun `todo placement choices stay disabled before the preference is read`() {
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = SchoolAccountState(
                        status = SchoolAccountStatus.SAVED_UNVERIFIED,
                        generation = AccountGeneration(8),
                    ),
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    todoHostPlacement = null,
                    showTodoHostPlacement = true,
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = {},
                    onOpenAbout = {},
                )
            }
        }

        // DataStore 尚未读完时不用默认的“课表页”冒充真实偏好。
        rule.onNodeWithText("日程待办位置").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("课表页").assertIsNotEnabled()
        rule.onNodeWithText("专注页").assertIsNotEnabled()
    }

    @Test
    fun `settings exposes consolidated home settings entry`() {
        var opened = false
        rule.setContent {
            UpcPocketTheme {
                SettingsScreen(
                    accountState = SchoolAccountState(
                        status = SchoolAccountStatus.SAVED_UNVERIFIED,
                        generation = AccountGeneration(9),
                    ),
                    schoolSections = emptyList(),
                    sectionHost = FakeSectionHost(),
                    onOpenHomeSettings = { opened = true },
                    onBack = {},
                    onOpenAccount = {},
                    onOpenAppearance = {},
                    onOpenWidgets = {},
                    onOpenOfficialWeb = {},
                    onOpenAbout = {},
                )
            }
        }

        rule.onNodeWithText("首页设置")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertTrue(opened)
        rule.onNodeWithText("首页纪念日").assertDoesNotExist()
        rule.onNodeWithText("允许拖动卡片").assertDoesNotExist()
    }

    private class FakeSectionHost : PluginSectionHost {
        override fun openSchoolAccountSettings() = Unit
    }
}
