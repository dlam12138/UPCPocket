package com.upcpocket.app.timetable

import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.theme.LocalUiStyle

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import com.upcpocket.app.ui.components.GlassDropdownMenu as DropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.ui.components.GlassModalBottomSheet as ModalBottomSheet
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.GlassSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.CampusSheetOrigin
import com.upcpocket.app.ui.components.CampusRetainedSheet
import com.upcpocket.app.ui.components.campusSheetSource
import com.upcpocket.app.ui.components.rememberCampusSheetSource
import com.upcpocket.app.ui.components.withReturnTo
import com.upcpocket.app.ui.components.campusReducedReflowFade
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.ReorderableModuleColumn
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.components.adaptiveMaxWidth
import com.upcpocket.app.ui.components.glassHighlight
import com.upcpocket.app.ui.components.glassPane
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.mergeReorderedSubset
import com.upcpocket.app.ui.components.normalizeModuleOrder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * 课表页可长按拖动排序的功能模块标识。
 *
 * 仅控制展示顺序；日程待办是否合入课表页由宿主 [LocalTimetableTodoSlot] 决定，
 * 个人日程卡是否显示由 [LocalTimetablePersonalAgenda] 与展示范围共同决定。
 */
enum class TimetableModuleId(val label: String) {
    TODO_SCHEDULE("日程待办"),
    PERSONAL_AGENDA("个人日程"),
    TIMETABLE("周课表");

    companion object {
        val DEFAULT_ORDER: List<TimetableModuleId> = listOf(
            TODO_SCHEDULE,
            PERSONAL_AGENDA,
            TIMETABLE,
        )

        fun fromStoredValue(raw: String?): List<TimetableModuleId> {
            if (raw.isNullOrBlank()) return DEFAULT_ORDER
            val parsed = raw.split(',')
                .mapNotNull { token -> entries.firstOrNull { it.name == token.trim() } }
            return normalizeModuleOrder(parsed, DEFAULT_ORDER)
        }

        fun toStoredValue(order: List<TimetableModuleId>): String =
            normalizeModuleOrder(order, DEFAULT_ORDER).joinToString(",") { it.name }
    }
}

/** 宿主注入的课表页模块排序偏好、拖动开关与写回回调。 */
data class TimetableModuleLayout(
    val order: List<TimetableModuleId> = TimetableModuleId.DEFAULT_ORDER,
    /** 是否允许长按拖动；关闭时仍按 [order] 渲染并锁定顺序。 */
    val reorderEnabled: Boolean = false,
    val onOrderChange: (List<TimetableModuleId>) -> Unit = {},
)

/**
 * 课表页展示范围。
 *
 * [ALL] 同时显示课程和本机日程待办/个人日程；[COURSES_ONLY] 只保留课程网格、
 * 学期/选周与课程详情。切换只改变展示，不触发学校请求，也不改变已选教学周。
 */
enum class TimetableDisplayMode(val label: String) {
    ALL("全部"),
    COURSES_ONLY("仅看课程");

    companion object {
        /** DataStore 只保存枚举名；缺键或未知值回退 [ALL]。 */
        fun fromStoredValue(raw: String?): TimetableDisplayMode =
            entries.firstOrNull { it.name == raw } ?: ALL
    }
}

/**
 * 宿主注入的课表页展示范围偏好与写回回调。
 *
 * 未注入时默认 [TimetableDisplayMode.ALL] 且不提供写回回调，直接挂载待办槽位或
 * 模块排序的旧调用者保持原有内容与控件；只有宿主显式把 [mode] 传为 null 才表示
 * 本机偏好尚未读到：页面暂不渲染切换控件，并按“仅看课程”隐藏本机日程内容，
 * 避免先露出可能应隐藏的卡片后再收起。
 */
data class TimetableDisplayPreference(
    val mode: TimetableDisplayMode? = TimetableDisplayMode.ALL,
    val onModeChange: ((TimetableDisplayMode) -> Unit)? = null,
)

val LocalTimetableDisplayPreference = compositionLocalOf { TimetableDisplayPreference() }

/**
 * 宿主装配的课表页顶部槽位。
 *
 * 只承载本机日程待办等宿主注入内容；不参与课表账号、登录或周查询状态。槽位与课表
 * 主体彼此独立，即使账号未保存或受阻也会完整渲染。
 */
val LocalTimetableTodoSlot = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** 课表页模块排序偏好；未提供时回退为 [TimetableModuleId.DEFAULT_ORDER]。 */
val LocalTimetableModuleLayout = compositionLocalOf { TimetableModuleLayout() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    service: TimetableService,
    onOpenAccountSettings: () -> Unit,
    onOpenCampusLocation: ((String) -> Unit)? = null,
    onOpenCourseEval: ((String, Boolean) -> Unit)? = null,
) {
    val viewModel: TimetableViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TimetableViewModel(service) as T
        },
    )
    TimetableScreen(
        viewModel = viewModel,
        onOpenAccountSettings = onOpenAccountSettings,
        onOpenCampusLocation = onOpenCampusLocation,
        onOpenCourseEval = onOpenCourseEval,
    )
}

private fun timetableModuleKey(module: TimetableModuleId): Any = module.name
private fun timetableModuleLabel(module: TimetableModuleId): String = module.label
private fun timetableModuleTestTag(module: TimetableModuleId): String =
    "timetable_module_${module.name.lowercase()}"

@Composable
private fun TimetableActiveEffect(viewModel: TimetableViewModel) {
    val active = LocalPluginPageActive.current
    LaunchedEffect(active, viewModel) {
        if (active) viewModel.start()
    }
}

// Only drawing data is retained; the underlying cards and their subscriptions leave composition.
private class TimetableExitFrame {
    var position: Offset? = null
    var viewportSize: IntSize = IntSize.Zero
    var scroll: Int = -1
    var recorded = false
}

private class TimetableExitViewport {
    var coordinates: LayoutCoordinates? = null
}

private fun Modifier.timetableExitCapture(
    frame: TimetableExitFrame,
    layer: GraphicsLayer,
    viewport: TimetableExitViewport,
    viewportSize: IntSize,
    scrollState: ScrollState,
    enabled: Boolean,
): Modifier = onGloballyPositioned { child ->
    val host = viewport.coordinates
    frame.position = if (host != null && host.isAttached && child.isAttached) {
        host.localPositionOf(child, Offset.Zero)
    } else null
}.drawWithContent {
    if (enabled && viewportSize != IntSize.Zero && frame.position != null) {
        layer.alpha = 1f
        layer.record { this@drawWithContent.drawContent() }
        frame.viewportSize = viewportSize
        frame.scroll = scrollState.value
        frame.recorded = true
        drawLayer(layer)
    } else {
        frame.recorded = false
        drawContent()
    }
}

