package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.curriculum.CurriculumCapabilities
import com.upcpocket.app.data.prefs.TodoHostPlacement
import com.upcpocket.app.floorplan.FloorPlanPlugin
import com.upcpocket.app.focus.FOCUS_MAIN_ROUTE
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.ui.UiCategory
import com.upcpocket.app.plugin.ui.UiSurface
import com.upcpocket.app.timetable.TIMETABLE_ROUTE
import com.upcpocket.app.todo.TODO_ROUTE
import com.upcpocket.app.todo.TodoLaunchContract
import com.upcpocket.app.ui.nav.resolveTodoHost
import com.upcpocket.app.ui.nav.visiblePluginTabs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 宿主装配检查：首页服务、课表/专注 tab 与设置里的学校登录区来自已激活插件，
 * 而不是 AppNav/HomeScreen 的第二份硬编码。
 *
 * 只构建注册表与 UI 快照，不组合页面、不联网、不打开专注数据库。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class HostPluginUiTest {

    @Before
    fun setUp() {
        AppGraph.init(ApplicationProvider.getApplicationContext<Application>())
        AppGraph.startPlugins()
    }

    @Test
    fun `home service entries keep concise copy and stable routes`() {
        val entries = AppGraph.ui.entriesFor(UiSurface.HOME_SERVICES)

        assertEquals(
            listOf("power.electricity", "classroom.free", "library.home", "shiguang.home", "serviceportal.home"),
            entries.map { it.entryId.value },
        )
        assertEquals(
            listOf("电费", "空闲教室", "图书馆", "石光", "e站通"),
            entries.map { it.title },
        )
        assertEquals(
            listOf(
                "唐岛湾 / 古镇口",
                "按日期与节次",
                "三馆座位",
                "活动与学时",
                "办事服务",
            ),
            entries.map { it.subtitle },
        )
        assertEquals(
            listOf("power.electricity", "classroom.free", "library.home", "shiguang.home", "serviceportal.home"),
            entries.map { it.route?.value },
        )
        entries.forEach { entry ->
            assertNotNull("入口 ${entry.entryId} 缺少页面", AppGraph.ui.page(entry.route!!))
        }
    }

    @Test
    fun `todo open intents keep colliding uuid hashes separate`() {
        val first = "47ef2254-ebd1-4c07-9a5e-022143e6ab61"
        val second = "5235b5d5-d2ef-4431-829c-b670e3e11dfb"
        assertEquals(first.hashCode(), second.hashCode())

        val firstIntent = AppGraph.todoOpenIntent(first)
        val secondIntent = AppGraph.todoOpenIntent(second)

        assertNotSame(firstIntent, secondIntent)
        assertNotEquals(
            shadowOf(firstIntent).savedIntent.data,
            shadowOf(secondIntent).savedIntent.data,
        )
        assertEquals(
            first,
            shadowOf(firstIntent).savedIntent.getStringExtra(TodoLaunchContract.EXTRA_TASK_ID),
        )
        assertEquals(
            second,
            shadowOf(secondIntent).savedIntent.getStringExtra(TodoLaunchContract.EXTRA_TASK_ID),
        )
    }

    @Test
    fun `timetable todo and focus are the only plugin tabs and more list is gone`() {
        val tabs = AppGraph.ui.bottomNav
        assertEquals(
            listOf("timetable.tab", "todo.tab", "dining.tab", "focus.tab"),
            tabs.map { it.entryId.value },
        )
        assertEquals(listOf("课表", "待办", "食堂", "专注"), tabs.map { it.label })
        assertEquals(listOf(5, 7, 8, 10), tabs.map { it.order })
        assertEquals(
            listOf("timetable.week", "todo.list", "dining.home", "focus"),
            tabs.map { it.route.value },
        )
        tabs.forEach { tab ->
            assertNotNull("tab ${tab.entryId} 缺少已注册页面", AppGraph.ui.page(tab.route))
        }
        assertTrue(AppGraph.ui.entriesFor(UiSurface.MORE_LEARNING).isEmpty())

        assertEquals(
            listOf("card.balance.section"),
            AppGraph.ui.sectionsFor(UiSurface.HOME_CARD).map { it.entryId.value },
        )
        assertEquals(
            listOf("todo.home"),
            AppGraph.ui.sectionsFor(UiSurface.HOME_TODO).map { it.entryId.value },
        )
        assertEquals(
            listOf("timetable.today"),
            AppGraph.ui.sectionsFor(UiSurface.HOME_TIMETABLE).map { it.entryId.value },
        )
        assertEquals(
            listOf("library.account.section"),
            AppGraph.ui.sectionsFor(UiSurface.MORE_SCHOOL).map { it.entryId.value },
        )
    }

    @Test
    fun `either placement keeps four host level entries from the real plugin snapshot`() {
        // 用最终已激活插件的真实 bottomNav 验证宿主过滤，而不是手写路由表。
        val tabs = AppGraph.ui.bottomNav
        val routes = tabs.map { it.route.value }
        assertTrue(routes.contains(TODO_ROUTE.value))
        assertTrue(routes.contains(TIMETABLE_ROUTE.value))
        assertTrue(routes.contains(FOCUS_MAIN_ROUTE.value))

        TodoHostPlacement.entries.forEach { placement ->
            val resolution = resolveTodoHost(
                pagerRoutes = routes.toSet(),
                timetablePageRegistered = AppGraph.ui.page(TIMETABLE_ROUTE) != null,
                focusPageRegistered = AppGraph.ui.page(FOCUS_MAIN_ROUTE) != null,
                todoPageRegistered = AppGraph.ui.page(TODO_ROUTE) != null,
                todoStoreAvailable = AppGraph.todoStoreOrNull != null,
                preferredHost = placement,
            )

            assertTrue(resolution.embedTodo)
            assertEquals(placement, resolution.host)
            assertTrue(resolution.canChooseHost)
            assertFalse(resolution.awaitingPreference)

            // 默认启用食堂 Tab 时：固定首页、服务 + 课表/食堂/专注 = 五项一级入口。
            val visibleDefault = visiblePluginTabs(tabs, resolution.embedTodo, diningTabEnabled = true)
            assertEquals(5, visibleDefault.size + 2)
            assertEquals(
                setOf(TIMETABLE_ROUTE.value, "dining.home", FOCUS_MAIN_ROUTE.value),
                visibleDefault.map { it.route.value }.toSet(),
            )
            // 关闭食堂底栏开关后恢复四项一级入口，二级路由仍保持注册。
            val visibleCollapsed = visiblePluginTabs(tabs, resolution.embedTodo, diningTabEnabled = false)
            assertEquals(4, visibleCollapsed.size + 2)
            assertEquals(
                setOf(TIMETABLE_ROUTE.value, FOCUS_MAIN_ROUTE.value),
                visibleCollapsed.map { it.route.value }.toSet(),
            )
            visibleDefault.forEach { tab ->
                assertNotNull("一级入口 ${tab.route} 缺少已注册页面", AppGraph.ui.page(tab.route))
            }
        }
    }

    @Test
    fun `missing todo capability keeps the standalone todo tab`() {
        val tabs = AppGraph.ui.bottomNav
        val resolution = resolveTodoHost(
            pagerRoutes = tabs.map { it.route.value }.toSet(),
            timetablePageRegistered = AppGraph.ui.page(TIMETABLE_ROUTE) != null,
            focusPageRegistered = AppGraph.ui.page(FOCUS_MAIN_ROUTE) != null,
            // 待办插件未激活时页面与共享存储都不存在。
            todoPageRegistered = false,
            todoStoreAvailable = false,
            preferredHost = TodoHostPlacement.FOCUS,
        )

        assertFalse(resolution.embedTodo)
        assertNull(resolution.host)
        assertFalse(resolution.canChooseHost)
        assertFalse(resolution.awaitingPreference)

        // 已注册的待办与食堂 tab 原样保留；宿主再加首页/服务，共六项一级入口。
        val visibleRoutes = visiblePluginTabs(tabs, resolution.embedTodo).map { it.route.value }
        assertEquals(tabs.map { it.route.value }, visibleRoutes)
        assertEquals(6, visibleRoutes.size + 2)
    }

    @Test
    fun `timetable plugin is active with a service capability`() {
        val service = AppGraph.activePlugins.capability(
            com.upcpocket.app.timetable.TimetableCapabilities.week,
        )
        assertNotNull(service)
    }

    @Test
    fun `todo plugin is active with the shared store capability`() {
        val store = AppGraph.activePlugins.capability(
            com.upcpocket.app.todo.TodoCapabilities.store,
        )
        assertNotNull(store)
        assertEquals("todo", AppGraph.ui.page(com.upcpocket.app.todo.TODO_ROUTE)?.pluginId?.value)
    }

    @Test
    fun `focus tab remains a plugin contribution between host home and timetable`() {
        val tabs = AppGraph.ui.bottomNav.associateBy { it.entryId.value }
        assertEquals("专注", tabs.getValue("focus.tab").label)
        assertEquals("focus", tabs.getValue("focus.tab").route.value)
        assertEquals(10, tabs.getValue("focus.tab").order)
    }

    @Test
    fun `all plugin pages are registered for host navigation`() {
        assertEquals(
            setOf(
                "card.balance",
                "card.history",
                "card.recharge",
                "power.electricity",
                "power.tangdaowan",
                "power.guzhenkou",
                "classroom.free",
                "library.home",
                "library.seat",
                "library.login",
                "library.nspace",
                "library.nspace.login",
                "library.nspace.reservations",
                "library.chaoxing.seat",
                "library.chaoxing.seatengine",
                "library.chaoxing.reserve",
                "library.chaoxing.reserve.qiushi",
                "library.chaoxing.login",
                "focus",
                "focus.stats",
                "timetable.week",
                "grades.home",
                "todo.list",
                "shiguang.home",
                "serviceportal.home",
                "campusmap.home",
                "directory.home",
                "floorplan.home",
                "jwxt.home",
                "curriculum.home",
                "curriculum.target",
                "weizhen.todo",
                "baitong.home",
                "lostfound.home",
                "dining.home",
                "courseeval.home",
            ),
            AppGraph.ui.pages.map { it.routeId.value }.toSet(),
        )
        assertTrue(
            AppGraph.ui.pages.all {
                it.pluginId.value in setOf(
                    "card", "power", "classroom", "library", "focus", "timetable", "grades", "todo",
                    "shiguang", "serviceportal", "campusmap", "directory", "floorplan", "jwxt",
                    "curriculum", "weizhen", "learning", "baitong", "lostfound", "dining", "courseeval",
                )
            },
        )
    }

    @Test
    fun `learning plugin exposes assignment store capability without standalone entry or page`() {
        val plugin = requireNotNull(AppGraph.activePlugins.plugin(PluginId.parse("learning")))
        assertEquals(
            setOf(com.upcpocket.app.learning.LearningAssignmentCapabilities.store.id),
            plugin.descriptor.capabilities,
        )
        assertNotNull(AppGraph.learningAssignmentsOrNull)
        assertTrue(AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY).none { it.pluginId.value == "learning" })
        assertTrue(AppGraph.ui.pages.none { it.pluginId.value == "learning" })
    }

    @Test
    fun `assistant is available from general services with a registered page`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.entryId.value == "baitong.home" }
        assertEquals("小石子", entry.title)
        assertEquals(UiCategory.GENERAL, entry.category)
        assertEquals("baitong.home", entry.route?.value)
        assertNotNull(AppGraph.ui.page(entry.route!!))
    }

    @Test
    fun `lost found is registered in general services without account dependencies or default pin`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.entryId.value == "lostfound.home" }
        assertEquals("失物招领", entry.title)
        assertEquals(UiCategory.GENERAL, entry.category)
        assertEquals("lostfound", entry.pluginId.value)
        assertNotNull(AppGraph.ui.page(entry.route!!))
        assertTrue("lostfound.home" !in com.upcpocket.app.data.prefs.UiPrefs.DEFAULT_PINNED_SERVICES)

        val plugin = requireNotNull(AppGraph.activePlugins.plugin(PluginId.parse("lostfound")))
        assertTrue(plugin.descriptor.dependencies.isEmpty())
        assertTrue(plugin.descriptor.capabilities.isEmpty())
    }

    @Test
    fun `dining is registered in life services and bottom nav without account dependencies`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.entryId.value == "dining.home" }
        assertEquals("食堂评价", entry.title)
        assertEquals(UiCategory.LIFE, entry.category)
        assertEquals("dining", entry.pluginId.value)
        assertNotNull(AppGraph.ui.page(entry.route!!))
        assertTrue("dining.home" !in com.upcpocket.app.data.prefs.UiPrefs.DEFAULT_PINNED_SERVICES)

        val plugin = requireNotNull(AppGraph.activePlugins.plugin(PluginId.parse("dining")))
        assertTrue(plugin.descriptor.dependencies.isEmpty())
        assertTrue(plugin.descriptor.capabilities.isEmpty())
    }

    @Test
    fun `course eval is registered in study services without bottom nav or account dependencies`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.entryId.value == "courseeval.home" }
        assertEquals("课程评价", entry.title)
        assertEquals(UiCategory.STUDY, entry.category)
        assertEquals("courseeval", entry.pluginId.value)
        assertNotNull(AppGraph.ui.page(entry.route!!))
        assertTrue("courseeval.home" !in com.upcpocket.app.data.prefs.UiPrefs.DEFAULT_PINNED_SERVICES)
        assertTrue(AppGraph.ui.bottomNav.none { it.route.value == "courseeval.home" })

        val plugin = requireNotNull(AppGraph.activePlugins.plugin(PluginId.parse("courseeval")))
        assertTrue(plugin.descriptor.dependencies.isEmpty())
        assertNotNull(
            AppGraph.activePlugins.capability(
                com.upcpocket.app.courseeval.CourseEvalCapabilities.searchRequests,
            ),
        )
    }

    @Test
    fun `curriculum is registered in study service directory without jwxt or account dependencies`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.entryId.value == "curriculum.home" }
        assertEquals("公开培养方案", entry.title)
        assertEquals(UiCategory.STUDY, entry.category)
        assertEquals("curriculum", entry.pluginId.value)
        assertNotNull(AppGraph.ui.page(entry.route!!))

        val plugin = requireNotNull(AppGraph.activePlugins.plugin(PluginId.parse("curriculum")))
        val targetRoute = com.upcpocket.app.curriculum.CurriculumPlugin.TARGET_ROUTE
        assertNotNull(AppGraph.ui.page(targetRoute))
        assertTrue(AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY).none { it.route == targetRoute })
        assertTrue(plugin.descriptor.dependencies.isEmpty())
        assertEquals(
            setOf(CurriculumCapabilities.progress.id, CurriculumCapabilities.query.id),
            plugin.descriptor.capabilities,
        )
        assertNotNull(AppGraph.activePlugins.capability(CurriculumCapabilities.progress))
        assertNotNull(AppGraph.activePlugins.capability(CurriculumCapabilities.query))
    }

    @Test
    fun `jwxt is registered in study service directory with read capability`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.entryId.value == "jwxt.home" }
        assertEquals("教务系统", entry.title)
        assertEquals(UiCategory.STUDY, entry.category)
        assertEquals("jwxt", entry.pluginId.value)
        assertNotNull(AppGraph.ui.page(entry.route!!))
        assertNotNull(
            AppGraph.activePlugins.capability(com.upcpocket.app.jwxt.JwxtCapabilities.read),
        )
    }

    @Test
    fun `floor plan is an offline study service without a campus map dependency`() {
        val entry = AppGraph.ui.entriesFor(UiSurface.SERVICE_DIRECTORY)
            .single { it.title == "古镇口教学楼平面图" }

        assertEquals("floorplan.home", entry.entryId.value)
        assertEquals(FloorPlanPlugin.ROUTE, entry.route)
        assertEquals("floorplan", entry.pluginId.value)
        assertEquals(UiCategory.STUDY, entry.category)
        assertTrue(entry.keywords.contains("卓越教学楼"))
        assertTrue(entry.keywords.contains("古镇口教学楼"))
        assertTrue(entry.keywords.contains("惟实楼"))
        assertTrue(entry.keywords.contains("古镇口"))
        assertTrue(entry.keywords.contains("平面图"))
        assertTrue(entry.keywords.contains("楼层"))
        assertTrue(entry.keywords.contains("房号"))
        assertNotNull(AppGraph.ui.page(FloorPlanPlugin.ROUTE))

        val plugin = AppGraph.activePlugins.plugin(PluginId.parse("floorplan"))
        assertNotNull(plugin)
        val active = requireNotNull(plugin) { "floorplan 插件应已激活" }
        assertTrue(active.descriptor.dependencies.isEmpty())
        assertTrue(active.descriptor.capabilities.isEmpty())
    }
}
