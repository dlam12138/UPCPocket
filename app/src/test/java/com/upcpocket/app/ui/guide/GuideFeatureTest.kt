package com.upcpocket.app.ui.guide

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.data.prefs.UiPrefs
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp")
class GuideFeatureTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun resolve(
        prefs: UiPrefs? = UiPrefs(),
        hasSavedAccount: Boolean = false,
        installTime: InstallTimeInfo = InstallTimeInfo(1_000L, 1_000L),
        currentReleaseId: String = "2.2.4",
        hasWhatsNewItems: Boolean = true,
        homePageSettled: Boolean = true,
        currentEntryResumed: Boolean = true,
        pendingComponentNavigation: Boolean = false,
        pendingTodoNavigation: Boolean = false,
        agendaEditorVisible: Boolean = false,
        homeInteractionActive: Boolean = false,
        imeVisible: Boolean = false,
        blockingOverlayVisible: Boolean = false,
        alreadyEvaluatedThisSession: Boolean = false,
    ): AutoGuidePrompt = resolveAutoGuidePrompt(
        storedPrefs = prefs,
        accountHasSavedCredentials = hasSavedAccount,
        installTime = installTime,
        currentReleaseId = currentReleaseId,
        hasWhatsNewItems = hasWhatsNewItems,
        homePageSettled = homePageSettled,
        currentEntryResumed = currentEntryResumed,
        pendingComponentNavigation = pendingComponentNavigation,
        pendingTodoNavigation = pendingTodoNavigation,
        agendaEditorVisible = agendaEditorVisible,
        homeInteractionActive = homeInteractionActive,
        imeVisible = imeVisible,
        blockingOverlayVisible = blockingOverlayVisible,
        alreadyEvaluatedThisSession = alreadyEvaluatedThisSession,
    )

    @Test
    fun freshInstallShowsOnboarding() {
        assertEquals(AutoGuidePrompt.ONBOARDING, resolve())
    }

    @Test
    fun legacyInstallSignalsSkipOnboardingAndShowWhatsNew() {
        assertEquals(
            AutoGuidePrompt.WHATS_NEW,
            resolve(installTime = InstallTimeInfo(1_000L, 120_000L)),
        )
        assertEquals(
            AutoGuidePrompt.WHATS_NEW,
            resolve(prefs = UiPrefs(hasLegacyStoredPrefs = true)),
        )
        assertEquals(
            AutoGuidePrompt.WHATS_NEW,
            resolve(hasSavedAccount = true),
        )
    }

    @Test
    fun sameSemanticReleaseDoesNotRepeatPrompt() {
        val prefs = UiPrefs(onboardingCompleted = true, lastSeenGuideRelease = "2.2.4")
        assertEquals(AutoGuidePrompt.NONE, resolve(prefs = prefs, currentReleaseId = "2.2.4"))
        assertEquals(AutoGuidePrompt.WHATS_NEW, resolve(prefs = prefs, currentReleaseId = "2.2.5"))
    }

    @Test
    fun deepLinksAndOverlaysSuppressAutomaticGuide() {
        assertEquals(AutoGuidePrompt.NONE, resolve(prefs = null))
        assertEquals(AutoGuidePrompt.NONE, resolve(pendingComponentNavigation = true))
        assertEquals(AutoGuidePrompt.NONE, resolve(pendingTodoNavigation = true))
        assertEquals(AutoGuidePrompt.NONE, resolve(blockingOverlayVisible = true))
        assertEquals(AutoGuidePrompt.NONE, resolve(alreadyEvaluatedThisSession = true))
        assertEquals(AutoGuidePrompt.NONE, resolve(homePageSettled = false))
    }

    @Test
    fun filterGuideCategoriesHandlesCategoryAndKeywordSearch() {
        val categories = listOf(
            GuideCategory(
                id = "a",
                title = "快速上手",
                subtitle = "安装与设置",
                icon = CampusIcons.Outlined.School,
                entries = listOf(
                    GuideEntry(
                        id = "e1",
                        title = "保存学校账号",
                        summary = "加密保存在本机",
                        steps = listOf("进入设置输入账号"),
                        keywords = "验证码 登录",
                    ),
                ),
            ),
            GuideCategory(
                id = "b",
                title = "实用工具",
                subtitle = "失物招领与通讯录",
                icon = CampusIcons.Filled.Apps,
                entries = listOf(
                    GuideEntry(
                        id = "e2",
                        title = "失物招领",
                        summary = "保留 7 天",
                        steps = listOf("无需登录发布"),
                        keywords = "寻物 拾物",
                    ),
                ),
            ),
        )

        assertEquals(2, filterGuideCategories(categories, null, "").size)
        assertEquals(listOf("b"), filterGuideCategories(categories, "b", "").map { it.id })
        assertEquals(listOf("e1"), filterGuideCategories(categories, null, "验证码").flatMap { it.entries }.map { it.id })
        assertTrue(filterGuideCategories(categories, null, "不存在的关键词").isEmpty())
    }

    @Test
    fun onboardingAdvancesStepsAndUpdatesPreferencesImmediately() {
        var selectedCampus = PreferredCampus.ALL
        var selectedStyle = UiStyle.UPC
        var completedWithAccount: Boolean? = null

        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides selectedStyle) {
                UpcPocketTheme {
                    GlassEnvironment {
                        OnboardingOverlay(
                            preferredCampus = selectedCampus,
                            uiStyle = selectedStyle,
                            onPreferredCampusChange = { selectedCampus = it },
                            onUiStyleChange = { selectedStyle = it },
                            onComplete = { completedWithAccount = it },
                            onOpenUserGuide = {},
                        )
                    }
                }
            }
        }

        rule.onNodeWithText("欢迎使用 UPC Pocket").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_primary_button").performClick()
        rule.onNodeWithTag("onboarding_campus_GUZHENKOU").performClick()
        rule.onNodeWithTag("onboarding_style_COMMA_GLASS").performClick()
        assertEquals(PreferredCampus.GUZHENKOU, selectedCampus)
        assertEquals(UiStyle.COMMA_GLASS, selectedStyle)

        rule.onNodeWithTag("onboarding_primary_button").performClick()
        rule.onNodeWithText("设置好了，随时开始").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_primary_button").performClick()
        assertEquals(false, completedWithAccount)
    }

    @Test
    fun onboardingSkipInvokesCompleteFalse() {
        var completedWithAccount: Boolean? = null
        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme {
                    GlassEnvironment {
                        OnboardingOverlay(
                            preferredCampus = PreferredCampus.ALL,
                            uiStyle = UiStyle.UPC,
                            onPreferredCampusChange = {},
                            onUiStyleChange = {},
                            onComplete = { completedWithAccount = it },
                            onOpenUserGuide = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("onboarding_skip_button").performClick()
        assertEquals(false, completedWithAccount)
    }

    @Test
    fun whatsNewSheetRespectsCanNavigateAndDismisses() {
        var dismissed = false
        val release = ReleaseGuide(
            releaseId = "2.2.4",
            versionLabel = "2.2.4",
            headline = "2.2.4 新变化",
            subtitle = "本版重点更新",
            highlights = listOf(
                ReleaseHighlight(
                    id = "h1",
                    title = "隐藏跳转项",
                    summary = "路由不可用时隐藏直达按钮",
                    icon = CampusIcons.Filled.Sparkles,
                    action = GuideAction.PluginRoute("去看看", "missing.page"),
                ),
            ),
        )
        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme {
                    GlassEnvironment {
                        WhatsNewSheet(
                            release = release,
                            visible = true,
                            canNavigate = { false },
                            onAction = {},
                            onOpenUserGuide = {},
                            onDismiss = { dismissed = true },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("2.2.4 新变化").assertIsDisplayed()
        rule.onNodeWithTag("whats_new_action_h1").assertDoesNotExist()
        rule.onNodeWithTag("whats_new_dismiss_button")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun userGuideScreenExpandsSearchesAndShowsEmptyState() {
        val categories = listOf(
            GuideCategory(
                id = "tools",
                title = "实用工具",
                subtitle = "常用功能",
                icon = CampusIcons.Filled.Apps,
                entries = listOf(
                    GuideEntry(
                        id = "lost_found",
                        title = "失物招领",
                        summary = "免登录发布信息",
                        steps = listOf("打开服务页并搜索失物招领"),
                        keywords = "寻物",
                    ),
                ),
            ),
        )
        rule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme {
                    GlassEnvironment {
                        UserGuideScreen(
                            categories = categories,
                            canNavigate = { false },
                            onAction = {},
                            onOpenWhatsNew = {},
                            onOpenOnboarding = {},
                            onBack = {},
                        )
                    }
                }
            }
        }

        rule.onNodeWithTag("guide_entry_lost_found").performClick()
        rule.onNodeWithText("1. 打开服务页并搜索失物招领").assertIsDisplayed()

        rule.onNodeWithTag("guide_search_input").performTextInput("不存在")
        rule.onNodeWithText("没有找到相关说明").assertIsDisplayed()
        rule.onNodeWithText("失物招领").assertDoesNotExist()
    }
}
