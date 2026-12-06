package com.upcpocket.app.ui.classroom

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.upcpocket.app.data.classroom.AllFreeClassroomPreferredCampus
import com.upcpocket.app.data.classroom.BuildingRoomGroup
import com.upcpocket.app.data.classroom.CLASSROOM_ALL_PERIODS
import com.upcpocket.app.data.classroom.ClassroomPeriodGroup
import com.upcpocket.app.data.classroom.FreeClassroomCampus
import com.upcpocket.app.data.classroom.FreeClassroomCampusStore
import com.upcpocket.app.data.classroom.FreeClassroomDaySchedule
import com.upcpocket.app.data.classroom.FreeClassroomDetailRepository
import com.upcpocket.app.data.classroom.FreeClassroomPreferredCampus
import com.upcpocket.app.data.classroom.FreeClassroomQuery
import com.upcpocket.app.data.classroom.FreeClassroomRepository
import com.upcpocket.app.data.classroom.FreeClassroomResult
import com.upcpocket.app.data.classroom.FreeClassroomRoom
import com.upcpocket.app.data.classroom.GroupSelectionState
import com.upcpocket.app.data.classroom.NoOpFreeClassroomCampusStore
import com.upcpocket.app.data.classroom.PublicFreeClassroomRepository
import com.upcpocket.app.data.classroom.ZhuoyueWingFilter
import com.upcpocket.app.data.classroom.applyPeriodDrag
import com.upcpocket.app.data.classroom.displayGroups
import com.upcpocket.app.data.classroom.filterZhuoyueWing
import com.upcpocket.app.data.classroom.formatPeriods
import com.upcpocket.app.data.classroom.groupSelectionState
import com.upcpocket.app.data.classroom.matches
import kotlin.math.abs
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassDatePicker as DatePicker
import com.upcpocket.app.ui.components.GlassDatePickerDialog as DatePickerDialog
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.GlassSurface as Surface
import com.upcpocket.app.ui.components.RatioRingBadge
import com.upcpocket.app.ui.components.RatioSegment
import com.upcpocket.app.ui.components.SegmentedRatioBar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException

