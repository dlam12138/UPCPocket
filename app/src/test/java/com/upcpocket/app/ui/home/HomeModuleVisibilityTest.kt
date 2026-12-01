package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.PluginEntry
import com.upcpocket.app.plugin.ui.PluginSection
import com.upcpocket.app.plugin.ui.PluginSectionHost
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiEntryId
import com.upcpocket.app.plugin.ui.UiIcon
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class HomeModuleVisibilityTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun eachHomeModuleHidesIndependentlyAndTodoFallbackFollowsItsToggle() {
        var hidden by mutableStateOf(emptySet<HomeModuleId>())
        var overviewState by mutableStateOf(
            HomeOverviewState(
                hasBalance = true,
                hasTodo = true,
                todoTasks = emptyList(),
            ),
        )
        val entries = listOf(
            PluginEntry(
                entryId = UiEntryId.parse("classroom.free"),
                pluginId = PluginId.parse("classroom"),
                surface = UiSurface.HOME_SERVICES,
                order = 1,
                title = "空教室",
                subtitle = "查询",
                icon = UiIcon.CLASSROOM,
                route = null,
                category = UiCategory.STUDY,
            ),
        )
        val timetable = section(
            "timetable.today",
            PluginId.parse("timetable"),
            UiSurface.HOME_TIMETABLE,
            "今日日程内容",
        )
        val todo = section(
            "todo.home",
            PluginId.parse("todo"),
            UiSurface.HOME_TODO,
            "待办模块内容",
        )
        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalDockClearance provides 0.dp) {
                    HomeScreen(
                        serviceEntries = entries,
                        timetableSections = listOf(timetable),
                        cardSections = emptyList(),
                        todoSections = listOf(todo),
                        sectionHost = object : PluginSectionHost {
                            override fun openSchoolAccountSettings() = Unit
                        },
                        onOpenRoute = {},
                        onOpenSettings = {},
                        onOpenOfficialWeb = {},
                        pinnedServiceIds = setOf("classroom.free"),
                        hiddenHomeModules = hidden,
                        overviewStateOverride = overviewState,
                    )
                }
            }
        }

        HomeModuleId.entries.forEach { module ->
            val tag = "home_module_${module.name.lowercase()}"
            rule.onNodeWithTag(tag).assertExists()
            hidden = setOf(module)
            rule.waitForIdle()
            rule.onNodeWithTag(tag).assertDoesNotExist()
            hidden = emptySet()
            rule.waitForIdle()
            rule.onNodeWithTag(tag).assertExists()
        }

        hidden = setOf(HomeModuleId.TODO)
        rule.waitForIdle()
        rule.onNodeWithTag("home_module_card").assertExists()
        rule.onNodeWithText("待办事项").assertDoesNotExist()
        rule.onNodeWithTag("home_module_todo").assertDoesNotExist()

        overviewState = HomeOverviewState(hasTodo = true, todoTasks = emptyList())
        rule.waitForIdle()
        rule.onNodeWithTag("home_module_card").assertDoesNotExist()
    }

    private fun section(
        entryId: String,
        pluginId: PluginId,
        surface: UiSurface,
        title: String,
    ) = PluginSection(
        entryId = UiEntryId.parse(entryId),
        pluginId = pluginId,
        surface = surface,
        order = 0,
    ) {
        Box(Modifier.fillMaxWidth().height(90.dp)) { Text(title) }
    }
}
