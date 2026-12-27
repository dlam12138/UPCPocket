package com.upcpocket.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.upcpocket.app.curriculum.CurriculumTarget
import com.upcpocket.app.designsystem.AppFontFamily
import com.upcpocket.app.designsystem.DEFAULT_CUSTOM_BACKGROUND_OPACITY
import com.upcpocket.app.designsystem.DEFAULT_CUSTOM_THEME_SEED_ARGB
import com.upcpocket.app.designsystem.MAX_CUSTOM_BACKGROUND_OPACITY
import com.upcpocket.app.designsystem.MIN_CUSTOM_BACKGROUND_OPACITY
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.WidgetAppearance
import com.upcpocket.app.timetable.TimetableDisplayMode
import com.upcpocket.app.timetable.TimetableModuleId
import androidx.datastore.preferences.core.floatPreferencesKey
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UiPrefsStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            File(temp.newFolder(), "ui_prefs.preferences_pb")
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `diagnostic preference defaults on only when missing and persists off`() = runBlocking {
        val prefs = UiPrefsStore(dataStore)
        assertTrue(prefs.flow.first().diagnosticsEnabled)
        prefs.setDiagnosticsEnabled(false)
        assertFalse(UiPrefsStore(dataStore).flow.first().diagnosticsEnabled)
    }

    @Test
    fun `curriculum target persists together and replaces optional direction`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertNull(store.curriculumTarget.first())
        val first = CurriculumTarget("2025", "college", "major", "direction")
        store.saveCurriculumTarget(first)
        assertEquals(first, UiPrefsStore(dataStore).curriculumTarget.first())
        val next = CurriculumTarget("2026", "college2", "major2")
        store.saveCurriculumTarget(next)
        assertEquals(next, UiPrefsStore(dataStore).curriculumTarget.first())
        store.saveCurriculumTarget(first)
        store.clearCurriculumTarget()
        assertNull(UiPrefsStore(dataStore).curriculumTarget.first())
        val cleared = dataStore.data.first()
        listOf("cohort", "college", "major", "direction").forEach { suffix ->
            assertFalse(cleared.contains(stringPreferencesKey("curriculum_target_$suffix")))
        }
    }

    @Test
    fun `unset pins use the four defaults`() = runBlocking {
        assertEquals(UiPrefs.DEFAULT_PINNED_SERVICES, UiPrefsStore(dataStore).flow.first().pinnedServiceIds)
    }

    @Test
    fun `curriculum manual assignment persists across store instances and clears per course`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        val first = CurriculumTarget("2024", "chem", "major-1")
        val second = CurriculumTarget("2024", "chem", "major-2", "dirA")
        assertEquals(emptyMap<String, Map<String, String>>(), store.curriculumManualAssignments.first())

        store.setCurriculumManualAssignment(first, "n:管理学基础", "under_required")
        store.setCurriculumManualAssignment(second, "c:GE1", "under_elective")
        val reopened = UiPrefsStore(dataStore)
        assertEquals(mapOf("n:管理学基础" to "under_required"), reopened.curriculumManualAssignments.first()[
            listOf(first.cohort, first.collegeId, first.majorId, "").joinToString("|")
        ])
        assertEquals(mapOf("c:GE1" to "under_elective"), reopened.curriculumManualAssignments.first()[
            listOf(second.cohort, second.collegeId, second.majorId, "dirA").joinToString("|")
        ])

        store.setCurriculumManualAssignment(first, "n:管理学基础", null)
        val afterClear = UiPrefsStore(dataStore).curriculumManualAssignments.first()
        assertFalse(afterClear.containsKey(listOf(first.cohort, first.collegeId, first.majorId, "").joinToString("|")))
        assertEquals(1, afterClear.size)
    }

    @Test
    fun `explicitly unpinning every default stays empty`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        UiPrefs.DEFAULT_PINNED_SERVICES.forEach { store.togglePinnedService(it) }

        assertEquals(emptySet<String>(), UiPrefsStore(dataStore).flow.first().pinnedServiceIds)
    }

    @Test
    fun `preferred campus defaults to all when unset or unknown`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertEquals(PreferredCampus.ALL, store.flow.first().preferredCampus)

        dataStore.edit { it[stringPreferencesKey("preferred_campus")] = "SYNTHETIC_CAMPUS" }
        assertEquals(PreferredCampus.ALL, UiPrefsStore(dataStore).flow.first().preferredCampus)

        store.setPreferredCampus(PreferredCampus.GUZHENKOU)
        assertEquals(PreferredCampus.GUZHENKOU, UiPrefsStore(dataStore).flow.first().preferredCampus)
    }

    @Test
    fun `todo host placement defaults to timetable when unset or unknown`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertEquals(TodoHostPlacement.TIMETABLE, store.flow.first().todoHostPlacement)

        dataStore.edit { it[stringPreferencesKey("todo_host_placement")] = "SYNTHETIC_HOST" }
        assertEquals(
            TodoHostPlacement.TIMETABLE,
            UiPrefsStore(dataStore).flow.first().todoHostPlacement,
        )

        store.setTodoHostPlacement(TodoHostPlacement.FOCUS)
        assertEquals(
            TodoHostPlacement.FOCUS,
            UiPrefsStore(dataStore).flow.first().todoHostPlacement,
        )

        store.setTodoHostPlacement(TodoHostPlacement.TIMETABLE)
        assertEquals(
            TodoHostPlacement.TIMETABLE,
            UiPrefsStore(dataStore).flow.first().todoHostPlacement,
        )
    }

    @Test
    fun `timetable display mode defaults to all when unset or unknown and persists`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertEquals(TimetableDisplayMode.ALL, store.flow.first().timetableDisplayMode)

        dataStore.edit { it[stringPreferencesKey("timetable_display_mode")] = "SYNTHETIC_MODE" }
        assertEquals(
            TimetableDisplayMode.ALL,
            UiPrefsStore(dataStore).flow.first().timetableDisplayMode,
        )

        store.setTimetableDisplayMode(TimetableDisplayMode.COURSES_ONLY)
        assertEquals(
            TimetableDisplayMode.COURSES_ONLY,
            UiPrefsStore(dataStore).flow.first().timetableDisplayMode,
        )

        store.setTimetableDisplayMode(TimetableDisplayMode.ALL)
        assertEquals(
            TimetableDisplayMode.ALL,
            UiPrefsStore(dataStore).flow.first().timetableDisplayMode,
        )
    }

    @Test
    fun `widget appearance defaults to solid and persists independently`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertEquals(WidgetAppearance.SOLID, store.flow.first().widgetAppearance)

        store.setWidgetAppearance(WidgetAppearance.GLASS)

        assertEquals(WidgetAppearance.GLASS, store.widgetAppearanceNow())
        assertEquals(WidgetAppearance.GLASS, UiPrefsStore(dataStore).flow.first().widgetAppearance)
    }

    @Test
    fun `module orders default cleanly, normalize unknown entries, and persist`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertEquals(HomeModuleId.DEFAULT_ORDER, store.flow.first().homeModuleOrder)
        assertEquals(TimetableModuleId.DEFAULT_ORDER, store.flow.first().timetableModuleOrder)

        dataStore.edit {
            it[stringPreferencesKey("home_module_order")] = "CARD,UNKNOWN,CARD,SERVICES"
            it[stringPreferencesKey("timetable_module_order")] = "UNKNOWN,TIMETABLE"
        }
        assertEquals(
            listOf(
                HomeModuleId.CARD,
                HomeModuleId.SERVICES,
                HomeModuleId.TIMETABLE,
                HomeModuleId.TODO,
                HomeModuleId.TEACHING_WEEK,
            ),
            UiPrefsStore(dataStore).flow.first().homeModuleOrder,
        )
        assertEquals(
            listOf(
                TimetableModuleId.TIMETABLE,
                TimetableModuleId.TODO_SCHEDULE,
                TimetableModuleId.PERSONAL_AGENDA,
            ),
            UiPrefsStore(dataStore).flow.first().timetableModuleOrder,
        )

        val customHome = listOf(
            HomeModuleId.TEACHING_WEEK,
            HomeModuleId.TODO,
            HomeModuleId.CARD,
            HomeModuleId.TIMETABLE,
            HomeModuleId.SERVICES,
        )
        val customTimetable = listOf(
            TimetableModuleId.TIMETABLE,
            TimetableModuleId.PERSONAL_AGENDA,
            TimetableModuleId.TODO_SCHEDULE,
        )
        // 排序写回只在拖动开关开启时生效。
        store.setModuleReorderEnabled(true)
        store.setHomeModuleOrder(customHome)
        store.setTimetableModuleOrder(customTimetable)

        val reloaded = UiPrefsStore(dataStore).flow.first()
        assertEquals(customHome, reloaded.homeModuleOrder)
        assertEquals(customTimetable, reloaded.timetableModuleOrder)
    }

    @Test
    fun `module reorder defaults off, gates order writes, and keeps saved orders when disabled`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertFalse(store.flow.first().moduleReorderEnabled)

        val customHome = listOf(
            HomeModuleId.CARD,
            HomeModuleId.TODO,
            HomeModuleId.SERVICES,
            HomeModuleId.TIMETABLE,
            HomeModuleId.TEACHING_WEEK,
        )
        val customTimetable = listOf(
            TimetableModuleId.TIMETABLE,
            TimetableModuleId.PERSONAL_AGENDA,
            TimetableModuleId.TODO_SCHEDULE,
        )

        // 缺键即关闭：迟到的拖动回调不写顺序，两页继续使用默认顺序。
        store.setHomeModuleOrder(customHome)
        store.setTimetableModuleOrder(customTimetable)
        val disabled = store.flow.first()
        assertEquals(HomeModuleId.DEFAULT_ORDER, disabled.homeModuleOrder)
        assertEquals(TimetableModuleId.DEFAULT_ORDER, disabled.timetableModuleOrder)

        store.setModuleReorderEnabled(true)
        assertTrue(store.flow.first().moduleReorderEnabled)
        store.setHomeModuleOrder(customHome)
        store.setTimetableModuleOrder(customTimetable)
        val enabled = store.flow.first()
        assertEquals(customHome, enabled.homeModuleOrder)
        assertEquals(customTimetable, enabled.timetableModuleOrder)

        // 关闭后保留已保存顺序，重新开启可继续使用。
        store.setModuleReorderEnabled(false)
        val off = store.flow.first()
        assertFalse(off.moduleReorderEnabled)
        assertEquals(customHome, off.homeModuleOrder)
        assertEquals(customTimetable, off.timetableModuleOrder)
    }

    @Test
    fun `home hidden modules default empty ignore unknown ids and do not change pins`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertTrue(store.flow.first().hiddenHomeModules.isEmpty())

        dataStore.edit {
            it[stringSetPreferencesKey("home_hidden_modules")] = setOf("TODO", "CARD", "UNKNOWN")
        }
        assertEquals(
            setOf(HomeModuleId.TODO, HomeModuleId.CARD),
            store.flow.first().hiddenHomeModules,
        )

        val pinsBefore = store.flow.first().pinnedServiceIds
        store.setHomeModuleVisible(HomeModuleId.SERVICES, visible = false)
        val hidden = store.flow.first()
        assertEquals(
            setOf(HomeModuleId.TODO, HomeModuleId.CARD, HomeModuleId.SERVICES),
            hidden.hiddenHomeModules,
        )
        assertEquals(pinsBefore, hidden.pinnedServiceIds)

        store.setHomeModuleVisible(HomeModuleId.SERVICES, visible = true)
        assertEquals(
            setOf(HomeModuleId.TODO, HomeModuleId.CARD),
            store.flow.first().hiddenHomeModules,
        )
    }

    @Test
    fun `home reorder reads latest hidden modules and preserves their original slots`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        store.setModuleReorderEnabled(true)
        store.setHomeModuleVisible(HomeModuleId.CARD, visible = false)

        store.setHomeModuleOrder(
            listOf(HomeModuleId.SERVICES, HomeModuleId.TIMETABLE, HomeModuleId.TODO, HomeModuleId.CARD),
        )
        assertEquals(
            listOf(
                HomeModuleId.SERVICES,
                HomeModuleId.CARD,
                HomeModuleId.TIMETABLE,
                HomeModuleId.TODO,
                HomeModuleId.TEACHING_WEEK,
            ),
            store.flow.first().homeModuleOrder,
        )

        // Visibility changes after the drag began; its stale service item is filtered from the
        // commit while the newly hidden item stays in its latest persisted slot.
        store.setHomeModuleVisible(HomeModuleId.SERVICES, visible = false)
        store.setHomeModuleOrder(
            listOf(HomeModuleId.TODO, HomeModuleId.SERVICES, HomeModuleId.TIMETABLE),
        )
        assertEquals(
            listOf(
                HomeModuleId.SERVICES,
                HomeModuleId.CARD,
                HomeModuleId.TODO,
                HomeModuleId.TIMETABLE,
                HomeModuleId.TEACHING_WEEK,
            ),
            store.flow.first().homeModuleOrder,
        )
    }

    @Test
    fun `home overview mask and hero banner keep backward compatible defaults and persist`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        val oldInstallation = store.flow.first()
        assertFalse(oldInstallation.homeOverviewMasked)
        assertTrue(oldInstallation.homeHeroBannerEnabled)
        assertTrue(oldInstallation.homeMottoEnabled)
        assertEquals(HomeMottoMode.RANDOM_POEM, oldInstallation.homeMottoMode)
        assertEquals("", oldInstallation.homeCustomMotto)

        // A previously stored CARD enum remains readable even though the default order changed.
        dataStore.edit {
            it[stringPreferencesKey("home_module_order")] = "CARD,TODO,SERVICES,TIMETABLE"
        }
        assertEquals(
            listOf(
                HomeModuleId.CARD,
                HomeModuleId.TODO,
                HomeModuleId.SERVICES,
                HomeModuleId.TIMETABLE,
                HomeModuleId.TEACHING_WEEK,
            ),
            store.flow.first().homeModuleOrder,
        )

        store.setHomeOverviewMasked(true)
        store.setHomeHeroBannerEnabled(false)
        store.setHomeMottoEnabled(false)
        val reloaded = UiPrefsStore(dataStore).flow.first()
        assertTrue(reloaded.homeOverviewMasked)
        assertFalse(reloaded.homeHeroBannerEnabled)
        assertFalse(reloaded.homeMottoEnabled)
        assertEquals(
            listOf(
                HomeModuleId.CARD,
                HomeModuleId.TODO,
                HomeModuleId.SERVICES,
                HomeModuleId.TIMETABLE,
                HomeModuleId.TEACHING_WEEK,
            ),
            reloaded.homeModuleOrder,
        )
    }

    @Test
    fun `home motto mode and custom text normalize, fallback cleanly, and survive toggles`() = runBlocking {
        val store = UiPrefsStore(dataStore)

        // 兼容旧版 home_poem_enabled 键与未知模式值。
        dataStore.edit {
            it[booleanPreferencesKey("home_poem_enabled")] = false
            it[stringPreferencesKey("home_motto_mode")] = "SYNTHETIC_MODE"
        }
        val fallback = UiPrefsStore(dataStore).flow.first()
        assertFalse(fallback.homeMottoEnabled)
        assertEquals(HomeMottoMode.RANDOM_POEM, fallback.homeMottoMode)

        store.setHomeMottoEnabled(true)
        store.setHomeMottoMode(HomeMottoMode.CUSTOM)
        store.setHomeCustomMotto("  惟真惟实\n行稳致远  ")
        val custom = UiPrefsStore(dataStore).flow.first()
        assertTrue(custom.homeMottoEnabled)
        assertEquals(HomeMottoMode.CUSTOM, custom.homeMottoMode)
        assertEquals("惟真惟实 行稳致远", custom.homeCustomMotto)

        // 切回随机诗句和关闭总开关时保留自定义座右铭与原模式。
        store.setHomeMottoMode(HomeMottoMode.RANDOM_POEM)
        assertEquals("惟真惟实 行稳致远", UiPrefsStore(dataStore).flow.first().homeCustomMotto)

        store.setHomeMottoMode(HomeMottoMode.CUSTOM)
        store.setHomeMottoEnabled(false)
        val disabled = UiPrefsStore(dataStore).flow.first()
        assertFalse(disabled.homeMottoEnabled)
        assertEquals(HomeMottoMode.CUSTOM, disabled.homeMottoMode)
        assertEquals("惟真惟实 行稳致远", disabled.homeCustomMotto)

        store.setHomeCustomMotto("   ")
        assertEquals("", UiPrefsStore(dataStore).flow.first().homeCustomMotto)
    }

    @Test
    fun `home anniversary defaults off and tolerates missing or unavailable stored values`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        val initial = store.flow.first().homeAnniversary
        assertEquals("", initial.title)
        assertNull(initial.date)
        assertEquals(HomeAnniversaryMode.COUNT_DOWN, initial.mode)
        assertFalse(initial.visible)
        assertEquals(HomeAnniversaryScale.X1, initial.scale)

        val date = LocalDate.of(2026, 11, 24)
        dataStore.edit {
            it[stringPreferencesKey("home_anniversary_title")] = "校庆"
            it[longPreferencesKey("home_anniversary_epoch_day")] = date.toEpochDay()
            it[stringPreferencesKey("home_anniversary_mode")] = "SYNTHETIC_MODE"
            it[booleanPreferencesKey("home_anniversary_visible")] = true
            it[stringPreferencesKey("home_anniversary_scale")] = "SYNTHETIC_SCALE"
        }
        val unknownMode = UiPrefsStore(dataStore).flow.first().homeAnniversary
        assertEquals("校庆", unknownMode.title)
        assertEquals(date, unknownMode.date)
        assertEquals(HomeAnniversaryMode.COUNT_DOWN, unknownMode.mode)
        assertTrue(unknownMode.visible)
        assertEquals(HomeAnniversaryScale.X1, unknownMode.scale)

        // 历史脏数据或损坏的 epoch day 不能阻止首页读取，按“没有可用日期”处理。
        dataStore.edit {
            it[longPreferencesKey("home_anniversary_epoch_day")] = Long.MAX_VALUE
        }
        val unavailableDate = UiPrefsStore(dataStore).flow.first().homeAnniversary
        assertNull(unavailableDate.date)
        assertEquals("校庆", unavailableDate.title)
    }

    @Test
    fun `home anniversary saves all fields once and hiding keeps the saved values`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        val date = LocalDate.of(2026, 9, 1)
        store.saveHomeAnniversary(
            HomeAnniversarySettings(
                title = "  入学纪念日  ",
                date = date,
                mode = HomeAnniversaryMode.COUNT_UP,
                visible = true,
                scale = HomeAnniversaryScale.X1_5,
            ),
        )

        val shown = UiPrefsStore(dataStore).flow.first().homeAnniversary
        assertEquals("入学纪念日", shown.title)
        assertEquals(date, shown.date)
        assertEquals(HomeAnniversaryMode.COUNT_UP, shown.mode)
        assertTrue(shown.visible)
        assertEquals(HomeAnniversaryScale.X1_5, shown.scale)

        store.saveHomeAnniversary(shown.copy(visible = false))
        val hidden = UiPrefsStore(dataStore).flow.first().homeAnniversary
        assertFalse(hidden.visible)
        assertEquals("入学纪念日", hidden.title)
        assertEquals(date, hidden.date)
        assertEquals(HomeAnniversaryMode.COUNT_UP, hidden.mode)

        // 缺标题不写，避免未完成表单覆盖已保存内容。
        store.saveHomeAnniversary(
            HomeAnniversarySettings(
                title = "   ",
                date = date.plusDays(1),
                mode = HomeAnniversaryMode.COUNT_DOWN,
                visible = true,
            ),
        )
        assertEquals(hidden, UiPrefsStore(dataStore).flow.first().homeAnniversary)
    }

    @Test
    fun `custom theme seed and custom background opacity default, clamp, and persist`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        val initial = store.flow.first()
        assertEquals(DEFAULT_CUSTOM_THEME_SEED_ARGB, initial.customThemeSeedArgb)
        assertEquals(DEFAULT_CUSTOM_BACKGROUND_OPACITY, initial.customBackgroundOpacity, 0.0001f)

        store.setCustomThemeSeed(0x00D81B60)
        val afterSeed = store.flow.first()
        assertEquals(ThemePreset.CUSTOM, afterSeed.themePreset)
        assertEquals(0xFFD81B60.toInt(), afterSeed.customThemeSeedArgb)

        store.setCustomBackgroundOpacity(0.75f)
        assertEquals(0.75f, store.flow.first().customBackgroundOpacity, 0.0001f)

        dataStore.edit { it[floatPreferencesKey("custom_background_opacity")] = 9.9f }
        assertEquals(MAX_CUSTOM_BACKGROUND_OPACITY, store.flow.first().customBackgroundOpacity, 0.0001f)

        store.setCustomBackgroundOpacity(0.01f)
        assertEquals(MIN_CUSTOM_BACKGROUND_OPACITY, store.flow.first().customBackgroundOpacity, 0.0001f)
    }

    @Test
    fun `font family defaults to serif falls back on unknown values and persists`() = runBlocking {
        val store = UiPrefsStore(dataStore)
        assertEquals(AppFontFamily.SERIF, store.flow.first().fontFamily)

        dataStore.edit { it[stringPreferencesKey("app_font_family")] = "UNKNOWN_FONT" }
        assertEquals(AppFontFamily.SERIF, UiPrefsStore(dataStore).flow.first().fontFamily)

        store.setFontFamily(AppFontFamily.SYSTEM)
        assertEquals(AppFontFamily.SYSTEM, UiPrefsStore(dataStore).flow.first().fontFamily)

        store.setFontFamily(AppFontFamily.SERIF)
        assertEquals(AppFontFamily.SERIF, UiPrefsStore(dataStore).flow.first().fontFamily)
    }
}
