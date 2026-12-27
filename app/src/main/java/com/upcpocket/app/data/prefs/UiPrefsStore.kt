package com.upcpocket.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.upcpocket.app.curriculum.CurriculumTarget
import com.upcpocket.app.designsystem.AppFontFamily
import com.upcpocket.app.designsystem.DEFAULT_CUSTOM_BACKGROUND_OPACITY
import com.upcpocket.app.designsystem.DEFAULT_CUSTOM_THEME_SEED_ARGB
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.WidgetAppearance
import com.upcpocket.app.designsystem.normalizeOpaqueSeedArgb
import com.upcpocket.app.designsystem.sanitizeCustomBackgroundOpacity
import com.upcpocket.app.timetable.TimetableDisplayMode
import com.upcpocket.app.timetable.TimetableModuleId
import com.upcpocket.app.ui.components.mergeReorderedSubset
import com.upcpocket.app.ui.components.normalizeModuleOrder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 全应用偏好。
 *
 * 轻量版删掉了课表相关的格子样式、壁纸、演示模式与教学周参数；
 * 这些旧键即使还留在用户的 DataStore 文件里也不会被读取或写回。
 */
data class UiPrefs(
    /** 全应用配色预设（默认跟随系统壁纸动态取色） */
    val themePreset: ThemePreset = ThemePreset.DYNAMIC,
    /** 取色卡模式保存的自定义主题种子色（ARGB，始终不透明）。 */
    val customThemeSeedArgb: Int = DEFAULT_CUSTOM_THEME_SEED_ARGB,
    /** 自定义背景图可见度（0.15..0.90），越高图片越清晰、遮罩越轻。 */
    val customBackgroundOpacity: Float = DEFAULT_CUSTOM_BACKGROUND_OPACITY,
    /** 校园卡余额卡片自定义背景图可见度（0.15..0.90）。 */
    val customCardBackgroundOpacity: Float = DEFAULT_CUSTOM_BACKGROUND_OPACITY,
    /** 深浅色（默认跟随系统） */
    val darkMode: DarkMode = DarkMode.SYSTEM,
    /** Launcher widget background; independent from the app's Compose style. */
    val widgetAppearance: WidgetAppearance = WidgetAppearance.SOLID,
    /**
     * 记住学校登录：把图书馆座位业务签发的 token 用 Keystore 加密保存。
     * 默认关闭。这只是图书馆 token 偏好，不是统一学校账号密码的保存同意；
     * 关闭或“退出学校登录”会清理持久副本。校园卡余额不需要登录。
     */
    val rememberSchoolLogin: Boolean = false,
    /** 本机诊断事件开关；默认开启，只写私有目录，由用户主动导出。 */
    val diagnosticsEnabled: Boolean = true,
    /**
     * 唐岛湾电费上次选的楼号与房间号。
     *
     * 用户已明确授权记住房间号，方便下次进入和将来的桌面组件直接回填；
     * 两者以同一次 DataStore 编辑保存，提供明确的“清除”动作。
     * 只保存在应用私有空间，不随输入自动发起网络查询。
     */
    val powerBuilding: String = "",
    val powerRoom: String = "",
    /** 古镇口西区本科生电费上次选的楼号、楼层与房间（公开标识，不含学号或凭据）。 */
    val gzkPowerBuildingId: String = "",
    val gzkPowerBuildingName: String = "",
    val gzkPowerFloor: String = "",
    val gzkPowerFloorName: String = "",
    val gzkPowerRoomId: String = "",
    val gzkPowerRoomName: String = "",
    /** 首页置顶的常用服务 ID 集合；默认置顶高频四项，用户可在「服务」页调整。 */
    val pinnedServiceIds: Set<String> = DEFAULT_PINNED_SERVICES,
    /**
     * 常用校区：设置里选择的默认展示校区。
     *
     * 只改变各功能页的默认范围；页内临时切换不改写这里。缺键或未知值按
     * [PreferredCampus.ALL] 处理，保持旧安装原有的多校区/上次校区行为。
     */
    val preferredCampus: PreferredCampus = PreferredCampus.ALL,
    /**
     * 旧版校园卡余额功能区学号草稿。
     *
     * M2 起仅用于账号设置提示/迁移清理，不再作为余额查询来源；账号绑定后删除。
     */
    val cardStudentId: String = "",
    /** 应用内界面风格；独立于桌面组件，缺键与未知取值默认石油大学风格。旧候选的 `ui_style` 键不读取也不清除。 */
    val uiStyle: UiStyle = UiStyle.UPC,
    /** 应用内字体选择；独立于桌面组件，缺键与未知取值默认衬线字体。 */
    val fontFamily: AppFontFamily = AppFontFamily.SERIF,
    /**
     * 日程待办显示在课表页还是专注页。
     *
     * 只影响一级页内的槽位位置，不改变待办数据、提醒或路由；缺键与未知值
     * 回退 [TodoHostPlacement.TIMETABLE]。
     */
    val todoHostPlacement: TodoHostPlacement = TodoHostPlacement.TIMETABLE,
    /** 首页模块上下排序偏好；缺键或未知值回退 [HomeModuleId.DEFAULT_ORDER]。 */
    val homeModuleOrder: List<HomeModuleId> = HomeModuleId.DEFAULT_ORDER,
    /** 首页隐藏的模块集合；缺键默认为空集，不随学校账号清理。 */
    val hiddenHomeModules: Set<HomeModuleId> = emptySet(),
    /** 首页校园账户数值是否防窥；只影响本机展示，不清理、不改变业务缓存。 */
    val homeOverviewMasked: Boolean = false,
    /** 是否显示首页时段头图；自定义背景存在时仍由页面自动退让。 */
    val homeHeroBannerEnabled: Boolean = true,
    /** 首页座右铭显示开关；复用既有 `home_poem_enabled` 键，缺键默认显示，不随学校账号清理。 */
    val homeMottoEnabled: Boolean = true,
    /** 首页座右铭内容来源；缺键或未知值回退 [HomeMottoMode.RANDOM_POEM]。 */
    val homeMottoMode: HomeMottoMode = HomeMottoMode.RANDOM_POEM,
    /** 首页自定义座右铭文本；关闭或切回随机诗句时保留，不随学校账号清理。 */
    val homeCustomMotto: String = "",
    /** 课表页模块上下排序偏好；缺键或未知值回退 [TimetableModuleId.DEFAULT_ORDER]。 */
    val timetableModuleOrder: List<TimetableModuleId> = TimetableModuleId.DEFAULT_ORDER,
    /**
     * 课表页展示范围：全部或仅看课程。
     *
     * 只控制课表页本机日程待办、个人日程卡与日期日程入口的显隐，不改变课程数据、
     * 选周、学校请求或系统入口；缺键与未知值回退 [TimetableDisplayMode.ALL]。
     */
    val timetableDisplayMode: TimetableDisplayMode = TimetableDisplayMode.ALL,
    /**
     * 是否允许长按拖动首页/课表卡片；缺键默认关闭。
     *
     * 关闭只锁定交互，不影响 [homeModuleOrder] / [timetableModuleOrder] 的渲染与保留。
     */
    val moduleReorderEnabled: Boolean = false,
    /**
     * 首页纪念日：单条标题、日历日期、正/倒计时与首页显示开关。
     *
     * 缺键默认关闭；独立于学校账号，只保存在本机。
     */
    val homeAnniversary: HomeAnniversarySettings = HomeAnniversarySettings(),
    /** 是否已完成或跳过首次使用引导；独立于学校账号，仅保存在本机。 */
    val onboardingCompleted: Boolean = false,
    /** 上次已看过的语义化引导版本键（如 `2.2.4`）；用于避免预览版连发时重复弹出。 */
    val lastSeenGuideRelease: String = "",
    /** DataStore 中是否存在除引导标记外的历史键，用于区分老用户覆盖升级与全新安装。 */
    val hasLegacyStoredPrefs: Boolean = false,
    /** 是否在底栏显示「食堂」Tab；关闭后仍可从「服务 → 校园生活 → 食堂评价」进入。 */
    val diningBottomTabEnabled: Boolean = true,
) {
    companion object {
        val DEFAULT_PINNED_SERVICES = setOf(
            "classroom.free",
            "library.home",
            "power.electricity",
            "shiguang.home",
        )
    }
}