/** Native, read-only room availability. No WebView, reservation action or background polling. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FreeClassroomScreen(
    onBack: () -> Unit,
    repository: FreeClassroomRepository? = null,
    campusStore: FreeClassroomCampusStore = NoOpFreeClassroomCampusStore,
    preferredCampus: FreeClassroomPreferredCampus = AllFreeClassroomPreferredCampus,
    detailRepository: FreeClassroomDetailRepository? = null,
) {
    val actualRepository = remember(repository) { repository ?: PublicFreeClassroomRepository() }
    val actualDetailRepository = remember(actualRepository, detailRepository) {
        detailRepository ?: (actualRepository as? FreeClassroomDetailRepository)
    }
    val factory = remember(actualRepository, campusStore, preferredCampus) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                FreeClassroomViewModel(actualRepository, campusStore, preferredCampus) as T
        }
    }
    val model: FreeClassroomViewModel = viewModel(factory = factory)

    var onlyAvailable by rememberSaveable { mutableStateOf(false) }
    var wingFilter by rememberSaveable(model.campus) { mutableStateOf(ZhuoyueWingFilter.ALL) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var detail by remember(model.campus) { mutableStateOf<RoomDetail?>(null) }

    val currentQuery = model.currentQuery()
    // 只展示完整查询键相同的结果；条件改变时旧房间不能冒充当前结果。
    val queryResult = model.result?.takeIf { it.matches(currentQuery) }
    val displayResult = queryResult?.filterZhuoyueWing(wingFilter)
    val directory = model.directory
    val directoryRooms = remember(model.periods, directory, model.campus, model.building, wingFilter) {
        if (model.periods.isNotEmpty()) {
            emptyList()
        } else {
            directory?.rooms.orEmpty()
                .filter { model.building == "全部" || it.building == model.building }
                .filter { model.campus != FreeClassroomCampus.GUZHENKOU || wingFilter.matches(it) }
        }
    }
    val activeDetail = detail?.let { selected ->
        if (selected.query != null) {
            selected.takeIf { currentQuery != null && it.query == currentQuery }
                ?.let { valid ->
                    displayResult?.rooms
                        ?.firstOrNull { room -> room.code == valid.room.code && (!onlyAvailable || room.available) }
                        ?.let { latestRoom -> valid.copy(room = latestRoom) }
                }
        } else {
            selected.takeIf { model.periods.isEmpty() && it.date == model.date }
                ?.let { valid ->
                    directoryRooms.firstOrNull { it.code == valid.room.code }
                        ?.let { latestRoom -> valid.copy(room = latestRoom) }
                }
        }
    }

    LaunchedEffect(activeDetail, detail) {
        if (detail != null && activeDetail == null) detail = null
    }

    CampusRetainedWindow(if (showDatePicker) Unit else null) { _, visible ->
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = model.date
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
        )
        DatePickerDialog(
            visible = visible,
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                com.upcpocket.app.ui.components.CampusTextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            model.chooseDate(
                                Instant.ofEpochMilli(millis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate(),
                            )
                            showDatePicker = false
                        }
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                com.upcpocket.app.ui.components.CampusTextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = pickerState, showModeToggle = false)
        }
    }

    key(model.campus, model.date, currentQuery) {
        CampusRetainedWindow(activeDetail) { selected, visible ->
            RoomDetailDialog(
                visible = visible,
                detail = selected,
                detailRepository = actualDetailRepository,
                onDismiss = { detail = null },
            )
        }
    }

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = { Text("空闲教室") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .testTag("classroom_list"),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "filter", contentType = "filter") {
                ClassroomFilterPanel(
                    model = model,
                    wingFilter = wingFilter,
                    onWingFilterChange = { wingFilter = it },
                    onOpenDate = { showDatePicker = true },
                )
            }

            if (currentQuery != null || directory?.rooms.isNullOrEmpty() ||
                model.loading || model.restoringCampus || model.error != null
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "query-actions", contentType = "status") {
                    ClassroomQueryActions(
                        model = model,
                        hasCurrentResult = queryResult != null,
                        onQuery = { model.search() },
                    )
                }
            }

            if (displayResult != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "summary", contentType = "summary") {
                    ResultSummaryCard(
                        result = displayResult,
                        onlyAvailable = onlyAvailable,
                        onOnlyAvailableChange = { onlyAvailable = it },
                        loading = model.loading,
                        error = model.error != null,
                    )
                }
                if (displayResult.rooms.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty-directory", contentType = "notice") {
                        NoticeCard(
                            if (queryResult.rooms.isNotEmpty() && wingFilter != ZhuoyueWingFilter.ALL) {
                                "没有符合分类的教室。"
                            } else {
                                "学校未返回教室目录，无法判断空闲情况。"
                            },
                        )
                    }
                } else {
                    val groups = displayResult.displayGroups(onlyAvailable)
                    val freeCount = displayResult.rooms.count { it.available }
                    if (freeCount == 0 && !onlyAvailable) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "all-occupied", contentType = "notice") {
                            NoticeCard("所选节次无空闲，以下房间均为占用。")
                        }
                    }
                    if (groups.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "no-free", contentType = "notice") {
                            Text(
                                "没有空闲教室。关闭“仅看空闲”查看占用。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    groups.forEach { group ->
                        item(
                            span = { GridItemSpan(maxLineSpan) },
                            key = "building-${group.building}",
                            contentType = "building",
                        ) {
                            BuildingHeader(group)
                        }
                        items(
                            items = group.rooms,
                            key = { room -> room.code },
                            contentType = { "room" },
                        ) { room ->
                            RoomCell(
                                room = room,
                                onClick = {
                                    detail = RoomDetail(room, displayResult.query.date, displayResult.query)
                                },
                            )
                        }
                    }
                }
            } else if (!model.loading && !model.restoringCampus && model.periods.isEmpty()) {
                if (directoryRooms.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "directory-notice", contentType = "notice") {
                        NoticeCard("未选节次 · 共 ${directoryRooms.size} 间教室，点按可查看当日全天课表。")
                    }
                    val directoryGroups = directoryRooms.groupBy { it.building }
                    directoryGroups.forEach { (buildingName, rooms) ->
                        item(
                            span = { GridItemSpan(maxLineSpan) },
                            key = "dir-building-$buildingName",
                            contentType = "building",
                        ) {
                            DirectoryBuildingHeader(buildingName, rooms.size)
                        }
                        items(
                            items = rooms,
                            key = { room -> "dir-${room.code}" },
                            contentType = { "directory_room" },
                        ) { room ->
                            DirectoryRoomCell(
                                room = room,
                                onClick = {
                                    detail = RoomDetail(room, model.date, query = null)
                                },
                            )
                        }
                    }
                } else if (!directory?.rooms.isNullOrEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "prompt", contentType = "notice") {
                        NoticeCard("没有符合筛选的教室。")
                    }
                }
            } else if (!model.loading && !model.restoringCampus && model.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "prompt", contentType = "notice") {
                    Text(
                        when {
                            model.result != null -> "条件已更改，请查询。"
                            else -> "等待查询。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class RoomDetail(
    val room: FreeClassroomRoom,
    val date: LocalDate,
    val query: FreeClassroomQuery?,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassroomFilterPanel(
    model: FreeClassroomViewModel,
    wingFilter: ZhuoyueWingFilter,
    onWingFilterChange: (ZhuoyueWingFilter) -> Unit,
    onOpenDate: () -> Unit,
) {
    val filtersEnabled = !model.restoringCampus
    val dateLabel = remember(model.date) {
        model.date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA))
    }
    var dragPreviewRange by remember { mutableStateOf<Set<Int>?>(null) }
    val shownPeriods = dragPreviewRange ?: model.periods

    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FreeClassroomCampus.entries.forEach { campus ->
                    com.upcpocket.app.ui.components.CampusFilterChip(
                        selected = model.campus == campus,
                        onClick = { model.chooseCampus(campus) },
                        enabled = filtersEnabled,
                        label = { Text(campus.label) },
                        modifier = Modifier.heightIn(min = 44.dp),
                    )
                }
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 320.dp || LocalDensity.current.fontScale >= 1.4f
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        com.upcpocket.app.ui.components.CampusOutlinedButton(
                            onClick = onOpenDate,
                            enabled = filtersEnabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("classroom_date"),
                        ) {
                            Text(dateLabel)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(
                                onClick = { model.moveDate(-1) },
                                enabled = filtersEnabled,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "前一天")
                            }
                            IconButton(
                                onClick = { model.moveDate(1) },
                                enabled = filtersEnabled,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "后一天")
                            }
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        com.upcpocket.app.ui.components.CampusOutlinedButton(
                            onClick = onOpenDate,
                            enabled = filtersEnabled,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("classroom_date"),
                        ) {
                            Text(dateLabel, maxLines = 1, softWrap = false)
                        }
                        IconButton(
                            onClick = { model.moveDate(-1) },
                            enabled = filtersEnabled,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "前一天")
                        }
                        IconButton(
                            onClick = { model.moveDate(1) },
                            enabled = filtersEnabled,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "后一天")
                        }
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("classroom_building_row"),
            ) {
                items(
                    items = model.availableBuildings,
                    key = { it },
                    contentType = { "building_chip" },
                ) { option ->
                    com.upcpocket.app.ui.components.CampusFilterChip(
                        selected = model.building == option,
                        onClick = { model.selectBuildingInline(option) },
                        enabled = filtersEnabled,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("classroom_building_$option"),
                        label = {
                            Text(
                                if (option == "全部") "全部教学楼" else option,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            if (model.campus == FreeClassroomCampus.GUZHENKOU &&
                (model.building == "全部" || model.building == "卓越教学楼")
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ZhuoyueWingFilter.entries.forEach { filter ->
                        com.upcpocket.app.ui.components.CampusFilterChip(
                            selected = wingFilter == filter,
                            onClick = { onWingFilterChange(filter) },
                            enabled = filtersEnabled,
                            label = { Text(filter.label) },
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("classroom_wing_${filter.name}"),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            if (shownPeriods.isEmpty()) {
                                "节次 · 未选择"
                            } else {
                                "节次 · 第 ${formatPeriods(shownPeriods)} 节"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (shownPeriods.isEmpty()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            "点按或左右划选 · 再次划选可取消",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        )
                    }
                    if (model.periods.isNotEmpty()) {
                        com.upcpocket.app.ui.components.CampusTextButton(
                            onClick = { model.clearPeriodsInline() },
                            enabled = filtersEnabled,
                            modifier = Modifier.testTag("classroom_clear_periods"),
                        ) {
                            Text("清空")
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ClassroomPeriodGroup.entries.forEach { group ->
                        val state = groupSelectionState(shownPeriods, group)
                        com.upcpocket.app.ui.components.CampusFilterChip(
                            selected = state == GroupSelectionState.ALL,
                            onClick = { model.choosePreset(group) },
                            enabled = filtersEnabled,
                            modifier = Modifier.heightIn(min = 40.dp),
                            label = {
                                Text("${group.label} ${group.rangeLabel}", style = MaterialTheme.typography.labelMedium)
                            },
                            leadingIcon = if (state == GroupSelectionState.PARTIAL) {
                                {
                                    Icon(
                                        Icons.Filled.Remove,
                                        contentDescription = "部分选中",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }

                ClassroomPeriodGrid(
                    selectedPeriods = shownPeriods,
                    committedPeriods = model.periods,
                    dragging = dragPreviewRange != null,
                    enabled = filtersEnabled,
                    onTogglePeriod = { model.togglePeriodInline(it) },
                    onPreviewRange = { dragPreviewRange = it },
                    onCommitDrag = { base, anchor, end ->
                        dragPreviewRange = null
                        model.commitPeriodDragInline(base, anchor, end)
                    },
                )
            }
        }
    }
}

private const val PERIOD_HOLD_ACTIVATE_MS = 180L

@Composable
private fun ClassroomPeriodGrid(
    selectedPeriods: Set<Int>,
    committedPeriods: Set<Int>,
    dragging: Boolean,
    enabled: Boolean,
    onTogglePeriod: (Int) -> Unit,
    onPreviewRange: (Set<Int>?) -> Unit,
    onCommitDrag: (Set<Int>, Int, Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val horizontalSlopPx = remember(density) { with(density) { 8.dp.toPx() } }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentCommitted by rememberUpdatedState(committedPeriods)
    val currentOnToggle by rememberUpdatedState(onTogglePeriod)
    val currentOnPreview by rememberUpdatedState(onPreviewRange)
    val currentOnCommit by rememberUpdatedState(onCommitDrag)
    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val childCoords = remember { mutableStateMapOf<Int, LayoutCoordinates>() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("classroom_period_grid")
            .onGloballyPositioned { containerCoords = it }
            .pointerInput(horizontalSlopPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    val parent = containerCoords ?: return@awaitEachGesture
                    if (!parent.isAttached) return@awaitEachGesture
                    val cellBounds = buildMap {
                        childCoords.forEach { (period, coords) ->
                            if (coords.isAttached) {
                                put(period, parent.localBoundingBoxOf(coords, clipBounds = false))
                            }
                        }
                    }
                    val anchor = findPeriodAt(cellBounds, down.position) ?: return@awaitEachGesture
                    val basePeriods = currentCommitted
                    val verticalSlopPx = viewConfiguration.touchSlop

                    // 横向滑动 8dp 立即进入划选（零等待），短按 180ms 也可跨行拖选，竖向滑则放行滚动。
                    var activatedDrag = false
                    var current = anchor
                    val startPos = down.position
                    val holdDeadline = System.nanoTime() + PERIOD_HOLD_ACTIVATE_MS * 1_000_000L

                    while (!activatedDrag) {
                        val remainingMs = ((holdDeadline - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
                        val event = try {
                            withTimeout(remainingMs) { awaitPointerEvent() }
                        } catch (_: PointerEventTimeoutCancellationException) {
                            activatedDrag = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        if (!change.pressed) {
                            if (!change.isConsumed) {
                                change.consume()
                                currentOnToggle(anchor)
                            }
                            return@awaitEachGesture
                        }
                        if (change.isConsumed) return@awaitEachGesture

                        val dx = abs(change.position.x - startPos.x)
                        val dy = abs(change.position.y - startPos.y)
                        when {
                            dx >= horizontalSlopPx && dx >= dy -> {
                                change.consume()
                                current = findPeriodOrNearest(cellBounds, change.position) ?: anchor
                                activatedDrag = true
                            }
                            dy > verticalSlopPx && dy > dx -> {
                                // 让位给外层列表上下滚动。
                                return@awaitEachGesture
                            }
                        }
                    }

                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnPreview(applyPeriodDrag(basePeriods, anchor, current))
                    try {
                        val completed = drag(down.id) { change ->
                            change.consume()
                            val hit = findPeriodOrNearest(cellBounds, change.position)
                            if (hit != null && hit != current) {
                                current = hit
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnPreview(applyPeriodDrag(basePeriods, anchor, current))
                            }
                        }
                        if (completed) {
                            currentOnCommit(basePeriods, anchor, current)
                        } else {
                            currentOnPreview(null)
                        }
                    } catch (cancelled: CancellationException) {
                        currentOnPreview(null)
                        throw cancelled
                    }
                }
            },
    ) {
        val columns = if (maxWidth < 300.dp || LocalDensity.current.fontScale >= 1.4f) 5 else 7
        val rows = remember(columns) { CLASSROOM_ALL_PERIODS.chunked(columns) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            rows.forEach { rowPeriods ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowPeriods.forEach { period ->
                        val isSelected = period in selectedPeriods
                        PeriodGridCell(
                            period = period,
                            isSelected = isSelected,
                            dragging = dragging && isSelected,
                            enabled = enabled,
                            onToggle = { onTogglePeriod(period) },
                            modifier = Modifier
                                .weight(1f)
                                .onGloballyPositioned { coords ->
                                    childCoords[period] = coords
                                },
                        )
                    }
                    repeat(columns - rowPeriods.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodGridCell(
    period: Int,
    isSelected: Boolean,
    dragging: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        dragging -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .testTag("classroom_period_$period")
            .semantics(mergeDescendants = true) {
                contentDescription = "第 $period 节"
                role = Role.Checkbox
                selected = isSelected
                onClick(label = if (isSelected) "取消第 $period 节" else "选择第 $period 节") {
                    if (enabled) {
                        onToggle()
                        true
                    } else {
                        false
                    }
                }
            },
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(if (dragging) 1.5.dp else 0.8.dp, borderColor),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = period.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }
    }
}

internal fun findPeriodAt(bounds: Map<Int, Rect>, position: Offset): Int? =
    bounds.entries.firstOrNull { (_, rect) -> rect.contains(position) }?.key

internal fun findPeriodOrNearest(bounds: Map<Int, Rect>, position: Offset): Int? {
    findPeriodAt(bounds, position)?.let { return it }
    if (bounds.isEmpty()) return null
    return bounds.entries.minByOrNull { (_, rect) ->
        val dx = when {
            position.x < rect.left -> rect.left - position.x
            position.x > rect.right -> position.x - rect.right
            else -> 0f
        }
        val dy = when {
            position.y < rect.top -> rect.top - position.y
            position.y > rect.bottom -> position.y - rect.bottom
            else -> 0f
        }
        dx * dx + dy * dy
    }?.key
}

@Composable
private fun ClassroomQueryActions(
    model: FreeClassroomViewModel,
    hasCurrentResult: Boolean,
    onQuery: () -> Unit,
) {
    val browsingDirectory = model.periods.isEmpty()
    val status = when {
        model.restoringCampus -> "正在恢复校区"
        model.loading && hasCurrentResult -> "更新中 · 上次结果仍可查看"
        model.loading && browsingDirectory -> "正在加载教室目录"
        model.loading -> "正在查询"
        model.error != null && hasCurrentResult -> "更新失败 · 已保留上次结果"
        model.error != null && browsingDirectory -> "教室目录加载失败"
        model.error != null -> "查询失败"
        hasCurrentResult -> "结果已就绪"
        browsingDirectory && model.directory != null -> "学校未返回教室目录"
        browsingDirectory -> "教室目录尚未加载"
        model.result != null -> "条件已更改，请查询"
        else -> "正在准备查询"
    }
    GlassCard(
        Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(status, style = MaterialTheme.typography.bodyMedium)
            model.error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onQuery,
                enabled = !model.restoringCampus && !model.loading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        model.loading && browsingDirectory -> "加载中…"
                        model.loading -> "查询中…"
                        model.error != null -> "重试"
                        browsingDirectory -> "加载教室目录"
                        hasCurrentResult -> "刷新"
                        else -> "查询"
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultSummaryCard(
    result: FreeClassroomResult,
    onlyAvailable: Boolean,
    onOnlyAvailableChange: (Boolean) -> Unit,
    loading: Boolean,
    error: Boolean,
) {
    val freeCount = result.rooms.count { it.available }
    val total = result.rooms.size
    val status = when {
        loading -> "更新中 · 保留上次结果"
        error -> "更新失败 · 保留上次结果"
        else -> "已更新"
    }
    val statusColor = if (error) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val time = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss", Locale.CHINA)
        .withZone(java.time.ZoneId.of("Asia/Shanghai"))
        .format(result.fetchedAt)

    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val freeRatio = if (total > 0) freeCount.toFloat() / total.toFloat() else 0f
                val pct = (freeRatio * 100f).toInt().coerceIn(0, 100)
                RatioRingBadge(
                    fraction = freeRatio,
                    centerText = "$pct%",
                    size = 48.dp,
                    strokeWidth = 5.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "空闲 $freeCount",
                            "共 $total 间",
                        ).forEach { metric ->
                            Text(
                                metric,
                                modifier = Modifier.padding(end = 8.dp),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Text(
                        "读取于 $time · $status",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
                Row(
                    Modifier
                        .toggleable(
                            value = onlyAvailable,
                            enabled = total > 0,
                            role = Role.Switch,
                            onValueChange = onOnlyAvailableChange,
                        )
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("仅看空闲", style = MaterialTheme.typography.labelMedium)
                    com.upcpocket.app.ui.components.CampusSwitch(
                        checked = onlyAvailable,
                        onCheckedChange = null,
                        enabled = total > 0,
                    )
                }
            }
            if (total > 0) {
                val occupied = (total - freeCount).coerceAtLeast(0)
                SegmentedRatioBar(
                    segments = listOf(
                        RatioSegment(
                            label = "空闲",
                            value = freeCount.toFloat(),
                            color = MaterialTheme.colorScheme.primary,
                            valueText = "$freeCount 间",
                        ),
                        RatioSegment(
                            label = "占用",
                            value = occupied.toFloat(),
                            color = MaterialTheme.colorScheme.outlineVariant,
                            valueText = "$occupied 间",
                        ),
                    ),
                    barHeight = 6.dp,
                )
            }
        }
    }
}

@Composable
private fun BuildingHeader(group: BuildingRoomGroup) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                group.building,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "空闲 ${group.freeCount} / 共 ${group.totalCount}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SegmentedRatioBar(
            segments = listOf(
                RatioSegment("空闲", group.freeCount.toFloat(), MaterialTheme.colorScheme.primary),
                RatioSegment(
                    "占用",
                    (group.totalCount - group.freeCount).coerceAtLeast(0).toFloat(),
                    MaterialTheme.colorScheme.surfaceVariant,
                ),
            ),
            showLegend = false,
            barHeight = 4.dp,
        )
    }
}

@Composable
private fun RoomCell(
    room: FreeClassroomRoom,
    onClick: () -> Unit,
) {
    val colors = roomColors(room.available)
    val status = if (room.available) "空闲" else "占用"
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${room.name}，${room.building}，$status"
                role = Role.Button
            },
        shape = RoundedCornerShape(12.dp),
        color = colors.container,
        contentColor = colors.content,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
    ) {
        Column(
            Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                room.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                status,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.status,
            )
        }
    }
}

@Composable
private fun DirectoryBuildingHeader(building: String, totalCount: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            building,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            "共 $totalCount 间",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DirectoryRoomCell(
    room: FreeClassroomRoom,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${room.name}，${room.building}，查看课表"
                role = Role.Button
            },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                room.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "查看课表",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NoticeCard(text: String) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(
            text,
            Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun roomColors(available: Boolean): RoomColors {
    val dark = isSystemInDarkTheme()
    return if (available) {
        if (dark) {
            RoomColors(Color(0xFF203B2D), Color(0xFFE2F2E4), Color(0xFFB2D8B9))
        } else {
            RoomColors(Color(0xFFE8F3EA), Color(0xFF1D2B20), Color(0xFF356B41))
        }
    } else {
        if (dark) {
            RoomColors(Color(0xFF303236), Color(0xFFE5E1E6), Color(0xFFCBC7CC))
        } else {
            RoomColors(Color(0xFFF0EFF1), Color(0xFF242326), Color(0xFF625F63))
        }
    }
}

private data class RoomColors(val container: Color, val content: Color, val status: Color)

private data class ScheduleSlotColors(val container: Color, val content: Color, val border: Color)

@Composable
private fun scheduleSlotColors(occupied: Boolean): ScheduleSlotColors {
    val dark = isSystemInDarkTheme()
    return if (!occupied) {
        if (dark) {
            ScheduleSlotColors(Color(0xFF184C2C), Color(0xFFB9F6CA), Color(0xFF4CAF6A))
        } else {
            ScheduleSlotColors(Color(0xFFD3F1DB), Color(0xFF125927), Color(0xFF2E8B47))
        }
    } else {
        if (dark) {
            ScheduleSlotColors(Color(0xFF5E2020), Color(0xFFFFDAD6), Color(0xFFE57373))
        } else {
            ScheduleSlotColors(Color(0xFFFDE0DF), Color(0xFFB3261E), Color(0xFFD96560))
        }
    }
}

private sealed interface RoomScheduleLoadState {
    data object Loading : RoomScheduleLoadState
    data class Loaded(val schedule: FreeClassroomDaySchedule) : RoomScheduleLoadState
    data object Failed : RoomScheduleLoadState
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomDetailDialog(
    visible: Boolean,
    detail: RoomDetail,
    detailRepository: FreeClassroomDetailRepository?,
    onDismiss: () -> Unit,
) {
    val room = detail.room
    val colors = roomColors(room.available)
    var retryTick by remember(room.code, detail.date) { mutableIntStateOf(0) }
    var scheduleState by remember(room.code, detail.date, detailRepository) {
        mutableStateOf<RoomScheduleLoadState?>(if (detailRepository != null) RoomScheduleLoadState.Loading else null)
    }

    LaunchedEffect(room.code, detail.date, detailRepository, retryTick) {
        val repo = detailRepository ?: return@LaunchedEffect
        scheduleState = RoomScheduleLoadState.Loading
        scheduleState = try {
            RoomScheduleLoadState.Loaded(repo.queryDetail(room.code, detail.date))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RoomScheduleLoadState.Failed
        }
    }

    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text(room.name) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("教学楼 ${room.building}")
                    Text("校区 ${room.campus}")
                    Text(room.capacity?.let { "$it 人" } ?: "容量未知")
                    Text("日期 ${detail.date}")
                    val activeQuery = detail.query
                    if (activeQuery != null) {
                        Text("当前查询：第 ${formatPeriods(activeQuery.periods)} 节")
                    } else {
                        Text("未选节次 · 可直接查看当日全天课表", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (detail.query != null) {
                    Surface(
                        color = colors.container,
                        contentColor = colors.content,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            if (room.available) "空闲" else "占用",
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp).testTag("classroom_detail_status"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                when (val loaded = scheduleState) {
                    null -> Unit
                    RoomScheduleLoadState.Loading -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "当日全天节次",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                "正在加载当日排课…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    RoomScheduleLoadState.Failed -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "当日全天节次暂不可用，请稍后重试。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("classroom_detail_schedule_error"),
                            )
                            com.upcpocket.app.ui.components.CampusTextButton(
                                onClick = { retryTick++ },
                                modifier = Modifier.testTag("classroom_detail_schedule_retry"),
                            ) {
                                Text("重试")
                            }
                        }
                    }
                    is RoomScheduleLoadState.Loaded -> {
                        val schedule = loaded.schedule
                        val freeSlotColors = scheduleSlotColors(occupied = false)
                        val busySlotColors = scheduleSlotColors(occupied = true)
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("classroom_detail_schedule"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                buildString {
                                    append("当日全天节次")
                                    schedule.weekLabel?.let { append(" · $it") }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ScheduleLegendItem(freeSlotColors.container, freeSlotColors.border, "空闲")
                                ScheduleLegendItem(busySlotColors.container, busySlotColors.border, "有课/占用")
                                if (detail.query != null) {
                                    ScheduleLegendItem(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.primary,
                                        "当前查询",
                                        thickBorder = true,
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                schedule.slots.forEach { slot ->
                                    val slotColors = if (slot.occupied) busySlotColors else freeSlotColors
                                    val inQuery = detail.query?.periods?.contains(slot.period) == true
                                    Surface(
                                        color = slotColors.container,
                                        contentColor = slotColors.content,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(
                                            width = if (inQuery) 2.dp else 1.dp,
                                            color = if (inQuery) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                slotColors.border
                                            },
                                        ),
                                        modifier = Modifier
                                            .size(width = 40.dp, height = 42.dp)
                                            .semantics(mergeDescendants = true) {
                                                contentDescription = "第 ${slot.period} 节 ${if (slot.occupied) "有课" else "空闲"}"
                                            },
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                slot.period.toString(),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                if (slot.occupied) "课" else "空",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                            if (schedule.courses.isEmpty()) {
                                Text(
                                    "当日 1–13 节暂无排课。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    schedule.courses.forEach { course ->
                                        Text(
                                            "第 ${formatPeriods(course.periods.toSet())} 节 · ${course.name}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun ScheduleLegendItem(
    fill: Color,
    border: Color,
    label: String,
    thickBorder: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(fill, RoundedCornerShape(3.dp))
                .border(if (thickBorder) 2.dp else 1.dp, border, RoundedCornerShape(3.dp)),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