private fun DrawScope.drawTimetableExitFrame(
    frame: TimetableExitFrame,
    layer: GraphicsLayer,
    viewportSize: IntSize,
    scroll: Int,
    alpha: Float,
) {
    val position = frame.position
    if (frame.recorded && position != null && frame.viewportSize == viewportSize && frame.scroll == scroll) {
        layer.alpha = alpha
        translate(position.x, position.y) { drawLayer(layer) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetableScreen(
    viewModel: TimetableViewModel,
    onOpenAccountSettings: () -> Unit,
    onOpenCampusLocation: ((String) -> Unit)? = null,
    onOpenCourseEval: ((String, Boolean) -> Unit)? = null,
) {
    TimetableActiveEffect(viewModel)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dockClearance = LocalDockClearance.current
    var detail by remember { mutableStateOf<TimetableMeetingSelection?>(null) }
    var capturedOrigin by remember { mutableStateOf<CampusSheetOrigin?>(null) }
    var detailOrigin by remember { mutableStateOf<CampusSheetOrigin?>(null) }
    var loginVisible by remember { mutableStateOf(false) }
    var loginUrl by remember { mutableStateOf<String?>(null) }
    var loginEpoch by remember { mutableLongStateOf(0L) }
    var loginSequence by remember { mutableLongStateOf(0L) }
    var screenActive by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { screenActive = false; loginSequence++ } }
    var infoVisible by remember { mutableStateOf(false) }
    var createChooserVisible by remember { mutableStateOf(false) }
    var customSheetVisible by remember { mutableStateOf(false) }
    var editingCustomCourse by remember { mutableStateOf<CustomTimetableCourse?>(null) }
    val resolvedDetail = if (!state.accountBlocked) {
        resolveMeetingSelection(detail, state.accountEpoch, state.meetings)
    } else {
        null
    }
    val visibleDetail = resolvedDetail?.takeIf { state.accountSavedUnverified || it.isCustom }

    LaunchedEffect(
        state.accountEpoch,
        state.accountBlocked,
        state.accountSavedUnverified,
        state.meetings,
    ) {
        if (state.accountBlocked || (loginVisible && (loginEpoch != state.accountEpoch || !state.accountSavedUnverified))) {
            detail = null
            loginSequence++
            loginVisible = false
            viewModel.cancelInteractiveLogin()
        } else if (!state.accountSavedUnverified && resolvedDetail != null && !resolvedDetail.isCustom) {
            detail = null
        } else if (detail != null && visibleDetail == null) {
            detail = null
        }
    }
    fun beginWebLogin() {
        if (!state.accountSavedUnverified || state.accountBlocked) return
        val requestId = ++loginSequence
        val requestEpoch = state.accountEpoch
        loginVisible = false
        viewModel.beginInteractiveLogin { url ->
            if (screenActive && requestId == loginSequence && viewModel.state.value.accountEpoch == requestEpoch &&
                viewModel.state.value.accountSavedUnverified && !viewModel.state.value.accountBlocked && url != null
            ) {
                loginUrl = url
                loginEpoch = requestEpoch
                loginVisible = true
            }
        }
    }

    val scrollState = rememberScrollState()
    val todoSlot = LocalTimetableTodoSlot.current
    val personalAgenda = LocalTimetablePersonalAgenda.current
    val displayPreference = LocalTimetableDisplayPreference.current
    val onDisplayModeChange = displayPreference.onModeChange
    // 没有日程待办或个人日程能力时，切换控件没有可隐藏的内容，直接按课程展示。
    val hasLocalAgendaContent = todoSlot != null || personalAgenda != null
    // 未注入偏好时默认「全部」；宿主显式传 null 表示尚未读到，先按“仅看课程”处理。
    val coursesOnly = hasLocalAgendaContent &&
        displayPreference.mode != TimetableDisplayMode.ALL
    // 同一个可见性条件过滤待办槽位与个人日程：仅课程时二者均不进入组合，相关的
    // 窗口订阅、30 秒计时、日期入口和弹层随之停止或撤下，课程与选周保持不变。
    val displayTabInput = rememberCampusTabInput()
    val displayPaneMotion = rememberCampusTabPaneMotion(
        if (coursesOnly) TimetableDisplayMode.COURSES_ONLY.ordinal else TimetableDisplayMode.ALL.ordinal,
        displayTabInput,
    )
    val visibleTodoSlot = todoSlot.takeUnless { coursesOnly }
    val visiblePersonalAgenda = personalAgenda.takeUnless { coursesOnly }
    // 日期与当日列表都是本机状态；保存 epochDay，配置变更后仍停留在同一日期。
    var agendaEpochDay by rememberSaveable {
        mutableLongStateOf(LocalDate.now(TIMETABLE_ZONE).toEpochDay())
    }
    var agendaSheetEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var agendaSheetOrigin by remember { mutableStateOf<CampusSheetOrigin?>(null) }
    var agendaSheetHandedOff by remember { mutableStateOf(false) }
    val agendaDate = LocalDate.ofEpochDay(agendaEpochDay)
    val agendaNowMillis = if (visiblePersonalAgenda != null) {
        rememberAgendaNowMillis()
    } else {
        null
    }
    val agendaDayState = if (visiblePersonalAgenda != null) {
        visiblePersonalAgenda.windowState(timetableAgendaDayWindow(agendaDate))
    } else {
        null
    }
    // 周网格标记只读取当前实际周列日期；未查询或日期不完整时不推断。
    val weekAgendaWindow = if (visiblePersonalAgenda == null) {
        null
    } else {
        remember(state.weekDates) {
            timetableAgendaWeekWindow(state.weekDates)
                ?.takeIf { state.weekDates.size == 7 }
        }
    }
    val weekAgendaState = if (visiblePersonalAgenda != null && weekAgendaWindow != null) {
        visiblePersonalAgenda.windowState(weekAgendaWindow)
    } else {
        null
    }
    val daysWithAgenda: Set<LocalDate> = if (weekAgendaState == null) {
        emptySet()
    } else {
        remember(weekAgendaState, state.weekDates) {
            val entries = (weekAgendaState as? TimetableAgendaState.Ready)?.entries.orEmpty()
            if (entries.isEmpty() || state.weekDates.size != 7) {
                emptySet()
            } else {
                state.weekDates.filterTo(mutableSetOf()) { date ->
                    entries.any { timetableAgendaCoversDate(it, date) }
                }
            }
        }
    }
    val sheetEpochDay = agendaSheetEpochDay
    val agendaSheetDate = sheetEpochDay?.let { LocalDate.ofEpochDay(it) }
    val agendaSheetState = if (visiblePersonalAgenda != null && agendaSheetDate != null) {
        visiblePersonalAgenda.windowState(timetableAgendaDayWindow(agendaSheetDate))
    } else {
        null
    }
    // 切到仅课程时撤下已打开的日期日程弹层与统一新建选择，切回后不自动重开。
    LaunchedEffect(coursesOnly, visiblePersonalAgenda == null) {
        if (coursesOnly) agendaSheetEpochDay = null
        if (coursesOnly || visiblePersonalAgenda == null) createChooserVisible = false
    }
    val moduleLayout = LocalTimetableModuleLayout.current
    val normalizedOrder = remember(moduleLayout.order) {
        normalizeModuleOrder(moduleLayout.order, TimetableModuleId.DEFAULT_ORDER)
    }
    val visibleModules = remember(normalizedOrder, visibleTodoSlot != null, visiblePersonalAgenda != null) {
        normalizedOrder.filter { module ->
            when (module) {
                TimetableModuleId.TODO_SCHEDULE -> visibleTodoSlot != null
                TimetableModuleId.PERSONAL_AGENDA -> visiblePersonalAgenda != null
                TimetableModuleId.TIMETABLE -> true
            }
        }
    }
    val onReorderFinished = remember(normalizedOrder, moduleLayout.onOrderChange) {
        { reordered: List<TimetableModuleId> ->
            moduleLayout.onOrderChange(mergeReorderedSubset(normalizedOrder, reordered))
        }
    }
    val timetableIsGrouped = !state.accountBlocked && state.accountSavedUnverified
    val pageActive = LocalPluginPageActive.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var lifecycleStarted by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            lifecycleStarted = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val canRecord = pageActive && lifecycleStarted
    val reducedMotion = rememberCampusReducedMotion()
    val exitAlpha = remember { Animatable(1f) }
    var frameGeneration by remember { mutableLongStateOf(0L) }
    val viewport = remember { TimetableExitViewport() }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val exitCaptureEnabled = canRecord && displayPreference.mode != null
    val todoFrame = remember(
        state.accountEpoch, state.accountBlocked, canRecord, todoSlot,
        viewportSize, displayPreference.mode != null, frameGeneration,
    ) { TimetableExitFrame() }
    val agendaFrame = remember(
        state.accountEpoch, state.accountBlocked, canRecord, personalAgenda,
        viewportSize, displayPreference.mode != null, frameGeneration,
    ) { TimetableExitFrame() }
    val todoLayer = if (exitCaptureEnabled && todoSlot != null) {
        key(
            state.accountEpoch, state.accountBlocked, todoSlot,
            viewportSize, frameGeneration,
        ) { rememberGraphicsLayer() }
    } else null
    val agendaLayer = if (exitCaptureEnabled && personalAgenda != null) {
        key(
            state.accountEpoch, state.accountBlocked, personalAgenda,
            viewportSize, frameGeneration,
        ) { rememberGraphicsLayer() }
    } else null
    LaunchedEffect(
        coursesOnly, canRecord, state.accountEpoch, state.accountBlocked, todoSlot, personalAgenda,
        viewportSize, displayPreference.mode != null, reducedMotion,
    ) {
        if (!coursesOnly || !exitCaptureEnabled) {
            exitAlpha.snapTo(1f)
        } else {
            exitAlpha.snapTo(1f)
            if (reducedMotion) CampusMotion.animateReducedAlphaTo(exitAlpha, 0f)
            else exitAlpha.animateTo(
                0f,
                tween((displayTabInput.durationMillis * 0.3f).toInt(), easing = LinearEasing),
            )
            frameGeneration++
        }
    }

    CompositionLocalProvider(LocalTimetableSheetCapture provides { capturedOrigin = it }) {
    LodyGlassScaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
        backdropActive = pageActive,
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = { Text("课表") },
                actions = {
                    val addActionSource = rememberCampusSheetSource()
                    val showUnifiedChooser = !coursesOnly && visiblePersonalAgenda != null
                    IconButton(
                        onClick = {
                            if (showUnifiedChooser) {
                                capturedOrigin = addActionSource.capture()
                                createChooserVisible = true
                            } else {
                                editingCustomCourse = null
                                customSheetVisible = true
                            }
                        },
                        enabled = !state.accountBlocked && state.connection != TimetableConnection.LOADING,
                        modifier = Modifier
                            .campusSheetSource(addActionSource)
                            .testTag("timetable_add_custom_course"),
                    ) {
                        Icon(
                            CampusIcons.Outlined.Add,
                            contentDescription = if (showUnifiedChooser) "新建课程或日程" else "添加自定义课程",
                        )
                    }
                    IconButton(onClick = { infoVisible = true }) {
                        Icon(CampusIcons.Outlined.Info, contentDescription = "课表说明")
                    }
                    IconButton(onClick = onOpenAccountSettings) {
                        Icon(
                            CampusIcons.Outlined.AccountCircle,
                            contentDescription = "学校账号",
                        )
                    }
                    IconButton(
                        onClick = viewModel::refresh,
                        enabled = !state.isBusy && !state.accountBlocked,
                    ) {
                        Icon(CampusIcons.Filled.Refresh, contentDescription = "刷新课表")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding)
                .onGloballyPositioned {
                    viewport.coordinates = it
                    viewportSize = it.size
                }
                .drawWithContent {
                    drawContent()
                    if (coursesOnly && displayPreference.mode == TimetableDisplayMode.COURSES_ONLY && canRecord) {
                        clipRect {
                            todoLayer?.let { layer ->
                                drawTimetableExitFrame(todoFrame, layer, viewportSize, scrollState.value, exitAlpha.value)
                            }
                            agendaLayer?.let { layer ->
                                drawTimetableExitFrame(agendaFrame, layer, viewportSize, scrollState.value, exitAlpha.value)
                            }
                        }
                    }
                },
        ) {
            val adaptive = LocalAdaptiveLayoutInfo.current
            val horizontalPad = when (adaptive.widthClass) {
                WindowWidthClass.COMPACT -> 16.dp
                WindowWidthClass.MEDIUM -> 24.dp
                WindowWidthClass.EXPANDED -> 28.dp
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .adaptiveMaxWidth(adaptive.dashboardMaxWidth)
                    .verticalScroll(scrollState)
                    .padding(start = horizontalPad, end = horizontalPad, top = 6.dp, bottom = 24.dp + dockClearance),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hasLocalAgendaContent && displayPreference.mode != null &&
                    onDisplayModeChange != null
                ) {
                    CampusSegmentedTabs(
                        input = displayTabInput,
                        tabs = TimetableDisplayMode.entries.map { it.label },
                        selectedIndex = if (coursesOnly) {
                            TimetableDisplayMode.COURSES_ONLY.ordinal
                        } else {
                            TimetableDisplayMode.ALL.ordinal
                        },
                        onSelect = { index ->
                            TimetableDisplayMode.entries.getOrNull(index)
                                ?.let(onDisplayModeChange)
                        },
                        modifier = Modifier
                            .then(
                                if (adaptive.useNavigationRail) Modifier.widthIn(max = 360.dp)
                                else Modifier,
                            )
                            .fillMaxWidth()
                            .testTag("timetable_display_mode"),
                    )
                }
                val renderTimetableModule: @Composable (TimetableModuleId, androidx.compose.ui.layout.LookaheadScope?) -> Unit =
                    { module, moduleLookahead ->
                        when (module) {
                            TimetableModuleId.TODO_SCHEDULE -> {
                                visibleTodoSlot?.let { slot ->
                                    Box(
                                        (if (todoLayer != null) Modifier.timetableExitCapture(
                                            todoFrame, todoLayer, viewport, viewportSize, scrollState, canRecord,
                                        ) else Modifier).campusTabPane(displayPaneMotion),
                                    ) {
                                        slot()
                                    }
                                }
                            }
                            TimetableModuleId.PERSONAL_AGENDA -> {
                                // 个人日程只读本机，独立于下方周课表模块，不依赖学校账号、登录或周查询；
                                // 在「全部」下提供日期入口与新增/编辑，「仅看课程」时隐藏。
                                if (visiblePersonalAgenda != null && agendaDayState != null) {
                                    Box(
                                        (if (agendaLayer != null) Modifier.timetableExitCapture(
                                            agendaFrame, agendaLayer, viewport, viewportSize, scrollState, canRecord,
                                        ) else Modifier).campusTabPane(displayPaneMotion),
                                    ) {
                                        TimetablePersonalAgendaCard(
                                            state = agendaDayState,
                                            selectedDate = agendaDate,
                                            // 只有查看上海实际今天时才标「进行中/已结束」。
                                            nowMinute = agendaNowMillis?.let {
                                                agendaMinuteForDate(it, agendaDate)
                                            },
                                            showShanghaiTime = timetableAgendaNeedsShanghaiNote(),
                                            onSelectDate = { agendaEpochDay = it.toEpochDay() },
                                            onCreate = null,
                                            onEdit = { visiblePersonalAgenda.openEdit(it, capturedOrigin) },
                                        )
                                    }
                                }
                            }
                            TimetableModuleId.TIMETABLE -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth().then(
                                        if (reducedMotion || moduleLookahead == null) Modifier else Modifier.animateBounds(
                                            lookaheadScope = moduleLookahead,
                                            boundsTransform = BoundsTransform { initial, target ->
                                                if (initial.size != target.size) snap() else tween(
                                                    300, easing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f),
                                                )
                                            },
                                        ),
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    when {
                                        state.accountBlocked -> {
                                            AccountBlockedCard(
                                                message = state.message ?: "学校账号暂不可用。",
                                                onOpenAccountSettings = onOpenAccountSettings,
                                            )
                                        }
                                        !state.accountSavedUnverified && state.customCourses.isEmpty() -> {
                                            FirstRunCard(
                                                isLoading = state.connection == TimetableConnection.LOADING,
                                                onOpenAccountSettings = onOpenAccountSettings,
                                                onAddCustomCourse = if (state.connection != TimetableConnection.LOADING) {
                                                    {
                                                        editingCustomCourse = null
                                                        customSheetVisible = true
                                                    }
                                                } else {
                                                    null
                                                },
                                            )
                                        }
                                        !state.accountSavedUnverified -> {
                                            GlassCard(Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text(
                                                        "未设置学校账号 · 当前仅显示本机自定义日程",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    com.upcpocket.app.ui.components.CampusTextButton(
                                                        onClick = onOpenAccountSettings,
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    ) { Text("学校账号") }
                                                }
                                            }
                                            TermAndWeekHeader(
                                                state = state,
                                                onSelectTerm = viewModel::selectTerm,
                                                onSelectWeek = viewModel::selectWeek,
                                            )
                                            WeekPanel(
                                                state = state,
                                                onCourseClick = {
                                                    detailOrigin = capturedOrigin
                                                    detail = it.selection(state.accountEpoch)
                                                },
                                                onAddCustomCourse = {
                                                    editingCustomCourse = null
                                                    customSheetVisible = true
                                                },
                                                daysWithAgenda = daysWithAgenda,
                                                onAgendaDateClick = visiblePersonalAgenda?.let { agenda ->
                                                    { date ->
                                                        agendaEpochDay = date.toEpochDay()
                                                        agendaSheetOrigin = capturedOrigin
                                                        agendaSheetHandedOff = false
                                                        agendaSheetEpochDay = date.toEpochDay()
                                                    }
                                                },
                                            )
                                        }
                                        else -> {
                                            val showConnectionBanner = state.message != null ||
                                                (!state.isBusy && state.terms.isEmpty() && state.connection != TimetableConnection.IDLE) ||
                                                (state.connection != TimetableConnection.CONNECTED &&
                                                    state.connection != TimetableConnection.DEGRADED_CACHE &&
                                                    !(state.connection == TimetableConnection.IDLE && !state.isBusy && state.terms.isEmpty()))
                                            if (showConnectionBanner) {
                                                ConnectionBanner(
                                                    state = state,
                                                    onRetry = viewModel::refresh,
                                                    onOpenAccountSettings = onOpenAccountSettings,
                                                    onOpenLogin = ::beginWebLogin,
                                                    onOpenWebLogin = ::beginWebLogin,
                                                )
                                            }

                                            if (state.availableTerms.isEmpty() || (state.terms.isEmpty() && state.customCourses.isEmpty())) {
                                                if (state.isBusy) {
                                                    ReadingCard()
                                                } else {
                                                    NoTermsCard(
                                                        onSyncNow = viewModel::refresh,
                                                        onAddCustomCourse = {
                                                            editingCustomCourse = null
                                                            customSheetVisible = true
                                                        },
                                                    )
                                                }
                                            } else {
                                                // 页面以学期/周选择和周网格为主；今日课程由插件贡献到首页。
                                                TermAndWeekHeader(
                                                    state = state,
                                                    onSelectTerm = viewModel::selectTerm,
                                                    onSelectWeek = viewModel::selectWeek,
                                                )
                                                if (state.customConflicts.isNotEmpty()) {
                                                    CustomCourseConflictBanner(
                                                        conflicts = state.customConflicts,
                                                        onDeleteCourse = { viewModel.deleteCustomCourse(it) },
                                                        onRemoveWeek = { courseId, week ->
                                                            viewModel.removeCustomCourseWeeks(courseId, setOf(week))
                                                        },
                                                        onKeepBoth = { courseId, signature ->
                                                            viewModel.ignoreCustomCourseConflict(courseId, signature)
                                                        },
                                                    )
                                                }
                                                WeekPanel(
                                                    state,
                                                    onCourseClick = {
                                                        detailOrigin = capturedOrigin
                                                        detail = it.selection(state.accountEpoch)
                                                    },
                                                    onFetchWeek = viewModel::fetchSelectedWeek,
                                                    onAddCustomCourse = {
                                                        editingCustomCourse = null
                                                        customSheetVisible = true
                                                    },
                                                    daysWithAgenda = daysWithAgenda,
                                                    onAgendaDateClick = visiblePersonalAgenda?.let { agenda ->
                                                        { date ->
                                                            agendaEpochDay = date.toEpochDay()
                                                            agendaSheetOrigin = capturedOrigin
                                                            agendaSheetHandedOff = false
                                                            agendaSheetEpochDay = date.toEpochDay()
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                val sideModules = remember(visibleModules) {
                    visibleModules.filter { it != TimetableModuleId.TIMETABLE }
                }
                val useTimetableTwoPane = adaptive.useTwoPaneLayout &&
                    !moduleLayout.reorderEnabled &&
                    !coursesOnly &&
                    sideModules.isNotEmpty()

                val columnBody: @Composable (androidx.compose.ui.layout.LookaheadScope?) -> Unit = { moduleLookahead ->
                    if (useTimetableTwoPane) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1.65f)
                                    .testTag(timetableModuleTestTag(TimetableModuleId.TIMETABLE)),
                            ) {
                                renderTimetableModule(TimetableModuleId.TIMETABLE, moduleLookahead)
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                sideModules.forEach { module ->
                                    key(timetableModuleKey(module)) {
                                        Box(Modifier.fillMaxWidth().testTag(timetableModuleTestTag(module))) {
                                            renderTimetableModule(module, moduleLookahead)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        ReorderableModuleColumn(
                            items = visibleModules,
                            key = ::timetableModuleKey,
                            scrollState = scrollState,
                            spacing = 8.dp,
                            // 仅看课程时只有周课表一项，不需要拖动，也不写回排序。
                            enabled = moduleLayout.reorderEnabled && !coursesOnly,
                            itemLabel = ::timetableModuleLabel,
                            itemTestTag = ::timetableModuleTestTag,
                            itemGrouped = { module ->
                                module == TimetableModuleId.TIMETABLE && timetableIsGrouped
                            },
                            onReorderFinished = onReorderFinished,
                        ) { module, _ ->
                            renderTimetableModule(module, moduleLookahead)
                        }
                    }
                }
                if (!reducedMotion && displayPreference.mode != null) {
                    LookaheadScope { columnBody(this) }
                } else {
                    columnBody(null)
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }

    key(state.accountEpoch, state.selectedYear, state.selectedTerm, state.selectedWeek, state.weekState, state.weekFetchedAtEpochMillis, state.meetings) {
        if (!state.accountBlocked && (detail == null || visibleDetail != null)) {
            CampusRetainedSheet(visibleDetail, detailOrigin) { meeting, visible ->
                val customCourse = meeting.customCourseId?.let { id ->
                    state.customCourses.firstOrNull { it.id == id } ?: viewModel.findCustomCourse(id)
                }
                val courseConflicts = meeting.customCourseId?.let { id ->
                    state.customConflicts.filter { it.customCourseId == id }
                }.orEmpty()
                CourseDetailBottomSheet(
                    meeting = meeting,
                    visible = visible,
                    onDismiss = { detail = null },
                    onOpenCampusLocation = onOpenCampusLocation,
                    onOpenCourseEval = onOpenCourseEval,
                    customCourse = customCourse,
                    conflicts = courseConflicts,
                    onEditCustom = { course ->
                        detail = null
                        editingCustomCourse = course
                        customSheetVisible = true
                    },
                    onDeleteCustom = { courseId ->
                        detail = null
                        viewModel.deleteCustomCourse(courseId)
                    },
                    onResolveConflictRemoveWeek = { courseId, week ->
                        viewModel.removeCustomCourseWeeks(courseId, setOf(week))
                    },
                    onResolveConflictIgnore = { courseId, signature ->
                        viewModel.ignoreCustomCourseConflict(courseId, signature)
                    },
                )
            }
        }
    }
    visiblePersonalAgenda?.let { agenda ->
        TimetableCreateChoiceSheet(
            visible = createChooserVisible && !coursesOnly,
            showTodo = agenda.supportsUnifiedCreate,
            showHomework = agenda.supportsHomeworkCreate,
            onCustomCourse = {
                createChooserVisible = false
                editingCustomCourse = null
                customSheetVisible = true
            },
            onPersonalAgenda = {
                createChooserVisible = false
                agenda.openCreateSchedule(agendaDate, capturedOrigin)
            },
            onTodo = {
                createChooserVisible = false
                agenda.openCreateTodo(agendaDate, capturedOrigin)
            },
            onHomework = {
                createChooserVisible = false
                agenda.openCreateHomework(agendaDate, capturedOrigin)
            },
            onDismiss = { createChooserVisible = false },
        )
    }
    TimetableCustomCourseSheet(
        visible = customSheetVisible,
        editing = editingCustomCourse,
        availableTerms = state.availableTerms,
        initialTerm = state.selectedTermOrNull,
        initialWeek = state.selectedWeek,
        onSave = { draft ->
            val currentEditing = editingCustomCourse
            if (currentEditing == null) {
                viewModel.addCustomCourse(draft) { saved ->
                    if (saved) customSheetVisible = false
                }
            } else {
                viewModel.updateCustomCourse(currentEditing.id, draft) { saved ->
                    if (saved) {
                        customSheetVisible = false
                        editingCustomCourse = null
                    }
                }
            }
        },
        onDelete = { courseId ->
            viewModel.deleteCustomCourse(courseId) { deleted ->
                if (deleted) {
                    customSheetVisible = false
                    editingCustomCourse = null
                }
            }
        },
        onDismiss = {
            customSheetVisible = false
            editingCustomCourse = null
        },
    )
    run {
        TimetableInfoDialog(
            visible = infoVisible,
            onDismiss = { infoVisible = false },
            onOpenWebLogin = {
                infoVisible = false
                beginWebLogin()
            },
        )
    }
    if (loginVisible && loginUrl != null && loginEpoch == state.accountEpoch &&
        state.accountSavedUnverified && !state.accountBlocked
    ) {
        val windowId = loginSequence
        val windowEpoch = loginEpoch
        fun windowCurrent(): Boolean = screenActive && loginVisible && loginSequence == windowId &&
            viewModel.state.value.accountEpoch == windowEpoch && viewModel.state.value.accountSavedUnverified && !viewModel.state.value.accountBlocked
        key(windowId) {
            var windowAdoption by remember { mutableStateOf<Job?>(null) }
            DisposableEffect(Unit) {
                onDispose { windowAdoption?.cancel() }
            }
            TimetableLoginDialog(
                url = loginUrl!!,
                hint = null,
                onCookies = { header, diagnosticOperation, result ->
                    if (!windowCurrent()) {
                        result(false)
                    } else {
                        windowAdoption = viewModel.adoptInteractiveCookies(header, diagnosticOperation) { accepted ->
                            if (windowCurrent()) {
                                if (accepted) {
                                    loginVisible = false
                                    loginSequence++
                                }
                                result(accepted)
                            }
                        }
                    }
                },
                onClose = {
                    if (windowCurrent()) {
                        loginSequence++
                        loginVisible = false
                        viewModel.cancelInteractiveLogin()
                    }
                },
            )
        }
    }
    if (visiblePersonalAgenda != null && !agendaSheetHandedOff) {
        CampusRetainedSheet(
            if (agendaSheetDate != null && agendaSheetState != null) agendaSheetDate to agendaSheetState else null,
            agendaSheetOrigin,
        ) { sheet, visible ->
            val (date, sheetState) = sheet
            TimetableAgendaDaySheet(
                state = sheetState,
                date = date,
                visible = visible,
                nowMinute = agendaNowMillis?.let { agendaMinuteForDate(it, date) },
                showShanghaiTime = timetableAgendaNeedsShanghaiNote(),
                onEdit = { id ->
                    val origin = capturedOrigin?.withReturnTo(agendaSheetOrigin)
                    agendaSheetHandedOff = true
                    agendaSheetEpochDay = null
                    visiblePersonalAgenda.openEdit(id, origin)
                },
                onCreate = { selectedDate ->
                    val origin = capturedOrigin?.withReturnTo(agendaSheetOrigin)
                    agendaSheetHandedOff = true
                    agendaSheetEpochDay = null
                    if (visiblePersonalAgenda.supportsUnifiedCreate) {
                        visiblePersonalAgenda.openCreateSchedule(selectedDate, origin)
                    } else {
                        visiblePersonalAgenda.openCreate(selectedDate, origin)
                    }
                },
                onDismiss = { agendaSheetEpochDay = null },
            )
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetableCreateChoiceSheet(
    visible: Boolean,
    showTodo: Boolean,
    showHomework: Boolean,
    onCustomCourse: () -> Unit,
    onPersonalAgenda: () -> Unit,
    onTodo: () -> Unit,
    onHomework: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
                .testTag("timetable_create_choice_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "新建",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            TimetableCreateOptionRow(
                icon = CampusIcons.Outlined.CalendarMonth,
                title = "自定义课程 / 考试",
                subtitle = "按周次与节次显示在课表网格与桌面组件",
                highlighted = true,
                testTag = "timetable_create_custom_course",
                onClick = onCustomCourse,
            )
            TimetableCreateOptionRow(
                icon = CampusIcons.Outlined.Event,
                title = "个人日程",
                subtitle = "按具体日期与时间记录，显示在日程卡片与今日安排",
                highlighted = false,
                testTag = "timetable_create_personal_agenda",
                onClick = onPersonalAgenda,
            )
            if (showTodo) {
                TimetableCreateOptionRow(
                    icon = CampusIcons.Outlined.ListTodo,
                    title = "待办事项",
                    subtitle = "记录任务、截止时间与一次性提醒",
                    highlighted = false,
                    testTag = "timetable_create_todo",
                    onClick = onTodo,
                )
            }
            if (showHomework) {
                TimetableCreateOptionRow(
                    icon = CampusIcons.Outlined.NotebookText,
                    title = "作业",
                    subtitle = "记录各平台作业与截止时间",
                    highlighted = false,
                    testTag = "timetable_create_homework",
                    onClick = onHomework,
                )
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("timetable_create_cancel"),
                ) { Text("取消") }
            }
        }
    }
}

@Composable
private fun TimetableCreateOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val bgColor = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
    }
    val iconTint = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetableHomeSection(
    service: TimetableService,
    onOpenTimetable: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenCampusLocation: ((String) -> Unit)? = null,
    onOpenCourseEval: ((String, Boolean) -> Unit)? = null,
) {
    val state by service.todayState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycle = lifecycleOwner.lifecycle
    val pageActive = LocalPluginPageActive.current
    var lifecycleResumed by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            lifecycleResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val active = pageActive && lifecycleResumed
    var detail by remember { mutableStateOf<TimetableMeetingSelection?>(null) }
    var capturedOrigin by remember { mutableStateOf<CampusSheetOrigin?>(null) }
    var detailOrigin by remember { mutableStateOf<CampusSheetOrigin?>(null) }
    var actualToday by remember { mutableStateOf(LocalDate.now(TIMETABLE_ZONE)) }
    var anchorDateIso by rememberSaveable {
        mutableStateOf(LocalDate.now(TIMETABLE_ZONE).toString())
    }
    var selectedDateIso by rememberSaveable { mutableStateOf(anchorDateIso) }
    var homeWeek by remember { mutableStateOf(service.homeWeekSnapshot.value) }
    var isCacheRefreshing by remember { mutableStateOf(false) }
    var cacheRefreshSequence by remember { mutableIntStateOf(0) }
    var manualRefreshTrigger by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val cacheRevision by service.homeWeekCacheRevision.collectAsStateWithLifecycle(
        minActiveState = Lifecycle.State.RESUMED,
    )

    fun updateActualToday(date: LocalDate) {
        val previousAnchor = runCatching { LocalDate.parse(anchorDateIso) }
            .getOrDefault(actualToday)
        val selection = runCatching { LocalDate.parse(selectedDateIso) }.getOrNull()
        if (date == actualToday && date == previousAnchor) return
        actualToday = date
        if (selection == previousAnchor || selection !in timetableHomeWeekDates(date)) {
            selectedDateIso = date.toString()
        }
        anchorDateIso = date.toString()
    }

    LaunchedEffect(active, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            updateActualToday(LocalDate.now(TIMETABLE_ZONE))
            while (true) {
                val now = ZonedDateTime.now(TIMETABLE_ZONE)
                updateActualToday(now.toLocalDate())
                val nextDate = now.toLocalDate().plusDays(1).atStartOfDay(TIMETABLE_ZONE)
                delay(Duration.between(now, nextDate).toMillis().coerceAtLeast(1L))
            }
        }
    }

    val weekDates = remember(actualToday) { timetableHomeWeekDates(actualToday) }
    val agendaWindow = remember(weekDates) { timetableAgendaWeekWindow(weekDates) }
    val selectedDate = runCatching { LocalDate.parse(selectedDateIso) }
        .getOrNull()
        ?.takeIf { it in weekDates }
        ?: actualToday
    LaunchedEffect(
        active,
        lifecycle,
        actualToday,
        state.accountEpoch,
        state.accountBlocked,
        state.accountSavedUnverified,
        manualRefreshTrigger,
    ) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            service.homeWeekCacheRevision.collectLatest {
                val hasRetainedCache = homeWeek?.let { snapshot ->
                    canRetainHomeWeekSnapshotDuringRefresh(
                        snapshot = snapshot,
                        anchorDate = actualToday,
                        accountEpoch = state.accountEpoch,
                        accountSavedUnverified = state.accountSavedUnverified,
                        accountBlocked = state.accountBlocked,
                        accountState = state.todayState,
                    )
                } == true
                isCacheRefreshing = true
                if (hasRetainedCache) {
                    cacheRefreshSequence += 1
                }
                try {
                    homeWeek = service.readHomeWeekCache(actualToday)
                } finally {
                    isCacheRefreshing = false
                }
            }
        }
    }
    LaunchedEffect(active, lifecycle, selectedDate, actualToday) {
        if (!active || selectedDate != actualToday) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(30_000)
            }
        }
    }

    var agendaActivated by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (active) agendaActivated = true
    }
    val personalAgenda = LocalTimetablePersonalAgenda.current
    val homeworkFeed = LocalTimetableHomework.current
    val hasCachedAgenda = remember(personalAgenda, agendaWindow) {
        personalAgenda != null && agendaWindow != null &&
            personalAgenda.cachedWindowState(agendaWindow) != null
    }
    // 预加载隐藏页在首次激活前不订阅本机日程；激活后保留窗口订阅，从设置等
    // 二级页返回时若已有同窗口已就绪快照则立即挂载，避免退场过渡结束后先闪出
    // “正在读取本机日程…”再弹回导致整卡抽搐。
    val agendaState = if (personalAgenda != null && agendaWindow != null &&
        (active || agendaActivated || hasCachedAgenda)
    ) {
        personalAgenda.windowState(agendaWindow)
    } else {
        null
    }
    val homeworkState = if (homeworkFeed != null && (active || agendaActivated)) {
        homeworkFeed.state()
    } else {
        null
    }
    val currentHomeWeek = homeWeek?.takeIf { snapshot ->
        isHomeWeekSnapshotUsable(
            snapshot = snapshot,
            anchorDate = actualToday,
            accountEpoch = state.accountEpoch,
            cacheRevision = cacheRevision,
            accountState = state.todayState,
            isCurrentAccountSnapshot = service::isHomeWeekSnapshotCurrent,
        ) || canRetainHomeWeekSnapshotDuringRefresh(
            snapshot = snapshot,
            anchorDate = actualToday,
            accountEpoch = state.accountEpoch,
            accountSavedUnverified = state.accountSavedUnverified,
            accountBlocked = state.accountBlocked,
            accountState = state.todayState,
        )
    }
    val selectedDay = currentHomeWeek?.day(selectedDate)
    val resolvedDetail = if (!state.accountBlocked && currentHomeWeek != null && selectedDay != null) {
        resolveMeetingSelection(detail, currentHomeWeek.accountEpoch, selectedDay.meetings)
    } else {
        null
    }
    val visibleDetail = resolvedDetail?.takeIf { state.accountSavedUnverified || it.isCustom }
    LaunchedEffect(
        state.accountEpoch,
        state.accountBlocked,
        state.accountSavedUnverified,
        actualToday,
        selectedDate,
        currentHomeWeek,
    ) {
        if (state.accountBlocked || currentHomeWeek == null ||
            (!state.accountSavedUnverified && resolvedDetail != null && !resolvedDetail.isCustom) ||
            (detail != null && visibleDetail == null)
        ) {
            detail = null
        }
    }

    CompositionLocalProvider(LocalTimetableSheetCapture provides { capturedOrigin = it }) {
    TimetableHomeWeekPanel(
        snapshot = currentHomeWeek,
        anchorDate = actualToday,
        selectedDate = selectedDate,
        agenda = agendaState,
        liveNowMinute = if (selectedDate == actualToday) agendaMinuteOfDay(nowMillis) else null,
        isCacheRefreshing = isCacheRefreshing,
        cacheRefreshSequence = cacheRefreshSequence,
        onRefreshCache = { manualRefreshTrigger += 1 },
        onDateSelected = { selectedDateIso = it.toString() },
        onOpenTimetable = onOpenTimetable,
        onOpenAccountSettings = onOpenAccountSettings,
        onCourseClick = { meeting ->
            detailOrigin = capturedOrigin
            detail = currentHomeWeek?.accountEpoch?.let(meeting::selection)
        },
        onAgendaClick = personalAgenda?.let { agenda -> { id -> agenda.openEdit(id, capturedOrigin) } },
        onAgendaCreate = personalAgenda?.let { agenda ->
            { agenda.openCreate(selectedDate, capturedOrigin) }
        },
        homework = homeworkState,
        onHomeworkClick = homeworkFeed?.let { feed -> { id -> feed.openEdit(id) } },
    )
    key(state.accountEpoch, selectedDate, cacheRevision) {
        if (!state.accountBlocked && currentHomeWeek != null && (detail == null || visibleDetail != null)) {
            CampusRetainedSheet(visibleDetail, detailOrigin) { meeting, visible ->
                CourseDetailBottomSheet(
                    meeting = meeting,
                    visible = visible,
                    onDismiss = { detail = null },
                    onOpenCampusLocation = onOpenCampusLocation,
                    onOpenCourseEval = onOpenCourseEval,
                    customCourse = meeting.customCourseId?.let(service::findCustomCourse),
                    onManageCustomInTimetable = if (meeting.isCustom) {
                        {
                            detail = null
                            onOpenTimetable()
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
    }
}

@Composable
internal fun TimetableHomeWeekPanel(
    snapshot: TimetableHomeWeekSnapshot?,
    anchorDate: LocalDate,
    selectedDate: LocalDate,
    agenda: TimetableAgendaState?,
    liveNowMinute: Int?,
    isCacheRefreshing: Boolean = false,
    cacheRefreshSequence: Int = 0,
    onRefreshCache: (() -> Unit)? = null,
    onDateSelected: (LocalDate) -> Unit,
    onOpenTimetable: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onCourseClick: (TimetableMeeting) -> Unit,
    onAgendaClick: ((String) -> Unit)?,
    onAgendaCreate: (() -> Unit)?,
    homework: TimetableHomeworkState? = null,
    onHomeworkClick: ((String) -> Unit)? = null,
) {
    val dates = remember(anchorDate) { timetableHomeWeekDates(anchorDate) }
    val selected = selectedDate.takeIf { it in dates } ?: anchorDate
    val currentWeek = snapshot?.takeIf { it.anchorDate == anchorDate }
    val agendaEntries = (agenda as? TimetableAgendaState.Ready)?.entries
    val homeworkEntries = (homework as? TimetableHomeworkState.Ready)?.entries
    val statusToday = selected == anchorDate
    val addSource = rememberCampusSheetSource()
    val capture = LocalTimetableSheetCapture.current

    GlassCard(Modifier.fillMaxWidth().testTag("home_timetable_week_card")) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    agendaDateLabel(selected),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (!statusToday) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = { onDateSelected(anchorDate) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_timetable_today"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text("回今天") }
                }
                if (onAgendaCreate != null) {
                    IconButton(
                        onClick = { capture(addSource.capture()); onAgendaCreate() },
                        modifier = Modifier.campusSheetSource(addSource).size(48.dp).testTag("home_timetable_agenda_add"),
                    ) { Icon(CampusIcons.Outlined.Add, contentDescription = "新增日程") }
                }
                IconButton(
                    onClick = onOpenTimetable,
                    modifier = Modifier.size(48.dp).testTag("home_timetable_open"),
                ) { Icon(CampusIcons.Outlined.CalendarMonth, contentDescription = "打开完整课表") }
            }

            val reducedMotion = com.upcpocket.app.ui.components.rememberCampusReducedMotion()
            val dateSpacing = 2.dp
            val layoutDirection = LocalLayoutDirection.current
            val selectedDateIndex = dates.indexOf(selected).coerceAtLeast(0)
            val physicalIndicatorIndex = if (layoutDirection == LayoutDirection.Ltr) {
                selectedDateIndex
            } else {
                dates.lastIndex - selectedDateIndex
            }
            val selectedIndicatorPosition = animateFloatAsState(
                targetValue = physicalIndicatorIndex.toFloat(),
                animationSpec = CampusMotion.snappySpring<Float>(),
                label = "home week selected day",
            )
            val selectedIndicatorColor = MaterialTheme.colorScheme.primaryContainer
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val spacingPx = dateSpacing.toPx()
                        val cellWidth = (size.width - spacingPx * dates.lastIndex) / dates.size
                        if (!reducedMotion && cellWidth > 0f) {
                            val left = ((cellWidth + spacingPx) * selectedIndicatorPosition.value)
                                .coerceIn(0f, (size.width - cellWidth).coerceAtLeast(0f))
                            drawRoundRect(
                                color = selectedIndicatorColor,
                                topLeft = Offset(left, 0f),
                                size = Size(cellWidth, size.height),
                                cornerRadius = CornerRadius(14.dp.toPx()),
                            )
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(dateSpacing),
            ) {
                dates.forEach { date ->
                    val selectedCell = date == selected
                    val selectedAlpha = remember(date) { Animatable(if (selectedCell) 1f else 0f) }
                    LaunchedEffect(selectedCell, reducedMotion) {
                        if (reducedMotion) {
                            CampusMotion.animateReducedAlphaTo(selectedAlpha, if (selectedCell) 1f else 0f)
                        } else {
                            selectedAlpha.snapTo(if (selectedCell) 1f else 0f)
                        }
                    }
                    val hasMeeting = currentWeek?.day(date)?.meetings?.isNotEmpty() == true
                    val hasAgenda = (agendaEntries?.any { timetableAgendaCoversDate(it, date) } == true)
                    val hasHomework = (homeworkEntries?.any { timetableHomeworkDueOnDate(it, date) } == true)
                    val hasMarker = hasMeeting || hasAgenda || hasHomework
                    val markerColor = animateColorAsState(
                        targetValue = when {
                            !hasMarker -> Color.Transparent
                            selectedCell -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.primary
                        },
                        animationSpec = tween(
                            durationMillis = CampusMotion.MICRO_MS,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                        label = "home week day marker",
                    )
                    val dayScale = animateFloatAsState(
                        targetValue = if (selectedCell) 1f else 0.98f,
                        animationSpec = tween(
                            durationMillis = CampusMotion.MICRO_MS,
                            easing = CampusMotion.EaseDrawer,
                        ),
                        label = "home week day scale",
                    )
                    Column(
                        Modifier
                            .graphicsLayer {
                                scaleX = if (reducedMotion) 1f else dayScale.value
                                scaleY = if (reducedMotion) 1f else dayScale.value
                            }
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .drawBehind {
                                if (reducedMotion && selectedAlpha.value > 0f) {
                                    drawRoundRect(
                                        color = selectedIndicatorColor.copy(alpha = selectedIndicatorColor.alpha * selectedAlpha.value),
                                        cornerRadius = CornerRadius(14.dp.toPx()),
                                    )
                                }
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button) { onDateSelected(date) }
                            .semantics {
                                contentDescription = agendaDateLabel(date)
                            }
                            .testTag("home_timetable_date_$date")
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selectedCell) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            weekdayLabel(date.dayOfWeek.value).removePrefix("周"),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selectedCell) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Box(
                            Modifier
                                .padding(top = 2.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .drawBehind {
                                    drawCircle(
                                        color = markerColor.value,
                                        radius = size.minDimension / 2f,
                                    )
                                },
                        )
                    }
                }
            }

            val dateSlide = with(LocalDensity.current) { 4.dp.roundToPx() }
            // Reset the transition only when the anchor date or owning account changes so
            // returning to Home and refreshing the cache never recreates the day timeline.
            key(anchorDate, currentWeek?.accountEpoch) {
                val dayContent: @Composable (LocalDate) -> Unit = { date ->
                    HomeTimelineDay(
                        day = currentWeek?.day(date),
                        agenda = agenda,
                        date = date,
                        isToday = date == anchorDate,
                        liveNowMinute = liveNowMinute,
                        interactive = date == selected,
                        isCacheRefreshing = isCacheRefreshing,
                        cacheRefreshSequence = cacheRefreshSequence,
                        onRefreshCache = onRefreshCache,
                        onOpenTimetable = onOpenTimetable,
                        onOpenAccountSettings = onOpenAccountSettings,
                        onCourseClick = onCourseClick,
                        onAgendaClick = onAgendaClick,
                        homework = homework,
                        onHomeworkClick = onHomeworkClick,
                    )
                }
                if (com.upcpocket.app.ui.components.rememberCampusReducedMotion()) {
                    com.upcpocket.app.ui.components.CampusReducedCrossfade(selected, content = dayContent)
                } else {
                    AnimatedContent(
                        targetState = selected,
                        transitionSpec = {
                            fadeIn(tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong)) +
                                slideInVertically(
                                    animationSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                    initialOffsetY = { dateSlide },
                                ) togetherWith
                                fadeOut(tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong))
                        },
                        label = "home day schedule",
                    ) { date -> dayContent(date) }
                }
            }
        }
    }
}

@Composable
private fun HomeTimelineDay(
    day: TimetableHomeDayState?,
    agenda: TimetableAgendaState?,
    date: LocalDate,
    isToday: Boolean,
    liveNowMinute: Int?,
    interactive: Boolean,
    isCacheRefreshing: Boolean,
    cacheRefreshSequence: Int,
    onRefreshCache: (() -> Unit)?,
    onOpenTimetable: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onCourseClick: (TimetableMeeting) -> Unit,
    onAgendaClick: ((String) -> Unit)?,
    homework: TimetableHomeworkState? = null,
    onHomeworkClick: ((String) -> Unit)? = null,
) {
    val agendaEntries = (agenda as? TimetableAgendaState.Ready)?.entries
    val agendaSegments = agendaEntries?.let { projectTimetableAgendaDay(it, date) }
    val homeworkEntries = (homework as? TimetableHomeworkState.Ready)?.entries
    val homeworkForDay = homeworkEntries?.filter { timetableHomeworkDueOnDate(it, date) }.orEmpty()
    val statusSpec = homeWeekStatusSpec(
        status = day?.status ?: TimetableHomeDayStatus.READING_CACHE,
        onOpenTimetable = onOpenTimetable,
        onOpenAccountSettings = onOpenAccountSettings,
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        statusSpec?.let { spec ->
            HomeWeekStatus(spec, interactive)
        }
        if (day?.status == TimetableHomeDayStatus.READY ||
            day?.status == TimetableHomeDayStatus.EMPTY
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "课表缓存 · ${formatFetchedAt(requireNotNull(day.fetchedAtEpochMillis))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("home_timetable_cache_time"),
                )
                HomeCacheRefreshIcon(
                    isRefreshing = isCacheRefreshing,
                    refreshSequence = cacheRefreshSequence,
                    interactive = interactive,
                    onClick = onRefreshCache,
                )
            }
        }
        if (agenda is TimetableAgendaState.Loading) {
            Text(
                "正在读取本机日程…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("home_timetable_agenda_loading"),
            )
        } else if (agenda is TimetableAgendaState.Failed) {
            Text(
                "本机日程读取失败。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("home_timetable_agenda_failed"),
            )
        }
        if (homework is TimetableHomeworkState.Failed) {
            Text(
                "本机作业读取失败。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("home_timetable_homework_failed"),
            )
        }

        val timeline = buildHomeTimeline(day, agendaSegments.orEmpty(), homeworkForDay)
        if (timeline.isNotEmpty()) {
            val timeStyle = MaterialTheme.typography.labelSmall
            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val timeColumnWidth = remember(timeline, timeStyle, textMeasurer, density) {
                val maxMeasuredPx = timeline.maxOfOrNull { item ->
                    textMeasurer.measure(
                        text = homeTimelineTimeLabel(item),
                        style = timeStyle,
                        maxLines = 1,
                        softWrap = false,
                    ).size.width
                } ?: 0
                with(density) {
                    (maxMeasuredPx.toDp() + 1.dp).coerceAtLeast(28.dp)
                }
            }
            Column(Modifier.fillMaxWidth()) {
                timeline.forEachIndexed { index, item ->
                    val isLast = index == timeline.lastIndex
                    HomeTimelineRow(
                        item = item,
                        timeColumnWidth = timeColumnWidth,
                        isToday = isToday,
                        nowMinute = liveNowMinute,
                        isFirst = index == 0,
                        isLast = isLast,
                        gapAfter = if (isLast) 0.dp else 8.dp,
                        onCourseClick = onCourseClick,
                        onAgendaClick = onAgendaClick,
                        onHomeworkClick = onHomeworkClick,
                        interactive = interactive,
                    )
                }
            }
        } else if (agendaEntries != null && day?.status in setOf(
                TimetableHomeDayStatus.READY,
                TimetableHomeDayStatus.EMPTY,
            )
        ) {
            Text(
                "当天没有安排。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("home_timetable_empty"),
            )
        } else if (agendaEntries != null && day?.status !in setOf(
                TimetableHomeDayStatus.READY,
                TimetableHomeDayStatus.EMPTY,
            ) && agendaSegments.isNullOrEmpty()
        ) {
            Text(
                "没有本机个人日程。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("home_timetable_personal_empty"),
            )
        } else if (agenda == null && day?.status == TimetableHomeDayStatus.EMPTY) {
            Text(
                "这一天没有排课。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("home_timetable_school_empty"),
            )
        }
    }
}

@Composable
private fun HomeCacheRefreshIcon(
    isRefreshing: Boolean,
    refreshSequence: Int,
    interactive: Boolean,
    onClick: (() -> Unit)?,
) {
    val reducedMotion = com.upcpocket.app.ui.components.rememberCampusReducedMotion()
    val rotation = remember { Animatable(0f) }
    val reducedAlpha = remember { Animatable(1f) }
    val initialSequence = remember { refreshSequence }
    val currentIsRefreshing by rememberUpdatedState(isRefreshing)

    LaunchedEffect(refreshSequence, reducedMotion) {
        if (refreshSequence <= initialSequence) {
            rotation.snapTo(0f)
            reducedAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        if (reducedMotion) {
            rotation.snapTo(0f)
            do {
                CampusMotion.animateReducedAlphaTo(reducedAlpha, 0.45f)
                CampusMotion.animateReducedAlphaTo(reducedAlpha, 1f)
            } while (currentIsRefreshing)
            reducedAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        reducedAlpha.snapTo(1f)
        rotation.snapTo(0f)
        if (currentIsRefreshing) {
            while (currentIsRefreshing) {
                rotation.animateTo(
                    targetValue = rotation.value + 360f,
                    animationSpec = tween(durationMillis = 600, easing = LinearEasing),
                )
            }
        } else {
            rotation.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 550, easing = CampusMotion.EaseOutStrong),
            )
        }
        rotation.snapTo(0f)
    }

    val iconModifier = Modifier
        .size(14.dp)
        .graphicsLayer {
            rotationZ = if (reducedMotion) 0f else rotation.value
            alpha = if (reducedMotion) reducedAlpha.value else 1f
        }
    val comma = LocalUiStyle.current == UiStyle.COMMA_GLASS
    if (onClick != null) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .then(if (comma) Modifier.glassHighlight(CircleShape) else Modifier)
                .clickable(
                    enabled = interactive && !isRefreshing,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(2.dp)
                .testTag("home_timetable_cache_refresh"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = CampusIcons.Outlined.Refresh,
                contentDescription = "刷新课表缓存",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = iconModifier,
            )
        }
    } else {
        Icon(
            imageVector = CampusIcons.Outlined.Refresh,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = iconModifier.testTag("home_timetable_cache_refresh"),
        )
    }
}

@Composable
private fun HomeWeekStatus(spec: TodayStatusSpec, interactive: Boolean) {
    Row(
        Modifier.fillMaxWidth().testTag("home_timetable_status"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            spec.text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (spec.actionLabel != null && spec.action != null) {
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = spec.action,
                enabled = interactive,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) { Text(spec.actionLabel) }
        }
    }
}

private fun homeWeekStatusSpec(
    status: TimetableHomeDayStatus,
    onOpenTimetable: () -> Unit,
    onOpenAccountSettings: () -> Unit,
): TodayStatusSpec? = when (status) {
    TimetableHomeDayStatus.ACCOUNT_RESTORING -> TodayStatusSpec("正在恢复学校账号。")
    TimetableHomeDayStatus.ACCOUNT_REQUIRED -> TodayStatusSpec(
        text = "请先保存学校账号。",
        actionLabel = "学校账号",
        action = onOpenAccountSettings,
    )
    TimetableHomeDayStatus.ACCOUNT_BLOCKED -> TodayStatusSpec(
        text = "学校账号正在切换或清理。",
        actionLabel = "学校账号",
        action = onOpenAccountSettings,
    )
    TimetableHomeDayStatus.READING_CACHE -> TodayStatusSpec("正在读取本机课表…")
    TimetableHomeDayStatus.NOT_SYNCED -> TodayStatusSpec(
        text = "这一天的课表尚未同步。",
        actionLabel = "去课表",
        action = onOpenTimetable,
    )
    TimetableHomeDayStatus.OUTSIDE_TERM -> TodayStatusSpec(
        text = "这一天不在已缓存学期内。",
        actionLabel = "查看课表",
        action = onOpenTimetable,
    )
    TimetableHomeDayStatus.READ_ERROR -> TodayStatusSpec(
        text = "本机课表读取失败。",
        actionLabel = "去课表",
        action = onOpenTimetable,
    )
    TimetableHomeDayStatus.READY,
    TimetableHomeDayStatus.EMPTY,
    -> null
}

private sealed interface HomeTimelineItem {
    val sortMinute: Int
    val sortKey: String

    data class Course(
        val meeting: TimetableMeeting,
        val range: TimetableClockRange?,
        val colorSlot: Int?,
        val order: Int,
    ) : HomeTimelineItem {
        override val sortMinute: Int
            get() = range?.startMinute ?: (24 * 60 + meeting.startPeriod)
        override val sortKey: String get() = "课程 ${meeting.courseName} ${meeting.instanceId} $order"
    }

    data class Schedule(val segment: TimetableAgendaSegment) : HomeTimelineItem {
        override val sortMinute: Int get() = segment.startMinute
        override val sortKey: String get() = "日程 ${segment.entry.title} ${segment.entry.id}"
    }

    data class Homework(val entry: TimetableHomeworkEntry, val dueMinute: Int) : HomeTimelineItem {
        override val sortMinute: Int get() = dueMinute
        override val sortKey: String get() = "作业 ${entry.title} ${entry.id}"
    }
}

private fun buildHomeTimeline(
    day: TimetableHomeDayState?,
    agendaSegments: List<TimetableAgendaSegment>,
    homeworkEntries: List<TimetableHomeworkEntry> = emptyList(),
): List<HomeTimelineItem> {
    val allowed = day != null && day.status !in setOf(
        TimetableHomeDayStatus.ACCOUNT_RESTORING,
        TimetableHomeDayStatus.ACCOUNT_BLOCKED,
        TimetableHomeDayStatus.READING_CACHE,
    )
    val courses = if (allowed) {
        day.meetings.mapIndexed { index, meeting ->
            HomeTimelineItem.Course(
                meeting = meeting,
                range = UpcTimetableSchedule.range(meeting),
                colorSlot = day.courseColorSlots[courseColorKey(meeting)],
                order = index,
            )
        }
    } else {
        emptyList()
    }
    val homeworkItems = homeworkEntries.map { entry ->
        HomeTimelineItem.Homework(entry = entry, dueMinute = timetableHomeworkMinute(entry))
    }
    return (courses + agendaSegments.map(HomeTimelineItem::Schedule) + homeworkItems)
        .sortedWith(compareBy({ it.sortMinute }, { it.sortKey }))
}

private fun homeTimelineTimeLabel(item: HomeTimelineItem): String = when (item) {
    is HomeTimelineItem.Course -> {
        val range = item.range
        when {
            range != null -> range.startLabel
            item.meeting.startPeriod == item.meeting.endPeriod -> "${item.meeting.startPeriod}节"
            else -> "${item.meeting.startPeriod}–${item.meeting.endPeriod}节"
        }
    }
    is HomeTimelineItem.Schedule -> item.segment.startMinute.let(UpcTimetableSchedule::format)
    is HomeTimelineItem.Homework -> item.dueMinute.let(UpcTimetableSchedule::format)
}

@Composable
private fun HomeTimelineRow(
    item: HomeTimelineItem,
    timeColumnWidth: Dp,
    isToday: Boolean,
    nowMinute: Int?,
    isFirst: Boolean,
    isLast: Boolean,
    gapAfter: Dp,
    onCourseClick: (TimetableMeeting) -> Unit,
    onAgendaClick: ((String) -> Unit)?,
    onHomeworkClick: ((String) -> Unit)? = null,
    interactive: Boolean,
) {
    val course = item as? HomeTimelineItem.Course
    val segment = (item as? HomeTimelineItem.Schedule)?.segment
    val homework = item as? HomeTimelineItem.Homework
    val range = course?.range
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val dotColor = when {
        course != null -> courseTone(course.meeting, course.colorSlot).container
        homework != null && homework.entry.completed -> MaterialTheme.colorScheme.outline
        homework != null -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val current = if (isToday && nowMinute != null) {
        when {
            range != null -> nowMinute in range.startMinute until range.endMinute
            segment != null -> nowMinute in segment.startMinute until segment.endMinute
            else -> false
        }
    } else {
        false
    }
    val ended = isToday && nowMinute != null && when {
        range != null -> range.endMinute <= nowMinute
        segment != null -> segment.endMinute <= nowMinute
        else -> false
    }
    val homeworkOverdue = homework != null && !homework.entry.completed &&
        isToday && nowMinute != null && homework.dueMinute <= nowMinute
    val timeLabel = homeTimelineTimeLabel(item)
    val title = when {
        course != null -> course.meeting.courseName
        homework != null -> homework.entry.title
        else -> segment?.entry?.title.orEmpty()
    }
    val details = when {
        course != null -> listOfNotNull(
            course.meeting.location?.takeIf(String::isNotBlank),
            range?.label ?: "时间待确认",
            course.meeting.teacher?.takeIf(String::isNotBlank),
            if (range == null) periodLabel(course.meeting) else null,
        ).joinToString(" · ")
        homework != null -> listOf(
            homework.entry.platformLabel,
            homework.entry.course,
            "截止 ${UpcTimetableSchedule.format(homework.dueMinute)}",
        ).joinToString(" · ")
        else -> listOfNotNull(
            segment?.entry?.location?.takeIf(String::isNotBlank),
            segment?.let(::timetableAgendaSegmentTimeLabel),
        ).joinToString(" · ")
    }
    val liveStatus = when {
        homework != null && homework.entry.completed -> "已完成"
        homeworkOverdue -> "已截止"
        current && course != null -> "上课中"
        current && segment != null -> "进行中"
        ended -> "已结束"
        else -> null
    }
    val click: () -> Unit = when {
        course != null -> ({ onCourseClick(course.meeting) })
        homework != null -> ({ onHomeworkClick?.invoke(homework.entry.id) })
        segment != null -> ({ onAgendaClick?.invoke(segment.entry.id) })
        else -> ({})
    }

    val source = rememberCampusSheetSource(cornerRadius = 14.dp, title = title)
    val capture = LocalTimetableSheetCapture.current
    val timelineKey = course?.meeting?.instanceId
        ?: homework?.entry?.id
        ?: requireNotNull(segment).entry.id
    val timeTag = "home_timetable_timeline_time_$timelineKey"
    val nodeTag = "home_timetable_timeline_node_$timelineKey"
    val incomingTag = "home_timetable_timeline_track_in_$timelineKey"
    val outgoingTag = "home_timetable_timeline_track_out_$timelineKey"

    Layout(
        content = {
            Text(
                timeLabel,
                modifier = Modifier.testTag(timeTag),
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isFirst) {
                TimelineTrackSegment(incomingTag, trackColor)
            }
            if (!isLast) {
                TimelineTrackSegment(outgoingTag, trackColor)
            }
            Box(
                Modifier
                    .size(10.dp)
                    .background(dotColor, CircleShape)
                    .testTag(nodeTag),
            )
            Column(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .campusSheetSource(source)
                    .clickable(enabled = interactive, role = Role.Button) { capture(source.capture()); click() }
                    .testTag(
                        when {
                            course != null -> "home_timetable_course_${course.meeting.instanceId}"
                            homework != null -> "home_timetable_homework_${homework.entry.id}"
                            else -> "home_timetable_agenda_${segment?.entry?.id.orEmpty()}"
                        },
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        title,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_timetable_timeline_title_$timelineKey"),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (homework?.entry?.completed == true) {
                            TextDecoration.LineThrough
                        } else {
                            null
                        },
                    )
                    HomeTimelineTag(
                        text = when {
                            course?.meeting?.isCustom == true -> "自定义"
                            course != null -> "课程"
                            homework != null -> "作业"
                            else -> "日程"
                        },
                        tint = when {
                            course?.meeting?.isCustom == true || homework != null -> {
                                MaterialTheme.colorScheme.tertiary
                            }
                            else -> MaterialTheme.colorScheme.secondary
                        },
                    )
                    if (liveStatus != null) {
                        HomeTimelineTag(
                            text = liveStatus,
                            tint = when (liveStatus) {
                                "已结束", "已完成" -> MaterialTheme.colorScheme.outline
                                "已截止" -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
                Text(
                    details,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (current && course != null && range != null && nowMinute != null) {
                    val duration = (range.endMinute - range.startMinute).coerceAtLeast(1)
                    val elapsed = (nowMinute - range.startMinute).coerceIn(0, duration)
                    val remaining = (duration - elapsed).coerceAtLeast(0)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { elapsed.toFloat() / duration.toFloat() },
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                        Text(
                            "剩 $remaining 分钟",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_timetable_timeline_row_$timelineKey"),
    ) { measurables, constraints ->
        val preferredTimeWidth = timeColumnWidth.roundToPx()
        val preferredTrackWidth = 14.dp.roundToPx()
        val preferredGapWidth = 6.dp.roundToPx()
        val minimumCardWidth = 120.dp.roundToPx()
        val preferredWidth = preferredTimeWidth + preferredTrackWidth + preferredGapWidth +
            minimumCardWidth
        val rowWidth = constraints.constrainWidth(
            if (constraints.hasBoundedWidth) constraints.maxWidth else preferredWidth,
        )
        val timeWidth = minOf(preferredTimeWidth, rowWidth)
        val trackWidth = minOf(preferredTrackWidth, (rowWidth - timeWidth).coerceAtLeast(0))
        val gapWidth = minOf(
            preferredGapWidth,
            (rowWidth - timeWidth - trackWidth).coerceAtLeast(0),
        )
        val cardWidth = (rowWidth - timeWidth - trackWidth - gapWidth).coerceAtLeast(0)
        val childConstraints = constraints.copy(
            minWidth = timeWidth,
            maxWidth = timeWidth,
            minHeight = 0,
        )
        val time = measurables[0].measure(childConstraints)
        var nextIndex = 1
        val incomingMeasurable = if (!isFirst) measurables[nextIndex++] else null
        val outgoingMeasurable = if (!isLast) measurables[nextIndex++] else null
        val dotSize = minOf(10.dp.roundToPx(), constraints.maxHeight)
        val dot = measurables[nextIndex++].measure(Constraints.fixed(dotSize, dotSize))
        val card = measurables[nextIndex].measure(
            constraints.copy(
                minWidth = cardWidth,
                maxWidth = cardWidth,
                minHeight = 0,
            ),
        )
        val contentHeight = constraints.constrainHeight(
            maxOf(68.dp.roundToPx(), time.height, dot.height, card.height),
        )
        val gapAfterPx = if (isLast) 0 else gapAfter.roundToPx()
        val rowHeight = constraints.constrainHeight(contentHeight + gapAfterPx)
        val centerY = contentHeight / 2
        val trackLineWidth = 1.dp.roundToPx().coerceAtLeast(1)
        val trackX = timeWidth + ((trackWidth - trackLineWidth).coerceAtLeast(0) / 2)
        val incoming = incomingMeasurable?.measure(
            Constraints.fixed(trackLineWidth, centerY),
        )
        val outgoing = outgoingMeasurable?.measure(
            Constraints.fixed(trackLineWidth, rowHeight - centerY),
        )

        layout(rowWidth, rowHeight) {
            time.placeRelative(0, (contentHeight - time.height) / 2)
            incoming?.placeRelative(trackX, 0)
            outgoing?.placeRelative(trackX, centerY)
            dot.placeRelative(
                timeWidth + ((trackWidth - dot.width).coerceAtLeast(0) / 2),
                (contentHeight - dot.height) / 2,
            )
            card.placeRelative(
                timeWidth + trackWidth + gapWidth,
                (contentHeight - card.height) / 2,
            )
        }
    }
}

@Composable
private fun TimelineTrackSegment(tag: String, color: Color) {
    Spacer(
        Modifier
            .testTag(tag)
            .drawBehind {
                drawRect(
                    color = color,
                    size = size,
                )
            },
    )
}

@Composable
private fun HomeTimelineTag(text: String, tint: Color) {
    Text(
        text,
        modifier = Modifier
            .padding(start = 4.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = tint,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

@Composable
private fun AccountBlockedCard(message: String, onOpenAccountSettings: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(
                icon = CampusIcons.Outlined.AccountCircle,
                contentDescription = null,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text("学校账号需要更新", style = MaterialTheme.typography.titleLarge)
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            com.upcpocket.app.ui.components.CampusButton(onClick = onOpenAccountSettings) { Text("更新账号") }
        }
    }
}

@Composable
private fun FirstRunCard(
    isLoading: Boolean,
    onOpenAccountSettings: () -> Unit,
    onAddCustomCourse: (() -> Unit)? = null,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(
                icon = CampusIcons.Outlined.CalendarMonth,
                contentDescription = null,
                size = 48.dp,
            )
            Text("连接课表", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "先设置学校账号，保存后返回这里，点击右上角刷新读取课表；也可先添加自定义课程或考试。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onOpenAccountSettings,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("设置学校账号") }
            if (onAddCustomCourse != null) {
                com.upcpocket.app.ui.components.CampusOutlinedButton(
                    onClick = onAddCustomCourse,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("添加自定义课程") }
            }
            Text(
                text = "保存账号不等于登录成功；需要时请在学校页面完成登录。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReadingCard() {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "正在读取课表…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        com.upcpocket.app.ui.components.CampusSkeletonCardList(
            itemCount = 3,
            contentDescription = "正在读取课表",
        )
    }
}

@Composable
private fun NoTermsCard(
    onSyncNow: () -> Unit = {},
    onAddCustomCourse: (() -> Unit)? = null,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("尚未同步课表", style = MaterialTheme.typography.titleMedium)
            Text(
                "未同步课表，点击下方立即同步或右上角刷新按钮从学校获取；也可先基于内置校历添加自定义课程或考试。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onSyncNow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("立即同步")
            }
            if (onAddCustomCourse != null) {
                com.upcpocket.app.ui.components.CampusOutlinedButton(
                    onClick = onAddCustomCourse,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("添加自定义课程")
                }
            }
        }
    }
}

@Composable
internal fun TermAndWeekHeader(
    state: TimetableUiState,
    onSelectTerm: (TimetableTerm) -> Unit,
    onSelectWeek: (Int) -> Unit,
) {
    val term = state.selectedTermOrNull ?: return
    val rangeStart = state.weekDates.minOrNull()
    val rangeEnd = state.weekDates.maxOrNull()
    val selectedWeek = state.selectedWeek
    val fontScale = LocalDensity.current.fontScale

    GlassCard(Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            val stackRows = maxWidth < 300.dp || fontScale > 1.15f
            if (stackRows) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TermSelector(
                        term = term,
                        terms = state.availableTerms,
                        onSelectTerm = onSelectTerm,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    WeekSelector(
                        term = term,
                        selectedWeek = selectedWeek,
                        rangeStart = rangeStart,
                        rangeEnd = rangeEnd,
                        onSelectWeek = onSelectWeek,
                        modifier = Modifier.fillMaxWidth(),
                        fillWeekButton = true,
                    )
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TermSelector(
                        term = term,
                        terms = state.availableTerms,
                        onSelectTerm = onSelectTerm,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    WeekSelector(
                        term = term,
                        selectedWeek = selectedWeek,
                        rangeStart = rangeStart,
                        rangeEnd = rangeEnd,
                        onSelectWeek = onSelectWeek,
                        fillWeekButton = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun TermSelector(
    term: TimetableTerm,
    terms: List<TimetableTerm>,
    onSelectTerm: (TimetableTerm) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        com.upcpocket.app.ui.components.CampusTextButton(
            onClick = { menuOpen = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(
                    term.label,
                    modifier = Modifier.fillMaxWidth().testTag("timetable_term_label"),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "共 ${term.totalWeeks} 周",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Icon(
                CampusIcons.Filled.ArrowDropDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            terms.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            item.label,
                            fontWeight = if (item == term) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onSelectTerm(item)
                    },
                )
            }
        }
    }
}

@Composable
private fun WeekSelector(
    term: TimetableTerm,
    selectedWeek: Int?,
    rangeStart: LocalDate?,
    rangeEnd: LocalDate?,
    onSelectWeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fillWeekButton: Boolean,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { selectedWeek?.let { onSelectWeek((it - 1).coerceAtLeast(1)) } },
            enabled = selectedWeek != null && selectedWeek > 1,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(CampusIcons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一周")
        }
        Box(Modifier.then(if (fillWeekButton) Modifier.weight(1f) else Modifier)) {
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = { menuOpen = true },
                modifier = if (fillWeekButton) Modifier.fillMaxWidth() else Modifier,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "第 ${selectedWeek ?: "–"} 周",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (rangeStart != null && rangeEnd != null) {
                        Text(
                            "${rangeStart.monthValue}/${rangeStart.dayOfMonth}" +
                                " – ${rangeEnd.monthValue}/${rangeEnd.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                (1..term.totalWeeks).forEach { week ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                "第 $week 周",
                                fontWeight = if (selectedWeek == week) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onSelectWeek(week)
                        },
                    )
                }
            }
        }
        IconButton(
            onClick = {
                selectedWeek?.let { onSelectWeek((it + 1).coerceAtMost(term.totalWeeks)) }
            },
            enabled = selectedWeek != null && selectedWeek < term.totalWeeks,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(CampusIcons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一周")
        }
    }
}

@Composable
internal fun ConnectionBanner(
    state: TimetableUiState,
    onRetry: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenWebLogin: () -> Unit,
) {
    val tone = connectionTone(state.connection)
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("课表状态", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                StatusPill(
                    text = connectionLabel(state.connection),
                    containerColor = tone.container,
                    contentColor = tone.content,
                )
            }
            if (state.message != null) {
                Text(
                    state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (!state.isBusy && state.connection == TimetableConnection.IDLE) {
                Text(
                    "账号已保存，点击右上角刷新读取课表。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (state.connection == TimetableConnection.INTERACTION_REQUIRED) {
                Text(
                    "账号已保存。请打开学校登录，完成网页登录并等待课表页面加载。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            state.weekFetchedAtEpochMillis?.let { fetched ->
                Text(
                    "更新于 ${formatFetchedAt(fetched)}" +
                        if (state.weekState == TimetableWeekState.CACHED || state.connection == TimetableConnection.DEGRADED_CACHE) " · 本机缓存" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (state.isBusy) {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.connection == TimetableConnection.INTERACTION_REQUIRED) {
                    com.upcpocket.app.ui.components.CampusButton(onClick = onOpenLogin) { Text("学校登录") }
                }
                if (state.canRetry && !state.isBusy) {
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry) { Text("重试") }
                }
                if (state.connection == TimetableConnection.NOT_CONFIGURED ||
                    state.connection == TimetableConnection.AUTH_FAILED ||
                    state.accountSavedUnverified
                ) {
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onOpenAccountSettings) { Text("学校账号") }
                }
                if (state.connection != TimetableConnection.INTERACTION_REQUIRED &&
                    state.connection != TimetableConnection.NOT_CONFIGURED &&
                    !state.accountBlocked
                ) {
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onOpenWebLogin) { Text("网页登录") }
                }
            }
        }
    }
}

@Composable
internal fun WeekPanel(
    state: TimetableUiState,
    onCourseClick: (TimetableMeeting) -> Unit,
    onFetchWeek: (() -> Unit)? = null,
    onAddCustomCourse: (() -> Unit)? = null,
    daysWithAgenda: Set<LocalDate> = emptySet(),
    onAgendaDateClick: ((LocalDate) -> Unit)? = null,
) {
    GlassCard(
        Modifier.fillMaxWidth().campusReducedReflowFade(
            changeKey = Triple(state.selectedYear, state.selectedTerm, state.selectedWeek),
            resetKey = listOf(
                state.accountEpoch, state.selectedYear, state.selectedTerm,
                state.weekState == TimetableWeekState.NOT_QUERIED ||
                    state.weekState == TimetableWeekState.ERROR ||
                    (state.weekState == TimetableWeekState.LOADING && state.meetings.isEmpty()),
            ),
        ),
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                state.weekFetchedAtEpochMillis?.let { fetched ->
                    if (state.weekState == TimetableWeekState.CACHED ||
                        (state.weekState == TimetableWeekState.EMPTY && state.connection == TimetableConnection.DEGRADED_CACHE)
                    ) {
                        Text(
                            text = "本机缓存 · ${formatFetchedAt(fetched)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
                if (state.hasCustomOnlyWeek && state.weekFetchedAtEpochMillis == null && onFetchWeek != null && !state.isBusy && state.accountSavedUnverified) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = onFetchWeek,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) { Text("拉取本周") }
                }
                Spacer(Modifier.weight(1f))
                when {
                    state.hasCustomOnlyWeek && state.weekFetchedAtEpochMillis == null -> StatusPill(
                        text = "仅自定义",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    state.weekState == TimetableWeekState.READY -> StatusPill(
                        text = "已更新",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    state.weekState == TimetableWeekState.CACHED ||
                        (state.weekState == TimetableWeekState.EMPTY && state.connection == TimetableConnection.DEGRADED_CACHE) -> StatusPill(
                        text = "本机缓存",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    state.weekState == TimetableWeekState.ERROR -> StatusPill(
                        text = "未更新",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    state.weekState == TimetableWeekState.EMPTY -> StatusPill(
                        text = "已更新",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            val hasRenderableCustomGrid = state.meetings.isNotEmpty() && state.weekDates.size == 7
            when (state.weekState) {
                TimetableWeekState.NOT_QUERIED -> if (hasRenderableCustomGrid) {
                    WeekGrid(state, onCourseClick, daysWithAgenda, onAgendaDateClick)
                } else {
                    val weekLabel = state.selectedWeek?.let { "第 $it 周尚未缓存" } ?: "本周尚未缓存"
                    EmptyWeekHint(
                        text = "$weekLabel\n可点击下方按需拉取，或点右上角刷新同步学校最新课表。",
                        actionLabel = if (onFetchWeek != null && !state.isBusy) "拉取本周课表" else null,
                        onAction = onFetchWeek,
                        secondaryActionLabel = if (onAddCustomCourse != null) "添加自定义课程" else null,
                        onSecondaryAction = onAddCustomCourse,
                    )
                }
                TimetableWeekState.ERROR -> if (hasRenderableCustomGrid) {
                    WeekGrid(state, onCourseClick, daysWithAgenda, onAgendaDateClick)
                } else {
                    EmptyWeekHint(
                        text = "查询失败，暂无缓存。",
                        actionLabel = if (onFetchWeek != null && !state.isBusy) "拉取本周课表" else null,
                        onAction = onFetchWeek,
                        secondaryActionLabel = if (onAddCustomCourse != null) "添加自定义课程" else null,
                        onSecondaryAction = onAddCustomCourse,
                    )
                }
                TimetableWeekState.LOADING -> if (state.meetings.isEmpty()) {
                    com.upcpocket.app.ui.components.CampusSkeletonCardList(
                        itemCount = 2,
                        contentDescription = "正在加载本周课表",
                    )
                } else {
                    WeekGrid(state, onCourseClick, daysWithAgenda, onAgendaDateClick)
                }
                TimetableWeekState.EMPTY -> EmptyWeekHint(
                    text = "本周无课程",
                    secondaryActionLabel = if (onAddCustomCourse != null) "添加自定义课程" else null,
                    onSecondaryAction = onAddCustomCourse,
                )
                TimetableWeekState.READY,
                TimetableWeekState.CACHED,
                -> WeekGrid(state, onCourseClick, daysWithAgenda, onAgendaDateClick)
            }
        }
    }
}

@Composable
private fun EmptyWeekHint(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            com.upcpocket.app.ui.components.CampusOutlinedButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            com.upcpocket.app.ui.components.CampusTextButton(onClick = onSecondaryAction) {
                Text(secondaryActionLabel)
            }
        }
    }
}

// 常规行高沿用原版 44dp；大字号按比例扩展，窄窗口通过横滑保持可读宽度。
// 13–14 节没有学校官方时刻，显示“待确认”，不按等差推算，也不新增第 15 节。
private val BASE_SLOT_HEIGHT = 44.dp
private const val PERIODS = 14
private val PERIOD_COLUMN_WIDTH = 48.dp
private val BASE_DAY_HEADER_HEIGHT = 40.dp
private val BASE_MIN_DAY_WIDTH = 32.dp

private val CARD_DETAIL_MIN_WIDTH = 27.dp
private val CARD_COMPACT_MIN_WIDTH = 24.dp

@Composable
private fun WeekGrid(
    state: TimetableUiState,
    onCourseClick: (TimetableMeeting) -> Unit,
    daysWithAgenda: Set<LocalDate> = emptySet(),
    onAgendaDateClick: ((LocalDate) -> Unit)? = null,
) {
    var actualToday by remember { mutableStateOf(LocalDate.now(TIMETABLE_ZONE)) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = ZonedDateTime.now(TIMETABLE_ZONE)
            val nextDate = now.toLocalDate().plusDays(1).atStartOfDay(TIMETABLE_ZONE)
            delay(Duration.between(now, nextDate).toMillis().coerceAtLeast(1L))
            actualToday = LocalDate.now(TIMETABLE_ZONE)
        }
    }
    val view = remember(state.weekDates, state.meetings) {
        runCatching { buildTimetableWeekView(state.weekDates, state.meetings) }.getOrNull()
    } ?: return
    val byDate = view.meetings.groupBy { it.date }
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val standardSlotHeight = if (fontScale > 1.15f) {
        58.dp * fontScale
    } else {
        maxOf(BASE_SLOT_HEIGHT, BASE_SLOT_HEIGHT * fontScale)
    }
    val dayHeaderHeight = maxOf(BASE_DAY_HEADER_HEIGHT, BASE_DAY_HEADER_HEIGHT * fontScale)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val viewportWidth = maxWidth
        val viewportPx = constraints.maxWidth
        val minDayPx = with(density) { (BASE_MIN_DAY_WIDTH * fontScale).roundToPx() }
        val minPeriodPx = with(density) { (34.dp * fontScale).roundToPx() }
        val preferredPeriodPx = with(density) { maxOf(PERIOD_COLUMN_WIDTH, 34.dp * fontScale).roundToPx() }
        val periodPx = (viewportPx - 7 * minDayPx).coerceIn(minPeriodPx, preferredPeriodPx)
        val needsScroll = periodPx + 7 * minDayPx > viewportPx
        val dayBudgetPx = if (needsScroll) 7 * minDayPx else viewportPx - periodPx
        val dayWidthsPx = List(7) { dayBudgetPx / 7 + if (it < dayBudgetPx % 7) 1 else 0 }
        val dayOffsetsPx = dayWidthsPx.indices.map { index -> periodPx + dayWidthsPx.take(index).sum() }
        val dayWidths = with(density) { dayWidthsPx.map { it.toDp() } }
        val dayOffsets = with(density) { dayOffsetsPx.map { it.toDp() } }
        val placedPeriodWidth = with(density) { periodPx.toDp() }
        val slotHeight = with(density) { standardSlotHeight.roundToPx().toDp() }
        val reducedMotion = rememberCampusReducedMotion()
        val innerPadding = with(density) { 0.5.dp.roundToPx().toDp() }
        val placements = remember(view.meetings, view.dates, dayWidths, dayOffsets, slotHeight, dayHeaderHeight, innerPadding, density) {
            val candidates = view.dates.flatMapIndexed { dayIndex, date ->
                val meetings = byDate[date].orEmpty()
                val lanes = assignLanes(meetings)
                meetings.mapIndexed { index, meeting ->
                    val lane = lanes.getOrElse(index) { DayLane(lane = 0, laneCount = 1) }
                    val laneWidth = (dayWidths[dayIndex] - innerPadding * 2) / lane.laneCount.coerceAtLeast(1)
                    WeekCoursePlacement(
                        series = listOf(meeting.courseId?.takeIf { it.isNotBlank() } ?: meeting.courseName, meeting.teacher.orEmpty()),
                        meeting = meeting, index = index,
                        x = dayOffsets[dayIndex] + innerPadding + laneWidth * lane.lane + 1.dp,
                        y = with(density) {
                            dayHeaderHeight.roundToPx().toDp() +
                                (slotHeight * (meeting.startPeriod - 1) + 1.dp).roundToPx().toDp()
                        },
                        width = (laneWidth - 2.dp).coerceAtLeast(1.dp),
                        height = slotHeight * (meeting.endPeriod - meeting.startPeriod + 1) - 2.dp,
                    )
                }
            }
            candidates
        }
        Column {
            if (needsScroll) {
                Text("左右滑动查看完整课表", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                Modifier.then(if (needsScroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                    .testTag("timetable_week_grid"),
            ) {
                Row {
                    Column(Modifier.width(placedPeriodWidth)) {
                        Spacer(Modifier.height(dayHeaderHeight))
                        repeat(PERIODS) { index ->
                            val period = index + 1
                            val range = UpcTimetableSchedule.period(period)
                            Column(
                                Modifier
                                    .height(slotHeight)
                                    .fillMaxWidth()
                                    .testTag("timetable_period_$period")
                                    .padding(top = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "$period",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (range != null) {
                                    Text(
                                        range.startLabel,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 9.sp,
                                        lineHeight = 10.sp,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        range.endLabel,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 9.sp,
                                        lineHeight = 10.sp,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                    )
                                } else {
                                    Text(
                                        "待确认",
                                        color = MaterialTheme.colorScheme.outline,
                                        fontSize = 9.sp,
                                        lineHeight = 10.sp,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                    view.dates.forEachIndexed { dayIndex, date ->
                        DayColumn(
                            date = date,
                            width = dayWidths[dayIndex],
                            slotHeight = slotHeight,
                            dayHeaderHeight = dayHeaderHeight,
                            isToday = date == actualToday,
                            known = date in view.knownDates,
                            hasAgenda = date in daysWithAgenda,
                            onAgendaClick = onAgendaDateClick?.let { callback ->
                                { callback(date) }
                            },
                        )
                    }
                }
                val overlayModifier = Modifier.matchParentSize()
                val configuration = LocalConfiguration.current
                val layoutDirection = LocalLayoutDirection.current
                key(state.accountEpoch, state.selectedYear, state.selectedTerm, viewportWidth,
                    configuration.screenWidthDp, configuration.screenHeightDp, layoutDirection, density.density, fontScale) {
                    if (reducedMotion) {
                        WeekCourseOverlay(placements, state.courseColorSlots, onCourseClick, true, null, overlayModifier)
                    } else {
                        LookaheadScope {
                            WeekCourseOverlay(placements, state.courseColorSlots, onCourseClick, false, this, overlayModifier)
                        }
                    }
                }
            }
        }
    }
}

internal data class WeekCoursePlacement(
    val series: List<String>,
    val meeting: TimetableMeeting,
    val index: Int,
    val x: Dp,
    val y: Dp,
    val width: Dp,
    val height: Dp,
    val id: List<String> = emptyList(),
)

// Match unambiguous identical slots first, then a single remaining pair in a series.
// Ambiguous duplicates deliberately receive fresh identities and fade instead of moving.
internal fun matchWeekPlacements(
    previous: List<WeekCoursePlacement>,
    current: List<WeekCoursePlacement>,
): List<WeekCoursePlacement> {
    fun slot(item: WeekCoursePlacement) = listOf(
        item.meeting.weekday, item.meeting.startPeriod, item.meeting.endPeriod,
    )
    val result = arrayOfNulls<List<String>>(current.size)
    val remainingOld = previous.indices.toMutableSet()
    val remainingNew = current.indices.toMutableSet()
    val oldSlots = previous.indices.groupBy { previous[it].series to slot(previous[it]) }
    val newSlots = current.indices.groupBy { current[it].series to slot(current[it]) }
    for ((key, newIndices) in newSlots) {
        val oldIndices = oldSlots[key].orEmpty()
        if (oldIndices.size == 1 && newIndices.size == 1) {
            val old = oldIndices.single()
            val new = newIndices.single()
            result[new] = previous[old].id
            remainingOld.remove(old)
            remainingNew.remove(new)
        }
    }
    val oldSeries = remainingOld.groupBy { previous[it].series }
    val newSeries = remainingNew.groupBy { current[it].series }
    for ((series, newIndices) in newSeries) {
        val oldIndices = oldSeries[series].orEmpty()
        if (oldIndices.size == 1 && newIndices.size == 1) {
            result[newIndices.single()] = previous[oldIndices.single()].id
        }
    }
    val used = previous.mapTo(mutableSetOf()) { it.id }
    return current.mapIndexed { index, item ->
        val id = result[index] ?: run {
            val base = item.series + slot(item).map(Int::toString)
            var suffix = 0
            var candidate = base + suffix.toString()
            while (candidate in used) {
                suffix++
                candidate = base + suffix.toString()
            }
            used.add(candidate)
            candidate
        }
        item.copy(id = id)
    }
}

@Composable
private fun WeekCourseOverlay(
    placements: List<WeekCoursePlacement>,
    colorSlots: Map<String, Int>,
    onCourseClick: (TimetableMeeting) -> Unit,
    reducedMotion: Boolean,
    scope: androidx.compose.ui.layout.LookaheadScope?,
    modifier: Modifier,
) {
    var previous by remember { mutableStateOf(matchWeekPlacements(emptyList(), placements)) }
    val resolved = remember(placements) {
        if (previous.map { it.copy(id = emptyList()) } == placements) previous
        else matchWeekPlacements(previous, placements)
    }
    var exiting by remember { mutableStateOf(emptyList<WeekCoursePlacement>()) }
    var exitingFor by remember { mutableStateOf(placements) }
    var exitGeneration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(placements, reducedMotion) {
        val currentIds = resolved.mapTo(hashSetOf()) { it.id }
        exitingFor = placements
        exitGeneration++
        exiting = if (reducedMotion) emptyList() else previous.filter { it.id !in currentIds }
        previous = resolved
        if (exiting.isNotEmpty()) {
            delay(90)
            exiting = emptyList()
        }
    }
    Box(modifier) {
        exiting.filter { old -> exitingFor == placements && resolved.none { it.id == old.id } }.forEach { item ->
            key("exit", exitGeneration, item.id) {
                val visibility = remember { MutableTransitionState(true).apply { targetState = false } }
                AnimatedVisibility(visibleState = visibility, enter = fadeIn(tween(150, delayMillis = 150)), exit = fadeOut(tween(90))) {
                    WeekCourseCard(item, colorSlots, onCourseClick, Modifier.offset(item.x, item.y), active = false)
                }
            }
        }
        resolved.forEach { item ->
            key(item.id) {
                val visibility = remember { MutableTransitionState(reducedMotion || previous.any { it.id == item.id }).apply { targetState = true } }
                val position = Modifier.offset(item.x, item.y)
                val modifier = if (reducedMotion || scope == null) position else Modifier.animateBounds(
                    lookaheadScope = scope,
                    modifier = position,
                    boundsTransform = BoundsTransform { _, _ -> tween(300, easing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)) },
                )
                AnimatedVisibility(visibleState = visibility, modifier = modifier, enter = fadeIn(tween(150, delayMillis = 150)), exit = fadeOut(tween(90))) {
                    WeekCourseCard(item, colorSlots, onCourseClick, Modifier, active = visibility.isIdle && visibility.currentState)
                }
            }
        }
    }
}

@Composable
private fun WeekCourseCard(
    item: WeekCoursePlacement,
    colorSlots: Map<String, Int>,
    onCourseClick: (TimetableMeeting) -> Unit,
    modifier: Modifier,
    active: Boolean,
) {
    val meeting = item.meeting
    val index = item.index
    val cardWidth = item.width
    val height = item.height
    val periodCount = meeting.endPeriod - meeting.startPeriod + 1
    val tone = courseTone(meeting, colorSlots[courseColorKey(meeting)])
    val source = rememberCampusSheetSource(color = tone.container, cornerRadius = 6.dp, title = meeting.courseName)
    val capture = LocalTimetableSheetCapture.current
    val timeLabel = UpcTimetableSchedule.label(meeting)
    val timeLines = timeLabel?.split('–', limit = 2)?.let { parts ->
        if (parts.size == 2) "${parts[0]}\n${parts[1]}" else timeLabel
    } ?: "时间待确认"
    val location = meeting.location?.takeIf(String::isNotBlank) ?: "地点未提供"
    val courseTag = "timetable_course_${meeting.date}_${meeting.startPeriod}_$index"
    Surface(
        modifier = modifier
            .width(cardWidth)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(tone.container, RoundedCornerShape(6.dp))
            .then(
                if (meeting.isCustom) {
                    Modifier.border(1.dp, tone.content.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                } else {
                    Modifier
                },
            )
            .glassHighlight(RoundedCornerShape(6.dp))
            .then(if (active) Modifier.campusSheetSource(source).clickable {
                capture(source.capture())
                onCourseClick(meeting)
            } else Modifier)
            .then(if (active) Modifier.semantics {
                contentDescription = listOfNotNull(
                    "课程详情 ${meeting.courseName}",
                    if (meeting.isCustom) "自定义日程" else null,
                    meeting.sourcePeriodsLabel(),
                    "上课时间 ${timeLabel ?: "时间待确认"}",
                    meeting.location?.takeIf(String::isNotBlank)?.let { "地点 $it" },
                ).joinToString("，")
            } else Modifier.clearAndSetSemantics { }),
        shape = RoundedCornerShape(6.dp),
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        if (periodCount >= 2 && cardWidth >= CARD_DETAIL_MIN_WIDTH * LocalDensity.current.fontScale.coerceAtMost(1f)) {
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 1.dp, vertical = 1.dp),
                ) {
                    TimetableCardRegion {
                        TimetableCardText(
                            text = meeting.courseName,
                            color = tone.content,
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            maxLines = 2,
                            fontWeight = FontWeight.SemiBold,
                            testTag = "${courseTag}_title",
                        )
                    }
                    TimetableCardRegion {
                        TimetableCardText(
                            text = timeLines,
                            color = tone.content.copy(alpha = 0.9f),
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            maxLines = 2,
                            testTag = "${courseTag}_time",
                        )
                    }
                    TimetableCardRegion {
                        TimetableCardText(
                            text = location,
                            color = tone.content.copy(alpha = 0.85f),
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            maxLines = 2,
                            testTag = "${courseTag}_location",
                        )
                    }
                }
                if (meeting.isCustom) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .background(tone.content.copy(alpha = 0.16f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 2.dp, vertical = 0.5.dp),
                    ) {
                        Text(
                            "自定义",
                            color = tone.content,
                            fontSize = 6.5.sp,
                            lineHeight = 7.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            val narrow = cardWidth < CARD_COMPACT_MIN_WIDTH
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 0.5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                TimetableCardText(
                    text = meeting.courseName,
                    color = tone.content,
                    fontSize = if (narrow) 7.sp else 9.sp,
                    lineHeight = if (narrow) 8.sp else 10.sp,
                    maxLines = 2,
                    fontWeight = FontWeight.SemiBold,
                    testTag = "${courseTag}_title",
                )
            }
        }
    }
}

@Composable
private fun DayColumn(
    date: LocalDate,
    width: Dp,
    slotHeight: Dp,
    dayHeaderHeight: Dp,
    isToday: Boolean,
    known: Boolean,
    hasAgenda: Boolean = false,
    onAgendaClick: (() -> Unit)? = null,
) {
    val daySource = rememberCampusSheetSource(cornerRadius = 6.dp)
    val capture = LocalTimetableSheetCapture.current
    Column(
        Modifier
            .width(width)
            .padding(horizontal = 0.5.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(dayHeaderHeight)
                .testTag("timetable_day_header_$date")
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                .glassPane(
                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
                    color = if (isToday) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    } else {
                        Color.Transparent
                    },
                )
                .then(
                    if (onAgendaClick != null) {
                        Modifier.campusSheetSource(daySource).clickable(
                            onClickLabel = "查看 ${date.monthValue}月${date.dayOfMonth}日个人日程",
                            role = Role.Button,
                            onClick = { capture(daySource.capture()); onAgendaClick() },
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = weekdayLabel(date.dayOfWeek.value),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    maxLines = 1,
                )
                Text(
                    "${date.monthValue}/${date.dayOfMonth}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    maxLines = 1,
                )
                if (!known) {
                    Text(
                        "未同步",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 7.sp,
                        lineHeight = 8.sp,
                        maxLines = 1,
                    )
                }
            }
            if (hasAgenda) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 3.dp, end = 3.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                        .testTag("timetable_day_agenda_$date"),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(slotHeight * PERIODS)
                .testTag("timetable_day_slots_$date")
                .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                .glassPane(
                    shape = RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp),
                    color = if (isToday) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.74f)
                    },
                ),
        ) {
            val gridLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val stroke = 0.5.dp.toPx()
                        for (period in 2 until PERIODS step 2) {
                            val y = slotHeight.toPx() * period
                            drawLine(
                                color = gridLine,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = stroke,
                            )
                        }
                    }
                    .border(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f),
                        RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp),
                    ),
            )
            if (!known) {
                Text(
                    "课程未同步",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp),
                )
            }


        }
    }
}

@Composable
internal fun TodayPanel(
    state: TimetableTodayUiState,
    onCourseClick: (TimetableMeeting) -> Unit,
    showDate: Boolean = true,
    onOpenTimetable: (() -> Unit)? = null,
    onOpenAccountSettings: (() -> Unit)? = null,
    agenda: TimetableAgendaState? = null,
    onAgendaClick: ((String) -> Unit)? = null,
    onAgendaCreate: (() -> Unit)? = null,
) {
    val addSource = rememberCampusSheetSource()
    val capture = LocalTimetableSheetCapture.current
    val today = state.today
    var todayNow by remember { mutableStateOf(java.time.LocalDate.now(TIMETABLE_ZONE)) }
    var now by remember { mutableStateOf(java.time.LocalTime.now(TIMETABLE_ZONE)) }
    val pageActive = LocalPluginPageActive.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(pageActive, lifecycle) {
        if (!pageActive) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                todayNow = java.time.LocalDate.now(TIMETABLE_ZONE)
                now = java.time.LocalTime.now(TIMETABLE_ZONE)
                delay(30_000)
            }
        }
    }
    val matchesActualToday = today == todayNow
    val ranges = remember(state.todayMeetings) {
        state.todayMeetings.associateWith { UpcTimetableSchedule.range(it) }
    }
    val nowMinute = now.hour * 60 + now.minute
    val current = state.todayMeetings.firstOrNull { meeting ->
        ranges[meeting]?.let { nowMinute in it.startMinute until it.endMinute } == true
    }
    val next = state.todayMeetings.firstOrNull { meeting ->
        ranges[meeting]?.let { it.startMinute > nowMinute } == true
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (agenda == null) "今日课程" else "今日安排",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (showDate) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${todayNow.monthValue}月${todayNow.dayOfMonth}日 " +
                            weekdayLabel(todayNow.dayOfWeek.value),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (agenda != null && timetableAgendaNeedsShanghaiNote()) {
                    Text(
                        "上海时间",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .testTag("today_agenda_timezone"),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (matchesActualToday && state.todayLoaded &&
                    state.todayFetchedAtEpochMillis != null
                ) {
                    Text(
                        "更新于 ${formatFetchedAt(state.todayFetchedAtEpochMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (agenda != null && onAgendaCreate != null) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = { capture(addSource.capture()); onAgendaCreate() },
                        modifier = Modifier.campusSheetSource(addSource)
                            .heightIn(min = 48.dp)
                            .testTag("today_agenda_add"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text("新增日程") }
                }
            }
            val schoolStatus = todaySchoolStatus(
                state = state,
                matchesActualToday = matchesActualToday,
                onOpenTimetable = onOpenTimetable,
                onOpenAccountSettings = onOpenAccountSettings,
            )
            schoolStatus?.let { status ->
                TodayStatus(
                    text = status.text,
                    actionLabel = status.actionLabel,
                    action = status.action,
                )
            }
            val schoolReady = schoolStatus == null &&
                state.todayState == TimetableTodayState.READY
            val schoolEmptyToday = schoolStatus == null &&
                state.todayState == TimetableTodayState.EMPTY
            val hasCustomToday = schoolStatus != null &&
                !state.accountBlocked &&
                state.todayState !in setOf(
                    TimetableTodayState.ACCOUNT_RESTORING,
                    TimetableTodayState.ACCOUNT_BLOCKED,
                    TimetableTodayState.READING_CACHE,
                ) &&
                state.todayMeetings.any { it.isCustom }
            val agendaState = agenda
            if (agendaState == null) {
                when {
                    schoolReady || hasCustomToday -> state.todayMeetings.forEach { meeting ->
                        TodayCourseRow(
                            meeting = meeting,
                            range = ranges[meeting],
                            toneSlot = state.todayCourseColorSlots[courseColorKey(meeting)],
                            nowMinute = nowMinute,
                            isCurrent = meeting == current,
                            isNext = meeting == next,
                            showSource = meeting.isCustom,
                            onClick = { onCourseClick(meeting) },
                        )
                    }

                    schoolEmptyToday -> TodayStatus(text = "今天没有排课。")
                    else -> Unit
                }
            } else {
                if (agendaState is TimetableAgendaState.Loading) {
                    Text(
                        "正在读取本机日程…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp).testTag("today_agenda_loading"),
                    )
                } else if (agendaState is TimetableAgendaState.Failed) {
                    Text(
                        "本机日程读取失败。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 4.dp).testTag("today_agenda_failed"),
                    )
                }
                val segments = (agendaState as? TimetableAgendaState.Ready)
                    ?.let { ready -> projectTimetableAgendaDay(ready.entries, todayNow) }
                val openAgenda: (String) -> Unit = onAgendaClick ?: {}
                when {
                    schoolReady || hasCustomToday -> {
                        val items = buildMergedToday(
                            state = state,
                            ranges = ranges,
                            current = current,
                            next = next,
                            segments = segments.orEmpty(),
                        )
                        if (items.isEmpty()) {
                            // 只有日程也读取成功时才说“没有安排”；读取中/失败时
                            // 保留上面的状态行，不伪装成真正的空结果。
                            if (segments != null) {
                                TodayStatus(text = "今天没有安排。")
                            }
                        } else {
                            items.forEach { item ->
                                when (item) {
                                    is TodayAgendaItem.Course -> TodayCourseRow(
                                        meeting = item.meeting,
                                        range = item.range,
                                        toneSlot = item.toneSlot,
                                        nowMinute = nowMinute,
                                        isCurrent = item.isCurrent,
                                        isNext = item.isNext,
                                        showSource = true,
                                        onClick = { onCourseClick(item.meeting) },
                                    )

                                    is TodayAgendaItem.Schedule -> key(item.segment.entry.id) {
                                        TimetableAgendaRow(
                                            segment = item.segment,
                                            nowMinute = nowMinute,
                                            showSourceTag = true,
                                            onClick = { openAgenda(item.segment.entry.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    schoolEmptyToday -> when {
                        segments == null -> Unit
                        segments.isEmpty() -> TodayStatus(text = "今天没有安排。")
                        else -> segments.forEach { segment ->
                            key(segment.entry.id) {
                                TimetableAgendaRow(
                                    segment = segment,
                                    nowMinute = nowMinute,
                                    showSourceTag = true,
                                    onClick = { openAgenda(segment.entry.id) },
                                )
                            }
                        }
                    }

                    else -> when {
                        segments == null -> Unit
                        segments.isEmpty() -> TodayStatus(text = "今天没有个人日程。")
                        else -> segments.forEach { segment ->
                            key(segment.entry.id) {
                                TimetableAgendaRow(
                                    segment = segment,
                                    nowMinute = nowMinute,
                                    showSourceTag = true,
                                    onClick = { openAgenda(segment.entry.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class TodayStatusSpec(
    val text: String,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null,
)

/**
 * 首页学校课程的展示状态；返回 null 表示课程数据可用（READY 或 EMPTY 且已读本机）。
 *
 * 课表账号未保存、未同步、旧账号或旧日期的课程都在这里收敛成明确状态，绝不把过期
 * 课程混入「今日安排」。
 */
private fun todaySchoolStatus(
    state: TimetableTodayUiState,
    matchesActualToday: Boolean,
    onOpenTimetable: (() -> Unit)?,
    onOpenAccountSettings: (() -> Unit)?,
): TodayStatusSpec? = when (state.todayState) {
    TimetableTodayState.ACCOUNT_RESTORING -> TodayStatusSpec(
        text = state.todayMessage ?: "正在恢复学校账号。",
    )

    TimetableTodayState.ACCOUNT_REQUIRED -> TodayStatusSpec(
        text = state.todayMessage ?: "请先保存学校账号。",
        actionLabel = "学校账号",
        action = onOpenAccountSettings,
    )

    TimetableTodayState.ACCOUNT_BLOCKED -> TodayStatusSpec(
        text = state.todayMessage ?: "学校账号暂不可用。",
        actionLabel = "学校账号",
        action = onOpenAccountSettings,
    )

    TimetableTodayState.READING_CACHE -> TodayStatusSpec(
        text = if (matchesActualToday) "正在读取本机课表…" else "今日课表尚未同步。",
        actionLabel = if (matchesActualToday) null else "去课表",
        action = if (matchesActualToday) null else onOpenTimetable,
    )

    TimetableTodayState.NOT_SYNCED -> TodayStatusSpec(
        text = "今日课表尚未同步。",
        actionLabel = "去课表",
        action = onOpenTimetable,
    )

    TimetableTodayState.OUTSIDE_TERM -> if (!matchesActualToday) {
        TodayStatusSpec("今日课表尚未同步。", "去课表", onOpenTimetable)
    } else {
        TodayStatusSpec("今天不在已同步学期内。", "查看课表", onOpenTimetable)
    }

    TimetableTodayState.READ_ERROR -> TodayStatusSpec(
        text = if (matchesActualToday) {
            state.todayMessage ?: "本机课表读取失败。"
        } else {
            "今日课表尚未同步。"
        },
        actionLabel = "去课表",
        action = onOpenTimetable,
    )

    TimetableTodayState.EMPTY,
    TimetableTodayState.READY,
    -> if (!state.todayLoaded || !matchesActualToday) {
        TodayStatusSpec("今日课表尚未同步。", "去课表", onOpenTimetable)
    } else {
        null
    }
}

private sealed interface TodayAgendaItem {
    val sortMinute: Int
    val sortKey: String
    val sortOrder: Int

    data class Course(
        val meeting: TimetableMeeting,
        val range: TimetableClockRange?,
        val toneSlot: Int?,
        val isCurrent: Boolean,
        val isNext: Boolean,
        val order: Int,
    ) : TodayAgendaItem {
        override val sortMinute: Int get() = range?.startMinute ?: Int.MAX_VALUE
        override val sortKey: String get() = "课程 ${meeting.courseName}"
        override val sortOrder: Int get() = order
    }

    data class Schedule(
        val segment: TimetableAgendaSegment,
    ) : TodayAgendaItem {
        override val sortMinute: Int get() = segment.startMinute
        override val sortKey: String get() = "日程 ${segment.entry.title} ${segment.entry.id}"
        override val sortOrder: Int get() = 0
    }
}

/**
 * 学校课程与本机日程按上海当日分钟数合并；时间未知的课程排在最后并保留原文案，
 * 不按节次推算时刻。
 */
private fun buildMergedToday(
    state: TimetableTodayUiState,
    ranges: Map<TimetableMeeting, TimetableClockRange?>,
    current: TimetableMeeting?,
    next: TimetableMeeting?,
    segments: List<TimetableAgendaSegment>,
): List<TodayAgendaItem> {
    val courses = state.todayMeetings.mapIndexed { index, meeting ->
        TodayAgendaItem.Course(
            meeting = meeting,
            range = ranges[meeting],
            toneSlot = state.todayCourseColorSlots[courseColorKey(meeting)],
            isCurrent = meeting == current,
            isNext = meeting == next,
            order = index,
        )
    }
    return (courses + segments.map { TodayAgendaItem.Schedule(it) }).sortedWith(
        compareBy({ it.sortMinute }, { it.sortKey }, { it.sortOrder }),
    )
}

@Composable
private fun TodayCourseRow(
    meeting: TimetableMeeting,
    range: TimetableClockRange?,
    toneSlot: Int?,
    nowMinute: Int,
    isCurrent: Boolean,
    isNext: Boolean,
    showSource: Boolean,
    onClick: () -> Unit,
) {
    val ended = range != null && range.endMinute <= nowMinute
    val tone = courseTone(meeting, toneSlot)
    val source = rememberCampusSheetSource(cornerRadius = 10.dp, title = meeting.courseName)
    val capture = LocalTimetableSheetCapture.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .campusSheetSource(source)
            .clickable { capture(source.capture()); onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(32.dp)
                .background(tone.container, RoundedCornerShape(2.dp))
                .glassHighlight(RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(8.dp))
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    meeting.courseName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (meeting.isCustom) {
                    TodayTag("自定义", MaterialTheme.colorScheme.tertiary)
                } else if (showSource) {
                    TodayTag("课程", MaterialTheme.colorScheme.secondary)
                }
                when {
                    isCurrent -> TodayTag("上课中", MaterialTheme.colorScheme.primary)
                    isNext -> TodayTag("下一堂", MaterialTheme.colorScheme.tertiary)
                }
            }
            Text(
                listOfNotNull(
                    range?.label ?: "时间待确认",
                    meeting.location ?: "地点未提供",
                    if (range == null) periodLabel(meeting) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isCurrent && range != null) {
                val duration = (range.endMinute - range.startMinute).coerceAtLeast(1)
                val elapsed = (nowMinute - range.startMinute).coerceIn(0, duration)
                val remaining = (duration - elapsed).coerceAtLeast(0)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { elapsed.toFloat() / duration.toFloat() },
                        modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(999.dp)),
                    )
                    Text(
                        "剩 $remaining 分钟",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (ended) {
            Text(
                "已结束",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun TodayStatus(
    text: String,
    actionLabel: String? = null,
    action: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && action != null) {
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = action,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun TodayTag(text: String, color: Color) {
    Text(
        text,
        modifier = Modifier.padding(start = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        fontWeight = FontWeight.SemiBold,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CourseDetailBottomSheet(
    meeting: TimetableMeeting,
    onDismiss: () -> Unit,
    onOpenCampusLocation: ((String) -> Unit)? = null,
    onOpenCourseEval: ((String, Boolean) -> Unit)? = null,
    visible: Boolean = true,
    customCourse: CustomTimetableCourse? = null,
    conflicts: List<TimetableCourseConflict> = emptyList(),
    onEditCustom: ((CustomTimetableCourse) -> Unit)? = null,
    onDeleteCustom: ((String) -> Unit)? = null,
    onResolveConflictRemoveWeek: ((String, Int) -> Unit)? = null,
    onResolveConflictIgnore: ((String, String) -> Unit)? = null,
    onManageCustomInTimetable: (() -> Unit)? = null,
) {
    var confirmDelete by remember(meeting.instanceId) { mutableStateOf(false) }
    ModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(meeting.courseName, style = MaterialTheme.typography.titleLarge)
            Text(
                "${meeting.date} ${weekdayLabel(meeting.weekday)} · ${periodLabel(meeting)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = "${meeting.weekLabel} 周",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                if (meeting.isCustom) {
                    StatusPill(
                        text = "本机自定义",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            HorizontalDivider(
                Modifier.padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
            DetailLine("日期", "${meeting.date} ${weekdayLabel(meeting.weekday)}")
            DetailLine("节次", meeting.sourcePeriodsLabel())
            DetailLine("周次", meeting.weekLabel)
            DetailLine("教师", meeting.teacher ?: "未提供")
            DetailLine("地点", meeting.location ?: "未提供")
            val location = meeting.location?.trim()?.takeIf(String::isNotEmpty)
            if (location != null && onOpenCampusLocation != null) {
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = {
                        onDismiss()
                        onOpenCampusLocation(location)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("在校园地图查看")
                }
            }
            if (!meeting.isCustom && onOpenCourseEval != null) {
                val teacherQuery = meeting.teacher?.trim()?.takeIf(String::isNotEmpty)
                val targetQuery = teacherQuery ?: meeting.courseName.trim()
                val courseOnly = teacherQuery == null
                if (targetQuery.isNotEmpty()) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = {
                            onDismiss()
                            onOpenCourseEval(targetQuery, courseOnly)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("查课程评价")
                    }
                }
            }
            DetailLine(
                "上课时间",
                UpcTimetableSchedule.label(meeting) ?: "时间待确认",
            )
            if (meeting.isCustom) {
                DetailLine("来源", "本机自定义日程（换号保留）")
                customCourse?.note?.takeIf(String::isNotBlank)?.let { DetailLine("备注", it) }
            } else {
                DetailLine("课程类型", meeting.courseType ?: "未提供")
                DetailLine("课程编号", meeting.courseId ?: "未提供")
            }
            if (meeting.isCustom && conflicts.isNotEmpty()) {
                HorizontalDivider(
                    Modifier.padding(vertical = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                )
                conflicts.forEach { conflict ->
                    val prefix = if (conflict.kind == TimetableConflictKind.DUPLICATE) "疑似重复" else "时间重叠"
                    Text(
                        "$prefix：第 ${conflict.week} 周与官方课「${conflict.officialCourseName}」重叠",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (onResolveConflictRemoveWeek != null || onResolveConflictIgnore != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (onResolveConflictRemoveWeek != null) {
                                com.upcpocket.app.ui.components.CampusTextButton(
                                    onClick = {
                                        onResolveConflictRemoveWeek(conflict.customCourseId, conflict.week)
                                        onDismiss()
                                    },
                                ) { Text("仅移除第 ${conflict.week} 周") }
                            }
                            if (onResolveConflictIgnore != null) {
                                com.upcpocket.app.ui.components.CampusTextButton(
                                    onClick = {
                                        onResolveConflictIgnore(conflict.customCourseId, conflict.signature)
                                        onDismiss()
                                    },
                                ) { Text("保留两者") }
                            }
                        }
                    }
                }
            }
            if (meeting.sourcePeriods.size != meeting.periods.size) {
                Text(
                    "原始节次不连续，网格分段显示。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "1–12 节按学校作息；13–14 节暂无官方时刻。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (meeting.isCustom && customCourse != null && onDeleteCustom != null) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = { confirmDelete = true },
                        contentColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("删除")
                    }
                }
                if (meeting.isCustom && customCourse != null && onEditCustom != null) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = { onEditCustom(customCourse) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("编辑")
                    }
                }
                if (meeting.isCustom && onManageCustomInTimetable != null) {
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = onManageCustomInTimetable,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("去课表管理")
                    }
                }
                Spacer(Modifier.weight(1f))
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("关闭")
                }
            }
        }
    }
    if (confirmDelete && customCourse != null && onDeleteCustom != null) {
        com.upcpocket.app.ui.components.CampusAlertDialog(
            visible = true,
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除自定义日程？") },
            text = { Text("将从本机课表、首页和桌面组件移除「${customCourse.courseName}」，不影响学校官方课程。") },
            confirmButton = {
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteCustom(customCourse.id)
                    },
                    contentColor = MaterialTheme.colorScheme.error,
                ) { Text("删除") }
            },
            dismissButton = {
                com.upcpocket.app.ui.components.CampusTextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TimetableInfoDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onOpenWebLogin: () -> Unit,
) {
    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text("课表说明") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "官方课表保持只读，不提供导出或课程提醒；可在本机手动添加自定义课程或考试，换号或官方同步均保留。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "若自定义课程与官方同步课程时间重叠或疑似重复，课表顶部会温和提示并由你决定清理、移除冲突周或保留两者。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "周网格按日期连续显示；切换周不影响今日课程。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "1–12 节按学校作息；13–14 节暂无官方时刻，显示“时间待确认”。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "作息来源：中国石油大学（华东）《关于调整作息时间的通知》\n" +
                        UpcTimetableSchedule.SOURCE_URL,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "临时调课或教室变更以学校通知为准；缓存会标明。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row {
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onOpenWebLogin) { Text("网页登录") }
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}

@Composable
private fun connectionTone(connection: TimetableConnection): ToneColors {
    val scheme = MaterialTheme.colorScheme
    return when (connection) {
        TimetableConnection.CONNECTED ->
            ToneColors(scheme.primaryContainer, scheme.onPrimaryContainer)
        TimetableConnection.CONNECTING,
        TimetableConnection.LOADING,
        TimetableConnection.DEGRADED_CACHE,
        TimetableConnection.NETWORK_UNAVAILABLE,
        -> ToneColors(scheme.tertiaryContainer, scheme.onTertiaryContainer)
        TimetableConnection.AUTH_FAILED,
        TimetableConnection.SESSION_EXPIRED,
        TimetableConnection.PROTOCOL_ERROR,
        TimetableConnection.BLOCKED_BY_CLEANUP,
        -> ToneColors(scheme.errorContainer, scheme.onErrorContainer)
        else -> ToneColors(scheme.surfaceVariant, scheme.onSurfaceVariant)
    }
}

private data class DayLane(val lane: Int, val laneCount: Int)

private fun assignLanes(meetings: List<TimetableMeeting>): List<DayLane> {
    if (meetings.isEmpty()) return emptyList()
    val result = MutableList(meetings.size) { DayLane(lane = 0, laneCount = 1) }
    val lanes = IntArray(meetings.size)
    val laneEnds = mutableListOf<Int>()
    var groupStart = 0
    var groupMaxEnd = 0
    meetings.forEachIndexed { index, meeting ->
        if (index > groupStart && meeting.startPeriod > groupMaxEnd) {
            val laneCount = laneEnds.size
            for (member in groupStart until index) {
                result[member] = DayLane(lanes[member], laneCount)
            }
            laneEnds.clear()
            groupStart = index
        }
        groupMaxEnd = if (index == groupStart) {
            meeting.endPeriod
        } else {
            maxOf(groupMaxEnd, meeting.endPeriod)
        }
        val freeLane = laneEnds.indexOfFirst { end -> end < meeting.startPeriod }
        if (freeLane >= 0) {
            laneEnds[freeLane] = meeting.endPeriod
            lanes[index] = freeLane
        } else {
            laneEnds += meeting.endPeriod
            lanes[index] = laneEnds.lastIndex
        }
    }
    val laneCount = laneEnds.size.coerceAtLeast(1)
    for (member in groupStart until meetings.size) {
        result[member] = DayLane(lanes[member], laneCount)
    }
    return result
}

@Composable
private fun ColumnScope.TimetableCardRegion(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun TimetableCardText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    maxLines: Int,
    testTag: String,
    fontWeight: FontWeight? = null,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        letterSpacing = 0.sp,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    )
}

private fun periodLabel(meeting: TimetableMeeting): String =
    if (meeting.startPeriod == meeting.endPeriod) {
        "第${meeting.startPeriod}节"
    } else {
        "第${meeting.startPeriod}–${meeting.endPeriod}节"
    }

private fun weekdayLabel(iso: Int): String = when (iso) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    7 -> "周日"
    else -> "未知"
}

private fun connectionLabel(connection: TimetableConnection): String = when (connection) {
    TimetableConnection.LOADING -> "读取账号中"
    TimetableConnection.NOT_CONFIGURED -> "未设置账号"
    TimetableConnection.BLOCKED_BY_CLEANUP -> "清理中"
    TimetableConnection.IDLE -> "未连接"
    TimetableConnection.CONNECTING -> "连接中"
    TimetableConnection.CONNECTED -> "已连接"
    TimetableConnection.INTERACTION_REQUIRED -> "需要登录"
    TimetableConnection.AUTH_FAILED -> "登录失败"
    TimetableConnection.NETWORK_UNAVAILABLE -> "网络不可用"
    TimetableConnection.PROTOCOL_ERROR -> "服务异常"
    TimetableConnection.SESSION_EXPIRED -> "登录失效"
    TimetableConnection.DEGRADED_CACHE -> "本机缓存"
}

private fun formatFetchedAt(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(TIMETABLE_ZONE)
        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