private val Context.uiPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "ui_prefs")

class UiPrefsStore internal constructor(
    private val store: DataStore<Preferences>,
) {

    @Volatile
    private var widgetAppearanceSnapshot: WidgetAppearance = WidgetAppearance.SOLID

    /** Synchronous in-memory value for RemoteViews rendering; never reads DataStore on a receiver. */
    fun widgetAppearanceNow(): WidgetAppearance = widgetAppearanceSnapshot

    constructor(context: Context) : this(context.applicationContext.uiPrefsStore)

    val flow: Flow<UiPrefs> = store.data.map { p ->
        val appearance = WidgetAppearance.fromStoredValue(p[KEY_WIDGET_APPEARANCE])
        widgetAppearanceSnapshot = appearance
        UiPrefs(
            themePreset = p[KEY_THEME_PRESET]?.let { runCatching { ThemePreset.valueOf(it) }.getOrNull() }
                ?: ThemePreset.DYNAMIC,
            customThemeSeedArgb = p[KEY_CUSTOM_THEME_SEED]?.let(::normalizeOpaqueSeedArgb)
                ?: DEFAULT_CUSTOM_THEME_SEED_ARGB,
            customBackgroundOpacity = sanitizeCustomBackgroundOpacity(p[KEY_CUSTOM_BACKGROUND_OPACITY]),
            customCardBackgroundOpacity = sanitizeCustomBackgroundOpacity(p[KEY_CUSTOM_CARD_BACKGROUND_OPACITY]),
            darkMode = p[KEY_DARK_MODE]?.let { runCatching { DarkMode.valueOf(it) }.getOrNull() }
                ?: DarkMode.SYSTEM,
            widgetAppearance = appearance,
            rememberSchoolLogin = p[KEY_REMEMBER_SCHOOL_LOGIN] ?: false,
            diagnosticsEnabled = p[KEY_DIAGNOSTICS_ENABLED] ?: true,
            powerBuilding = p[KEY_POWER_BUILDING].orEmpty(),
            powerRoom = p[KEY_POWER_ROOM].orEmpty(),
            gzkPowerBuildingId = p[KEY_GZK_POWER_BUILDING_ID].orEmpty(),
            gzkPowerBuildingName = p[KEY_GZK_POWER_BUILDING_NAME].orEmpty(),
            gzkPowerFloor = p[KEY_GZK_POWER_FLOOR].orEmpty(),
            gzkPowerFloorName = p[KEY_GZK_POWER_FLOOR_NAME].orEmpty(),
            gzkPowerRoomId = p[KEY_GZK_POWER_ROOM_ID].orEmpty(),
            gzkPowerRoomName = p[KEY_GZK_POWER_ROOM_NAME].orEmpty(),
            // An absent key is an older/unconfigured installation; a present empty set is
            // an intentional choice to pin nothing.
            pinnedServiceIds = if (p.contains(KEY_PINNED_SERVICES)) {
                p[KEY_PINNED_SERVICES].orEmpty()
            } else {
                UiPrefs.DEFAULT_PINNED_SERVICES
            },
            cardStudentId = p[KEY_CARD_STUDENT_ID].orEmpty(),
            preferredCampus = PreferredCampus.fromStoredValue(p[KEY_PREFERRED_CAMPUS]),
            uiStyle = when (val stored = p[KEY_UI_STYLE]) {
                "LIQUID_GLASS" -> UiStyle.COMMA_GLASS
                else -> stored?.let { runCatching { UiStyle.valueOf(it) }.getOrNull() } ?: UiStyle.UPC
            },
            fontFamily = AppFontFamily.fromStoredValue(p[KEY_FONT_FAMILY]),
            todoHostPlacement = TodoHostPlacement.fromStoredValue(p[KEY_TODO_HOST_PLACEMENT]),
            homeModuleOrder = HomeModuleId.fromStoredValue(p[KEY_HOME_MODULE_ORDER]),
            hiddenHomeModules = HomeModuleId.fromStoredHiddenModules(p[KEY_HOME_HIDDEN_MODULES]),
            homeOverviewMasked = p[KEY_HOME_OVERVIEW_MASKED] ?: false,
            homeHeroBannerEnabled = p[KEY_HOME_HERO_BANNER_ENABLED] ?: true,
            homeMottoEnabled = p[KEY_HOME_POEM_ENABLED] ?: true,
            homeMottoMode = HomeMottoMode.fromStoredValue(p[KEY_HOME_MOTTO_MODE]),
            homeCustomMotto = normalizeHomeCustomMotto(p[KEY_HOME_CUSTOM_MOTTO].orEmpty()),
            timetableModuleOrder = TimetableModuleId.fromStoredValue(p[KEY_TIMETABLE_MODULE_ORDER]),
            timetableDisplayMode = TimetableDisplayMode.fromStoredValue(
                p[KEY_TIMETABLE_DISPLAY_MODE],
            ),
            moduleReorderEnabled = p[KEY_MODULE_REORDER_ENABLED] ?: false,
            homeAnniversary = HomeAnniversarySettings(
                title = p[KEY_HOME_ANNIVERSARY_TITLE].orEmpty(),
                date = p[KEY_HOME_ANNIVERSARY_EPOCH_DAY]?.let { epochDay ->
                    runCatching { LocalDate.ofEpochDay(epochDay) }.getOrNull()
                },
                mode = HomeAnniversaryMode.fromStoredValue(p[KEY_HOME_ANNIVERSARY_MODE]),
                visible = p[KEY_HOME_ANNIVERSARY_VISIBLE] ?: false,
                scale = HomeAnniversaryScale.fromStoredValue(p[KEY_HOME_ANNIVERSARY_SCALE]),
            ),
            onboardingCompleted = p[KEY_ONBOARDING_COMPLETED] ?: false,
            lastSeenGuideRelease = p[KEY_LAST_SEEN_GUIDE_RELEASE].orEmpty(),
            hasLegacyStoredPrefs = p.asMap().keys.any {
                it != KEY_ONBOARDING_COMPLETED && it != KEY_LAST_SEEN_GUIDE_RELEASE
            },
            diningBottomTabEnabled = p[KEY_DINING_BOTTOM_TAB_ENABLED] ?: true,
        )
    }

    /** 用户主动选择的公开方案标识，独立于学校账号。 */
    val curriculumTarget: Flow<CurriculumTarget?> = store.data.map { p ->
        val cohort = p[KEY_CURRICULUM_COHORT]?.takeIf { it.isNotBlank() }
        val college = p[KEY_CURRICULUM_COLLEGE]?.takeIf { it.isNotBlank() }
        val major = p[KEY_CURRICULUM_MAJOR]?.takeIf { it.isNotBlank() }
        if (cohort == null || college == null || major == null) null else CurriculumTarget(
            cohort, college, major, p[KEY_CURRICULUM_DIRECTION]?.takeIf { it.isNotBlank() },
        )
    }

    suspend fun saveCurriculumTarget(target: CurriculumTarget) = store.edit { p ->
        require(target.cohort.isNotBlank() && target.collegeId.isNotBlank() && target.majorId.isNotBlank())
        p[KEY_CURRICULUM_COHORT] = target.cohort
        p[KEY_CURRICULUM_COLLEGE] = target.collegeId
        p[KEY_CURRICULUM_MAJOR] = target.majorId
        val direction = target.directionCode
        if (direction.isNullOrBlank()) p.remove(KEY_CURRICULUM_DIRECTION)
        else p[KEY_CURRICULUM_DIRECTION] = direction
    }

    suspend fun clearCurriculumTarget() = store.edit { p ->
        p.remove(KEY_CURRICULUM_COHORT)
        p.remove(KEY_CURRICULUM_COLLEGE)
        p.remove(KEY_CURRICULUM_MAJOR)
        p.remove(KEY_CURRICULUM_DIRECTION)
    }

    val curriculumManualAssignments: Flow<Map<String, Map<String, String>>> = store.data.map { p ->
        parseCurriculumManualAssignments(p[KEY_CURRICULUM_MANUAL_ASSIGNMENTS])
    }

    suspend fun setCurriculumManualAssignment(target: CurriculumTarget, courseKey: String, moduleKey: String?) = store.edit { p ->
        val targetKey = listOf(target.cohort, target.collegeId, target.majorId, target.directionCode.orEmpty()).joinToString("|")
        val current = parseCurriculumManualAssignments(p[KEY_CURRICULUM_MANUAL_ASSIGNMENTS]).toMutableMap()
        val forTarget = current[targetKey].orEmpty().toMutableMap()
        if (moduleKey.isNullOrBlank()) forTarget.remove(courseKey) else forTarget[courseKey] = moduleKey
        if (forTarget.isEmpty()) current.remove(targetKey) else current[targetKey] = forTarget
        if (current.isEmpty()) p.remove(KEY_CURRICULUM_MANUAL_ASSIGNMENTS)
        else p[KEY_CURRICULUM_MANUAL_ASSIGNMENTS] = serializeCurriculumManualAssignments(current)
    }

    private fun parseCurriculumManualAssignments(raw: String?): Map<String, Map<String, String>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = Json.parseToJsonElement(raw) as? JsonObject ?: return emptyMap()
            root.entries.take(MAX_CURRICULUM_MANUAL_TARGETS).mapNotNull { (target, value) ->
                val obj = value as? JsonObject ?: return@mapNotNull null
                if (target.isBlank() || target.length > 200) return@mapNotNull null
                val courses = obj.entries.take(MAX_CURRICULUM_MANUAL_COURSES).mapNotNull { (course, category) ->
                    val module = (category as? JsonPrimitive)?.contentOrNull
                    if (course.isBlank() || course.length > 200 || module.isNullOrBlank() || module.length > 80) null
                    else course to module
                }.toMap()
                if (courses.isEmpty()) null else target to courses
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun serializeCurriculumManualAssignments(value: Map<String, Map<String, String>>): String =
        buildJsonObject {
            value.forEach { (target, courses) ->
                put(target, buildJsonObject {
                    courses.forEach { (course, module) -> put(course, JsonPrimitive(module)) }
                })
            }
        }.toString()

    suspend fun togglePinnedService(entryId: String) = store.edit { p ->
        val current = if (p.contains(KEY_PINNED_SERVICES)) {
            p[KEY_PINNED_SERVICES].orEmpty()
        } else {
            UiPrefs.DEFAULT_PINNED_SERVICES
        }
        p[KEY_PINNED_SERVICES] = if (entryId in current) current - entryId else current + entryId
    }

    /** “记住学校登录”开关。清理动作由调用方负责（token/密文/Cookie）。 */
    suspend fun setRememberSchoolLogin(v: Boolean) =
        store.edit { it[KEY_REMEMBER_SCHOOL_LOGIN] = v }

    suspend fun setDiagnosticsEnabled(v: Boolean) =
        store.edit { it[KEY_DIAGNOSTICS_ENABLED] = v }

    /**
     * 一次编辑同时保存楼号与房间号，避免两个字段在不同版本/进程里各写一半。
     * 空串表示删除对应键。
     */
    suspend fun savePowerInput(building: String, room: String) = store.edit { p ->
        if (building.isBlank()) p.remove(KEY_POWER_BUILDING) else p[KEY_POWER_BUILDING] = building
        if (room.isBlank()) p.remove(KEY_POWER_ROOM) else p[KEY_POWER_ROOM] = room
    }

    suspend fun clearPowerInput() = store.edit { p ->
        p.remove(KEY_POWER_BUILDING)
        p.remove(KEY_POWER_ROOM)
    }

    suspend fun saveGuzhenkouPowerInput(
        buildingId: String,
        buildingName: String,
        floor: String,
        floorName: String,
        roomId: String,
        roomName: String,
    ) = store.edit { p ->
        fun setOrRemove(key: Preferences.Key<String>, value: String) {
            if (value.isBlank()) p.remove(key) else p[key] = value
        }
        setOrRemove(KEY_GZK_POWER_BUILDING_ID, buildingId)
        setOrRemove(KEY_GZK_POWER_BUILDING_NAME, buildingName)
        setOrRemove(KEY_GZK_POWER_FLOOR, floor)
        setOrRemove(KEY_GZK_POWER_FLOOR_NAME, floorName)
        setOrRemove(KEY_GZK_POWER_ROOM_ID, roomId)
        setOrRemove(KEY_GZK_POWER_ROOM_NAME, roomName)
    }

    suspend fun clearGuzhenkouPowerInput() = store.edit { p ->
        p.remove(KEY_GZK_POWER_BUILDING_ID)
        p.remove(KEY_GZK_POWER_BUILDING_NAME)
        p.remove(KEY_GZK_POWER_FLOOR)
        p.remove(KEY_GZK_POWER_FLOOR_NAME)
        p.remove(KEY_GZK_POWER_ROOM_ID)
        p.remove(KEY_GZK_POWER_ROOM_NAME)
    }

    /** 旧版学号草稿；只服务迁移提示，不再作为余额查询来源。 */
    suspend fun setCardStudentId(v: String) = store.edit { p ->
        if (v.isBlank()) p.remove(KEY_CARD_STUDENT_ID) else p[KEY_CARD_STUDENT_ID] = v
    }

    suspend fun clearCardStudentId() = store.edit { p -> p.remove(KEY_CARD_STUDENT_ID) }

    suspend fun setThemePreset(v: ThemePreset) = store.edit { p -> p[KEY_THEME_PRESET] = v.name }

    /** 保存取色卡种子色并切换到自定义配色模式，仅修改本机外观偏好。 */
    suspend fun setCustomThemeSeed(argb: Int) = store.edit { p ->
        p[KEY_CUSTOM_THEME_SEED] = normalizeOpaqueSeedArgb(argb)
        p[KEY_THEME_PRESET] = ThemePreset.CUSTOM.name
    }

    /** 保存自定义背景可见度；自动限制在保证可读性的区间。 */
    suspend fun setCustomBackgroundOpacity(opacity: Float) = store.edit { p ->
        p[KEY_CUSTOM_BACKGROUND_OPACITY] = sanitizeCustomBackgroundOpacity(opacity)
    }

    /** 保存校园卡余额卡片自定义背景可见度；自动限制在保证可读性的区间。 */
    suspend fun setCustomCardBackgroundOpacity(opacity: Float) = store.edit { p ->
        p[KEY_CUSTOM_CARD_BACKGROUND_OPACITY] = sanitizeCustomBackgroundOpacity(opacity)
    }

    suspend fun setDarkMode(v: DarkMode) = store.edit { p -> p[KEY_DARK_MODE] = v.name }

    /** 只保存本机默认展示校区；不触发任何校园请求。 */
    suspend fun setPreferredCampus(v: PreferredCampus) =
        store.edit { p -> p[KEY_PREFERRED_CAMPUS] = v.name }

    suspend fun setUiStyle(v: UiStyle) = store.edit { p -> p[KEY_UI_STYLE] = v.name }

    /** 只保存本机字体选择；不影响桌面组件或学校账号。 */
    suspend fun setFontFamily(v: AppFontFamily) = store.edit { p -> p[KEY_FONT_FAMILY] = v.name }

    /** 只保存本机展示位置；不移动、改写或重新调度任何待办。 */
    suspend fun setTodoHostPlacement(v: TodoHostPlacement) =
        store.edit { p -> p[KEY_TODO_HOST_PLACEMENT] = v.name }

    /** 只保存拖动开关；关闭后保留既有 [UiPrefs.homeModuleOrder] / [UiPrefs.timetableModuleOrder]。 */
    suspend fun setModuleReorderEnabled(v: Boolean) =
        store.edit { p -> p[KEY_MODULE_REORDER_ENABLED] = v }

    /** 本机首页模块显隐；一笔 edit 同时读取并更新稳定 ID 集合。 */
    suspend fun setHomeModuleVisible(module: HomeModuleId, visible: Boolean) = store.edit { p ->
        val hidden = HomeModuleId.fromStoredHiddenModules(p[KEY_HOME_HIDDEN_MODULES])
            .toMutableSet()
        if (visible) hidden.remove(module) else hidden.add(module)
        if (hidden.isEmpty()) {
            p.remove(KEY_HOME_HIDDEN_MODULES)
        } else {
            p[KEY_HOME_HIDDEN_MODULES] = hidden.mapTo(linkedSetOf()) { it.name }
        }
    }

    /**
     * 只保存本次实际可见且可拖动的首页模块顺序；不触发校园请求或影响业务数据。
     *
     * 同一 edit 内复核拖动开关与最新隐藏集合。隐藏项和未参与本次拖动的固定槽位
     * 保持当前位置，避免显隐变化与迟到的排序回调互相覆盖。
     */
    suspend fun setHomeModuleOrder(reorderedVisible: List<HomeModuleId>) = store.edit { p ->
        if (p[KEY_MODULE_REORDER_ENABLED] != true) return@edit
        val hidden = HomeModuleId.fromStoredHiddenModules(p[KEY_HOME_HIDDEN_MODULES])
        val currentOrder = HomeModuleId.fromStoredValue(p[KEY_HOME_MODULE_ORDER])
        val available = HomeModuleId.DEFAULT_ORDER.toSet()
        val seen = linkedSetOf<HomeModuleId>()
        reorderedVisible.forEach { module ->
            if (module in available && module !in hidden) seen.add(module)
        }
        val merged = mergeReorderedSubset(currentOrder, seen.toList())
        p[KEY_HOME_MODULE_ORDER] = HomeModuleId.toStoredValue(merged)
    }

    /** 防窥开关只保存在本机外观偏好，不触碰校园账号或余额缓存。 */
    suspend fun setHomeOverviewMasked(v: Boolean) =
        store.edit { p -> p[KEY_HOME_OVERVIEW_MASKED] = v }

    /** 头图开关只影响首页绘制；存在自定义背景时首页会自动退让。 */
    suspend fun setHomeHeroBannerEnabled(v: Boolean) =
        store.edit { p -> p[KEY_HOME_HERO_BANNER_ENABLED] = v }

    /** 座右铭开关只控制首页显示；关闭时保留已选模式与自定义文案。 */
    suspend fun setHomeMottoEnabled(v: Boolean) =
        store.edit { p -> p[KEY_HOME_POEM_ENABLED] = v }

    /** 切换座右铭来源；不覆盖已保存的自定义座右铭。 */
    suspend fun setHomeMottoMode(v: HomeMottoMode) =
        store.edit { p -> p[KEY_HOME_MOTTO_MODE] = v.name }

    /** 保存自定义座右铭；为空时移除键。 */
    suspend fun setHomeCustomMotto(v: String) = store.edit { p ->
        val normalized = normalizeHomeCustomMotto(v)
        if (normalized.isEmpty()) {
            p.remove(KEY_HOME_CUSTOM_MOTTO)
        } else {
            p[KEY_HOME_CUSTOM_MOTTO] = normalized
        }
    }

    /**
     * 只保存课表页模块排序偏好；不触发校园请求或影响待办/课表数据。
     *
     * 与首页相同，关闭开关后迟到的回调不写回。
     */
    suspend fun setTimetableModuleOrder(order: List<TimetableModuleId>) = store.edit { p ->
        if (p[KEY_MODULE_REORDER_ENABLED] != true) return@edit
        p[KEY_TIMETABLE_MODULE_ORDER] = TimetableModuleId.toStoredValue(order)
    }

    /** 只保存课表页展示范围；切换不触发学校请求，也不改变已选教学周。 */
    suspend fun setTimetableDisplayMode(v: TimetableDisplayMode) =
        store.edit { p -> p[KEY_TIMETABLE_DISPLAY_MODE] = v.name }

    suspend fun setWidgetAppearance(v: WidgetAppearance) {
        store.edit { p -> p[KEY_WIDGET_APPEARANCE] = v.name }
        widgetAppearanceSnapshot = v
    }

    /**
     * 一次编辑保存首页纪念日的全部字段。
     *
     * 标题去首尾空白；标题为空或日期不可用时不写入，避免把未完成表单落成
     * “已配置”。隐藏时仍写标题、日期与模式，重新打开可恢复上次内容。
     */
    suspend fun saveHomeAnniversary(settings: HomeAnniversarySettings) = store.edit { p ->
        val title = settings.title.trim()
        val date = settings.date
        if (title.isEmpty() || date == null) return@edit
        p[KEY_HOME_ANNIVERSARY_TITLE] = title
        p[KEY_HOME_ANNIVERSARY_EPOCH_DAY] = date.toEpochDay()
        p[KEY_HOME_ANNIVERSARY_MODE] = settings.mode.name
        p[KEY_HOME_ANNIVERSARY_VISIBLE] = settings.visible
        p[KEY_HOME_ANNIVERSARY_SCALE] = settings.scale.name
    }

    /** 标记首次使用引导已完成或跳过，并同步记录当前引导版本键。 */
    suspend fun completeOnboarding(releaseId: String) = store.edit { p ->
        p[KEY_ONBOARDING_COMPLETED] = true
        if (releaseId.isNotBlank()) {
            p[KEY_LAST_SEEN_GUIDE_RELEASE] = releaseId
        }
    }

    /** 标记当前语义版本更新引导已阅；同时确保不再回弹首次引导。 */
    suspend fun markGuideReleaseSeen(releaseId: String) = store.edit { p ->
        p[KEY_ONBOARDING_COMPLETED] = true
        if (releaseId.isNotBlank()) {
            p[KEY_LAST_SEEN_GUIDE_RELEASE] = releaseId
        }
    }

    /** 切换底栏是否显示「食堂」一级 Tab；独立于学校账号清理。 */
    suspend fun setDiningBottomTabEnabled(enabled: Boolean) =
        store.edit { p -> p[KEY_DINING_BOTTOM_TAB_ENABLED] = enabled }

    private companion object {
        const val MAX_CURRICULUM_MANUAL_TARGETS = 32
        const val MAX_CURRICULUM_MANUAL_COURSES = 300
        val KEY_CURRICULUM_COHORT = stringPreferencesKey("curriculum_target_cohort")
        val KEY_CURRICULUM_COLLEGE = stringPreferencesKey("curriculum_target_college")
        val KEY_CURRICULUM_MAJOR = stringPreferencesKey("curriculum_target_major")
        val KEY_CURRICULUM_DIRECTION = stringPreferencesKey("curriculum_target_direction")
        val KEY_CURRICULUM_MANUAL_ASSIGNMENTS = stringPreferencesKey("curriculum_manual_assignments")
        val KEY_THEME_PRESET = stringPreferencesKey("theme_preset")
        val KEY_CUSTOM_THEME_SEED = intPreferencesKey("custom_theme_seed_argb")
        val KEY_CUSTOM_BACKGROUND_OPACITY = floatPreferencesKey("custom_background_opacity")
        val KEY_CUSTOM_CARD_BACKGROUND_OPACITY = floatPreferencesKey("custom_card_background_opacity")
        val KEY_DARK_MODE = stringPreferencesKey("dark_mode")
        val KEY_WIDGET_APPEARANCE = stringPreferencesKey("widget_appearance")
        /**
         * 应用内界面风格。使用独立新键；旧候选的 `ui_style` 可能仍为有效枚举名，
         * 但不能据此自动开启新外观。
         */
        val KEY_UI_STYLE = stringPreferencesKey("app_ui_style")
        val KEY_FONT_FAMILY = stringPreferencesKey("app_font_family")

        /** 记住学校登录（只有图书馆 token 加密保存） */
        val KEY_REMEMBER_SCHOOL_LOGIN = booleanPreferencesKey("remember_school_login")

        /** 本机诊断记录开关；默认开启。 */
        val KEY_DIAGNOSTICS_ENABLED = booleanPreferencesKey("diagnostics_enabled")

        /** 唐岛湾电费上次选的楼号与房间号（用户已授权记住） */
        val KEY_POWER_BUILDING = stringPreferencesKey("power_building")
        val KEY_POWER_ROOM = stringPreferencesKey("power_room")

        /** 校园卡余额功能区上次输入的学号（与余额快照无关） */
        val KEY_CARD_STUDENT_ID = stringPreferencesKey("card_student_id")

        /** 首页置顶的服务入口 ID */
        val KEY_PINNED_SERVICES = stringSetPreferencesKey("pinned_service_ids")

        /** 常用校区（仅本机默认展示范围） */
        val KEY_PREFERRED_CAMPUS = stringPreferencesKey("preferred_campus")

        /** 日程待办一级页位置（课表页/专注页）；缺键回退课表页。 */
        val KEY_TODO_HOST_PLACEMENT = stringPreferencesKey("todo_host_placement")

        /** 首页模块排序（逗号分隔枚举名）；缺键回退默认顺序。 */
        val KEY_HOME_MODULE_ORDER = stringPreferencesKey("home_module_order")

        /** 首页隐藏模块集合（稳定 HomeModuleId 枚举名）。 */
        val KEY_HOME_HIDDEN_MODULES = stringSetPreferencesKey("home_hidden_modules")

        /** 首页校园账户数值防窥；仅为本机展示偏好。 */
        val KEY_HOME_OVERVIEW_MASKED = booleanPreferencesKey("home_overview_masked")

        /** 首页时段头图显示开关；仅为本机展示偏好。 */
        val KEY_HOME_HERO_BANNER_ENABLED = booleanPreferencesKey("home_hero_banner_enabled")

        /** 首页座右铭显示开关（沿用既有键名以兼容旧安装）；仅为本机展示偏好。 */
        val KEY_HOME_POEM_ENABLED = booleanPreferencesKey("home_poem_enabled")

        /** 首页座右铭模式（随机诗句/自定义）；缺键回退随机诗句。 */
        val KEY_HOME_MOTTO_MODE = stringPreferencesKey("home_motto_mode")

        /** 首页自定义座右铭文本；仅为本机展示偏好。 */
        val KEY_HOME_CUSTOM_MOTTO = stringPreferencesKey("home_custom_motto")

        /** 课表页模块排序（逗号分隔枚举名）；缺键回退默认顺序。 */
        val KEY_TIMETABLE_MODULE_ORDER = stringPreferencesKey("timetable_module_order")

        /** 课表页展示范围（全部/仅看课程）；缺键回退「全部」。 */
        val KEY_TIMETABLE_DISPLAY_MODE = stringPreferencesKey("timetable_display_mode")

        /** 首页/课表长按拖动开关；缺键默认关闭。 */
        val KEY_MODULE_REORDER_ENABLED = booleanPreferencesKey("module_reorder_enabled")

        /** 首页纪念日：标题、日历日期（epoch day）、计时方向、显示开关与文字倍率。 */
        val KEY_HOME_ANNIVERSARY_TITLE = stringPreferencesKey("home_anniversary_title")
        val KEY_HOME_ANNIVERSARY_EPOCH_DAY = longPreferencesKey("home_anniversary_epoch_day")
        val KEY_HOME_ANNIVERSARY_MODE = stringPreferencesKey("home_anniversary_mode")
        val KEY_HOME_ANNIVERSARY_VISIBLE = booleanPreferencesKey("home_anniversary_visible")
        val KEY_HOME_ANNIVERSARY_SCALE = stringPreferencesKey("home_anniversary_scale")

        /** 古镇口西区本科生电费上次选的楼号、楼层与房间（无个人凭据）。 */
        val KEY_GZK_POWER_BUILDING_ID = stringPreferencesKey("gzk_power_building_id")
        val KEY_GZK_POWER_BUILDING_NAME = stringPreferencesKey("gzk_power_building_name")
        val KEY_GZK_POWER_FLOOR = stringPreferencesKey("gzk_power_floor")
        val KEY_GZK_POWER_FLOOR_NAME = stringPreferencesKey("gzk_power_floor_name")
        val KEY_GZK_POWER_ROOM_ID = stringPreferencesKey("gzk_power_room_id")
        val KEY_GZK_POWER_ROOM_NAME = stringPreferencesKey("gzk_power_room_name")

        /** 首次使用引导完成标记与最近已读语义版本键；独立于学校账号清理。 */
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_LAST_SEEN_GUIDE_RELEASE = stringPreferencesKey("last_seen_guide_release")

        /** 是否在底栏显示「食堂」Tab；缺键默认开启，独立于学校账号清理。 */
        val KEY_DINING_BOTTOM_TAB_ENABLED = booleanPreferencesKey("dining_bottom_tab_enabled")
    }
}
