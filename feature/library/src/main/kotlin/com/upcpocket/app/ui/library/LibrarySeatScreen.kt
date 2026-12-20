package com.upcpocket.app.ui.library

import com.upcpocket.app.data.upc.LibraryLinks
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import com.upcpocket.app.ui.components.GlassDropdownMenu as DropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.ui.components.GlassModalBottomSheet as ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import com.upcpocket.app.ui.components.GlassSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.upcpocket.app.ui.components.GlassSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.upcpocket.app.ui.components.GlassTimePicker as TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.upcpocket.app.account.api.blocksPersonalSessions
import com.upcpocket.app.ui.components.CampusRetainedWindow
import com.upcpocket.app.data.library.LIBSEAT_NOW_START_IDS
import com.upcpocket.app.data.library.LibraryBuilding
import com.upcpocket.app.data.library.LibraryCaptchaRequiredException
import com.upcpocket.app.data.library.LibraryFilters
import com.upcpocket.app.data.library.LibraryFloor
import com.upcpocket.app.data.library.LibraryHiddenSeat
import com.upcpocket.app.data.library.LibraryReservation
import com.upcpocket.app.data.library.LibraryReservationAttempt
import com.upcpocket.app.data.library.LibraryReservationContextStaleException
import com.upcpocket.app.data.library.LibraryReservationDuplicateException
import com.upcpocket.app.data.library.LibraryReservationMatch
import com.upcpocket.app.data.library.LibraryReservationPreflightFailedException
import com.upcpocket.app.data.library.LibraryRoom
import com.upcpocket.app.data.library.LibrarySeat
import com.upcpocket.app.data.library.LibrarySeatException
import com.upcpocket.app.data.library.LibrarySeatLayout
import com.upcpocket.app.data.library.LibrarySeatOps
import com.upcpocket.app.data.library.LibrarySeatRepository
import com.upcpocket.app.data.library.LibrarySeatRepositoryOps
import com.upcpocket.app.data.library.LibrarySessionExpiredException
import com.upcpocket.app.data.library.LibraryTimeOption
import com.upcpocket.app.data.library.LibraryTimeSearchResult
import com.upcpocket.app.data.prefs.LibraryHiddenSeatsStore
import com.upcpocket.app.library.LibraryAccountAuthFailure
import com.upcpocket.app.library.LibraryAccountLoginResult
import com.upcpocket.app.library.LibraryService
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.glassPane
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.horizontalScrollEdgeFade
import com.upcpocket.app.ui.components.tabularNums
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.math.max
import kotlin.math.roundToInt
import com.upcpocket.app.ui.components.GlassRadioButton as RadioButton

/** 原生座位预约：登录走官方网页，查询、选座、确认、取消都在 App 内完成。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySeatScreen(
    service: LibraryService,
    hiddenSeatsStore: LibraryHiddenSeatsStore,
    onBack: () -> Unit,
    onLogin: () -> Unit,
) {
    val repo = service.repository
    val accountState by service.accountState.collectAsStateWithLifecycle()
    if (accountState.blocksPersonalSessions) {
        LibraryAccountBlocked(accountState, onBack)
        return
    }
    val session by repo.session.collectAsStateWithLifecycle()
    val factory = remember(repo, hiddenSeatsStore) {
        object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LibrarySeatViewModel(
                    repo = repo,
                    hiddenSeatsStore = hiddenSeatsStore,
                    ops = LibrarySeatRepositoryOps(repo),
                    logoutCleanup = {
                        service.sessionStore.clearLibrary()
                        LibrarySeatCookies.clearSeatCookies()
                    },
                ) as T
        }
    }
    val vm: LibrarySeatViewModel = viewModel(factory = factory)
    val state = vm.state
    var restoringSession by remember { mutableStateOf(false) }
    LaunchedEffect(accountState.status, accountState.generation, accountState.cleanupRequired) {
        if (repo.session.value == null && service.rememberLoginEnabled()) {
            restoringSession = true
            try {
                service.restoreSavedLibrarySession()
            } finally {
                restoringSession = false
            }
        }
    }
    LaunchedEffect(session) {
        if (session != null) vm.ensureLoaded()
    }
    LaunchedEffect(state.sessionExpired, state.expiredToken) {
        if (state.sessionExpired) {
            val expiredToken = state.expiredToken ?: return@LaunchedEffect
            if (service.signOutIfCurrent(expiredToken)) {
                vm.resetAfterLogout()
            }
        }
    }

    if (session == null) {
        if (restoringSession) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text("正在恢复登录…")
            }
        } else {
            LibraryLoginGate(service = service, onBack = onBack, onLogin = onLogin)
        }
        return
    }

    var mode by rememberSaveable { mutableStateOf(SeatMode.AREA) }
    val areaListState = rememberLazyListState()
    val reservationListState = rememberLazyListState()

    if (state.room != null) {
        LibrarySeatDetailPage(
            state = state,
            vm = vm,
            onExit = vm::closeRoom,
        )
        return
    }

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Column {
                        Text("图书馆座位")
                        Text(
                            "唐岛湾",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { vm.logout() }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "退出登录")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SeatModeChip("选座", mode == SeatMode.AREA) {
                    if (mode != SeatMode.AREA) {
                        mode = SeatMode.AREA
                        // 从「预约记录」返回时重读日期，重复点已选中项不额外请求。
                        vm.ensureLoaded()
                    }
                }
                SeatModeChip("预约记录", mode == SeatMode.RESERVATIONS) {
                    mode = SeatMode.RESERVATIONS
                    vm.refreshReservations()
                }
            }
            when (mode) {
                SeatMode.AREA -> LibrarySeatAreaContent(
                    state = state,
                    listState = areaListState,
                    onBuilding = vm::selectBuilding,
                    onDate = vm::selectDate,
                    onFloor = vm::selectFloor,
                    onRetry = vm::loadFilters,
                    onRoom = vm::openRoom,
                    onRefresh = vm::loadFilters,
                )
                SeatMode.RESERVATIONS -> LibrarySeatReservationContent(
                    state = state,
                    listState = reservationListState,
                    onRefresh = vm::refreshReservations,
                    onRetry = vm::refreshReservations,
                    onCancel = vm::cancel,
                )
            }
        }
    }
}

private enum class SeatMode { AREA, RESERVATIONS }

@Composable
private fun SeatModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    com.upcpocket.app.ui.components.CampusFilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun LibrarySeatAreaContent(
    state: LibrarySeatViewModel.UiState,
    listState: LazyListState,
    onBuilding: (LibraryBuilding) -> Unit,
    onDate: (String) -> Unit,
    onFloor: (Int?) -> Unit,
    onRetry: () -> Unit,
    onRoom: (LibraryRoom) -> Unit,
    onRefresh: () -> Unit,
) {
    val filters = state.filters
    val visible = state.visibleSeatRooms()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (filters == null) {
            item(contentType = "area_notice") {
                CompactNotice(
                    title = if (state.error == null) "正在读取馆区" else "馆区读取失败",
                    body = state.error ?: if (state.loading) "请稍候。" else "暂时没有拿到馆区/日期。",
                )
                if (!state.loading) {
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry) { Text("重试") }
                }
            }
        } else {
            item(contentType = "area_filters") {
                CompactFilterPanel(
                    state = state,
                    filters = filters,
                    onBuilding = onBuilding,
                    onDate = onDate,
                    onFloor = onFloor,
                )
            }
            item(contentType = "area_summary") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "可预约区域",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    // 加载中或失败时不显示数量，避免把 0 个当成有效空结果。
                    if (!state.loading && state.error == null) {
                        Text(
                            if (state.selectedFloor == null) {
                                "${visible.size} 个"
                            } else {
                                "${visible.size} 个 · ${state.floors.firstOrNull { it.floorNum == state.selectedFloor }?.floorName ?: "${state.selectedFloor} 楼"}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !state.loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新日期与区域")
                    }
                }
            }
            if (state.loading) {
                item(contentType = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            state.error?.let { message ->
                item(contentType = "error") {
                    CompactNotice("暂时无法读取", message)
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry, enabled = !state.loading) { Text("重试") }
                }
            }
            if (!state.loading && state.error == null && visible.isEmpty()) {
                item(contentType = "empty") {
                    CompactNotice(
                        "没有可预约区域",
                        "没有可预约区域，请换日期或楼层。",
                    )
                }
            }
            items(visible, key = { it.roomId }, contentType = { "seat_room" }) { room ->
                SeatRoomRow(room = room, onClick = { onRoom(room) })
            }
        }
    }
}

@Composable
internal fun CompactFilterPanel(
    state: LibrarySeatViewModel.UiState,
    filters: LibraryFilters,
    onBuilding: (LibraryBuilding) -> Unit,
    onDate: (String) -> Unit,
    onFloor: (Int?) -> Unit,
) {
    com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        Text("馆区", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val buildingScroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(buildingScroll)
                .horizontalScroll(buildingScroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            filters.buildings.forEach { building ->
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = state.building?.id == building.id,
                    onClick = { onBuilding(building) },
                    enabled = !state.loading,
                    label = { Text(building.name) },
                )
            }
        }
        Text("日期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val dateScroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(dateScroll)
                .horizontalScroll(dateScroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            filters.dates.forEach { date ->
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = state.date == date,
                    onClick = { onDate(date) },
                    enabled = !state.loading,
                    label = { Text(shortDate(date)) },
                )
            }
        }
        if (state.floors.isNotEmpty()) {
            val floorScroll = rememberScrollState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScrollEdgeFade(floorScroll)
                    .horizontalScroll(floorScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("楼层", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = state.selectedFloor == null,
                    onClick = { onFloor(null) },
                    label = { Text("全部") },
                )
                state.floors.forEach { floor ->
                    com.upcpocket.app.ui.components.CampusFilterChip(
                        selected = state.selectedFloor == floor.floorNum,
                        onClick = { onFloor(floor.floorNum) },
                        label = { Text(floor.floorName.ifBlank { "${floor.floorNum} 楼" }) },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun LibrarySeatReservationContent(
    state: LibrarySeatViewModel.UiState,
    listState: LazyListState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onCancel: (LibraryReservation) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(contentType = "reservation_summary") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("我的预约", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        state.reservationsUpdatedAt?.let { "更新于 ${clockLabel(it)}" } ?: "尚未读取",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onRefresh, enabled = !state.loading && !state.reservationsBusy) {
                    Text(if (state.reservationsBusy) "刷新中…" else "刷新")
                }
            }
        }
        state.reservationsError?.let { message ->
            item(contentType = "reservation_error") {
                CompactNotice("预约状态读取失败", message)
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry, enabled = !state.loading) { Text("重试") }
            }
        }
        if (state.reservations.isEmpty()) {
            item(contentType = "reservation_empty") {
                CompactNotice(
                    "当前没有预约记录",
                    if (state.reservationsUpdatedAt != null) "当前没有进行中的预约。"
                    else "还没有读取成功，无法判断。",
                )
            }
        } else {
            items(
                state.reservations,
                key = { it.id },
                contentType = { "reservation" },
            ) { reservation ->
                ReservationCard(
                    reservation = reservation,
                    enabled = !state.loading && state.reservationsError == null,
                    pending = reservation.id in state.pendingCancelIds,
                    onCancel = { onCancel(reservation) },
                )
            }
        }
        item(contentType = "reservation_note") {
            Text(
                "取消后以学校记录为准。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SeatRoomRow(room: LibraryRoom, onClick: () -> Unit) {
    val full = room.freeSeats == 0
    val statusText = when {
        room.freeSeats == null -> "待查"
        room.freeSeats == 0 -> "已满"
        else -> "余 ${room.freeSeats}"
    }
    com.upcpocket.app.ui.components.GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        room.name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StatusPill(
                        text = statusText,
                        containerColor = if (full) {
                            MaterialTheme.colorScheme.errorContainer
                        } else if (room.freeSeats == null) {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (full) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else if (room.freeSeats == null) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
                Text(
                    listOfNotNull(
                        room.floorLabel,
                        room.totalSeats?.let { "共 $it 座" },
                        room.maxDurationLabel,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                room.occupancy?.let { progress ->
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                        color = if (full) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun LibrarySeatDetailPage(
    state: LibrarySeatViewModel.UiState,
    vm: LibrarySeatViewModel,
    onExit: () -> Unit,
) {
    BackHandler(onBack = onExit)
    val context = LocalContext.current
    val room = state.room
    val seat = state.seat
    val buildingKey = state.building?.id.orEmpty()
    val roomKey = room?.roomId.orEmpty()
    var showSeatMap by rememberSeatPresentationMapState("libseat", buildingKey, roomKey)
    var onlyAvailable by rememberSaveable("libseat", buildingKey, roomKey, "only-available") {
        mutableStateOf(false)
    }
    val mapViewportState = rememberSeatMapViewportState("libseat", buildingKey, roomKey)
    val listSeats = remember(state.layout) {
        sortSeatPresentations(
            state.layout?.seats.orEmpty().filter { it.isSeat },
            nameOf = LibrarySeat::name,
            stableIdOf = LibrarySeat::id,
        )
    }
    val minCellWidthDp = remember(listSeats) {
        seatListMinimumCellWidthDp(listSeats.map(LibrarySeat::name))
    }
    val visibleListSeats = remember(listSeats, onlyAvailable, state.hiddenSeatIds, seat?.id, state.hiddenLoaded) {
        if (onlyAvailable && state.hiddenLoaded) {
            listSeats.filter { item ->
                item.id == seat?.id || (item.selectable && item.id !in state.hiddenSeatIds)
            }
        } else {
            listSeats
        }
    }
    val availableCount = if (state.layout != null && state.hiddenLoaded && !state.hiddenBusy) {
        listSeats.count { it.selectable && it.id !in state.hiddenSeatIds }
    } else null
    val occupiedCount = if (state.layout != null && state.hiddenLoaded && !state.hiddenBusy) {
        listSeats.count {
            it.id !in state.hiddenSeatIds && it.enabled && !it.localOnly &&
                (it.status == "IN_USE" || it.status == "BOOKED" || it.status == "FULL")
        }
    } else null
    val density = LocalDensity.current
    val snackbar = remember { SnackbarHostState() }
    var showHiddenMenu by remember { mutableStateOf(false) }
    var pickingBegin by remember { mutableStateOf(false) }
    var pickingFinish by remember { mutableStateOf(false) }

    // 隐藏后的 Snackbar + 撤销；座位名只作为本机展示快照。
    LaunchedEffect(state.undoHidden) {
        val entry = state.undoHidden ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = "已隐藏座位 ${entry.nameSnapshot}",
            actionLabel = "撤销",
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) vm.undoHide() else vm.clearUndoHide()
    }
    state.hiddenActionError?.let { message ->
        LaunchedEffect(message) {
            snackbar.showSnackbar(message)
            vm.clearHiddenActionError()
        }
    }

    var clockNow by remember { mutableStateOf(vm.currentShanghaiNow()) }
    LaunchedEffect(
        state.date,
        state.start,
        state.end,
        state.startTimes,
        state.endTimes,
        state.seatMode,
    ) {
        clockNow = vm.currentShanghaiNow()
        val refreshDelay = vm.nowSeatRefreshDelayMillis() ?: return@LaunchedEffect
        delay(refreshDelay)
        clockNow = vm.currentShanghaiNow()
    }

    val timeMode = state.seatMode == RoomSeatMode.TIME
    val timeSummary = if (state.timeStart != null && state.timeStop != null) {
        "${state.timeStart.value}–${state.timeStop.value}" +
            (durationText(state.timeStart, state.timeStop)?.let { " · $it" } ?: "")
    } else {
        "选择时段"
    }
    val seatSummary = if (state.start != null && state.end != null) {
        "${state.start.value}–${state.end.value}" +
            (durationText(state.start, state.end)?.let { " · $it" } ?: "")
    } else {
        "选择时间"
    }

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Column {
                        Text(room?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${state.date.orEmpty()} · ${room?.floorLabel.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onExit) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回区域")
                    }
                },
                actions = {
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = { openSeatOfficial(context) }) { Text("学校页面") }
                    Box {
                        IconButton(onClick = { showHiddenMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(
                            expanded = showHiddenMenu,
                            onDismissRequest = { showHiddenMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("隐藏的座位（${state.hiddenEntries.size}）") },
                                onClick = {
                                    showHiddenMenu = false
                                    vm.openHiddenSheet()
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (timeMode) {
                TimeSearchBottomBar(state = state, onConfirm = vm::requestTimeReservation)
            } else {
                val canConfirm = when {
                    seat == null -> false
                    state.start == null || state.end == null ->
                        seat.selectable && state.hiddenLoaded && !state.hiddenBusy &&
                            state.hiddenError == null && seat.id !in state.hiddenSeatIds && !state.loading
                    else -> vm.canConfirmSeatReservation(clockNow)
                }
                val actionLabel = when {
                    seat == null -> "选择座位"
                    state.start == null || state.end == null -> "选择时间"
                    else -> "确认预约"
                }
                SeatSelectionBottomBar(
                    selectedName = seat?.name,
                    summary = seatSummary,
                    canConfirm = canConfirm,
                    onConfirm = {
                        when {
                            seat == null -> Unit
                            state.start == null || state.end == null -> vm.openTimeSheet()
                            else -> vm.requestReservation()
                        }
                    },
                    actionLabel = actionLabel,
                    onHideSelected = seat?.let { s -> { vm.hideSeat(s) } },
                    canHideSelected = seat != null && state.hiddenLoaded && !state.hiddenBusy &&
                        seat.id !in state.hiddenSeatIds,
                )
            }
        },
    ) { padding ->
        if (timeMode) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                LibraryTimeSearchContent(
                    state = state,
                    onMode = vm::setSeatMode,
                    onPickBegin = { pickingBegin = true },
                    onPickFinish = { pickingFinish = true },
                    onSearch = vm::searchByTime,
                    onSelect = vm::selectTimeCandidate,
                    onHide = vm::hideSeat,
                    onRetry = vm::retryTime,
                    onLoadMore = vm::loadMoreTime,
                    onRetryHidden = vm::retryHiddenSeats,
                )
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                val availableWidthDp = (maxWidth - 32.dp).coerceAtLeast(1.dp).value
                val columns = seatListColumnCount(
                    availableWidthDp = availableWidthDp,
                    fontScale = density.fontScale,
                    minimumCellWidthDp = minCellWidthDp,
                )
                val seatRows = remember(visibleListSeats, columns) { visibleListSeats.chunked(columns) }
                val wrapToolbar = availableWidthDp < 300f || density.fontScale >= 1.3f
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "seat_mode_controls", contentType = "seat_mode_controls") {
                        CampusSegmentedTabs(
                            tabs = listOf("按座位选", "按时段找"),
                            selectedIndex = 0,
                            onSelect = { index ->
                                if (index == 1) vm.setSeatMode(RoomSeatMode.TIME)
                            },
                            showSelectedIcon = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    seatModeContent(
                        state = state,
                        vm = vm,
                        seat = seat,
                        room = room,
                        sortedSeats = visibleListSeats,
                        totalSeatCount = listSeats.size,
                        seatRows = seatRows,
                        listColumns = columns,
                        showMap = showSeatMap,
                        onShowMapChange = { showSeatMap = it },
                        onlyAvailable = onlyAvailable,
                        onOnlyAvailableChange = { onlyAvailable = it },
                        wrapToolbar = wrapToolbar,
                        availableCount = availableCount,
                        occupiedCount = occupiedCount,
                        mapScopeKey = "$buildingKey|$roomKey",
                        mapViewportState = mapViewportState,
                        expiredNow = vm.seatTimeExpired(clockNow),
                    )
                    item(key = "seat_mode_notice", contentType = "seat_mode_notice") {
                        state.notice?.let { notice ->
                            Text(notice, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // 起止时间输入：系统风格 TimePicker，明确 HH:mm，不猜半小时规则。
    CampusRetainedWindow(state.timeBegin.orEmpty().takeIf { pickingBegin }) { initial, visible ->
        TimePickDialog(
            visible = visible,
            title = "选择开始",
            initial = initial,
            onDismiss = { pickingBegin = false },
            onConfirm = { text ->
                vm.setTimeBegin(text)
                pickingBegin = false
            },
        )
    }
    CampusRetainedWindow(state.timeFinish.orEmpty().takeIf { pickingFinish }) { initial, visible ->
        TimePickDialog(
            visible = visible,
            title = "选择结束",
            initial = initial,
            onDismiss = { pickingFinish = false },
            onConfirm = { text ->
                vm.setTimeFinish(text)
                pickingFinish = false
            },
        )
    }

    key(buildingKey, roomKey, state.date) {
        CampusRetainedWindow(
            if (state.showTimeDialog && seat != null && !timeMode) state else null,
        ) { snapshot, visible ->
            snapshot.seat?.let { SeatTimeSheet(snapshot, vm, snapshot.room, it, visible) }
        }
    }

    key(buildingKey, roomKey, state.date) {
        CampusRetainedWindow(
            if (state.showConfirm) state else null,
        ) { snapshot, visible ->
            val timeMode = snapshot.seatMode == RoomSeatMode.TIME
            val seat = snapshot.seat
            val room = snapshot.room
            val confirmSeat = if (timeMode) snapshot.timeSelectedSeat else seat
            val confirmStart = if (timeMode) snapshot.timeStart else snapshot.start
            val confirmEnd = if (timeMode) snapshot.timeStop else snapshot.end
            if (confirmSeat != null) {
                com.upcpocket.app.ui.components.CampusAlertDialog(
                    visible = visible,
                    onDismissRequest = vm::dismissConfirm,
                    title = { Text("确认预约") },
                    text = {
                        val expiredLine = if (!timeMode && vm.seatTimeExpired(clockNow)) {
                            "所选时段已过期，请重新选择\n\n"
                        } else {
                            ""
                        }
                        Text(
                            "${room?.name.orEmpty()} · ${confirmSeat.name}\n" +
                                "${snapshot.date.orEmpty()} ${confirmStart?.value.orEmpty()}–${confirmEnd?.value.orEmpty()}" +
                                (durationText(confirmStart, confirmEnd)?.let { " · $it" } ?: "") + "\n\n" +
                                expiredLine +
                                "提交后以学校结果为准。",
                        )
                    },
                    confirmButton = {
                        com.upcpocket.app.ui.components.CampusTextButton(
                            enabled = if (timeMode) {
                                state.hiddenLoaded && !state.hiddenBusy && state.hiddenError == null &&
                                    state.canConfirmTimeReservation()
                            } else vm.canConfirmSeatReservation(clockNow),
                            onClick = {
                                if (visible) {
                                    if (timeMode) vm.confirmTimeReservation() else vm.confirmReservation()
                                }
                            },
                        ) { Text("确认预约") }
                    },
                    dismissButton = { com.upcpocket.app.ui.components.CampusTextButton(onClick = vm::dismissConfirm) { Text("取消") } },
                )
            }
        }

    }
    key(buildingKey, roomKey) {
        CampusRetainedWindow(state.takeIf { it.showHiddenSheet }) { snapshot, visible ->
            HiddenSeatsSheet(state = snapshot, vm = vm, visible = visible)
        }
    }
}

/** 按座位模式的原有内容（时段摘要、图例、视图与筛选工具条、座位列表/布局图）。 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.seatModeContent(
    state: LibrarySeatViewModel.UiState,
    vm: LibrarySeatViewModel,
    seat: LibrarySeat?,
    room: LibraryRoom?,
    sortedSeats: List<LibrarySeat>,
    totalSeatCount: Int,
    seatRows: List<List<LibrarySeat>>,
    listColumns: Int,
    showMap: Boolean,
    onShowMapChange: (Boolean) -> Unit,
    onlyAvailable: Boolean,
    onOnlyAvailableChange: (Boolean) -> Unit,
    wrapToolbar: Boolean,
    availableCount: Int?,
    occupiedCount: Int?,
    mapScopeKey: String,
    mapViewportState: SeatMapViewportState,
    expiredNow: Boolean,
) {
    val summaryText = if (state.start != null && state.end != null) {
        "${state.start.value}–${state.end.value}" +
            (durationText(state.start, state.end)?.let { " · $it" } ?: "")
    } else {
        "先点选座位，再选择使用时间"
    }
    item(key = "seat_time_summary", contentType = "seat_time_summary") {
        com.upcpocket.app.ui.components.GlassCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = if (seat != null) vm::openTimeSheet else null,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Filled.AccessTime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        summaryText,
                        style = if (state.start != null && state.end != null) {
                            MaterialTheme.typography.titleSmall.tabularNums()
                        } else {
                            MaterialTheme.typography.bodySmall
                        },
                        fontWeight = if (state.start != null && state.end != null) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (state.start != null && state.end != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (expiredNow) {
                        Text(
                            "所选时段已过期，请重新选择",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = vm::openTimeSheet,
                    enabled = seat != null,
                ) { Text("改时间") }
            }
        }
    }
    state.error?.let { message ->
        item(key = "seat_operation_error", contentType = "seat_operation_error") { CompactNotice("座位操作未完成", message) }
    }
    if (state.hiddenBusy) {
        item(key = "hidden_loading", contentType = "hidden_loading") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    if (state.hiddenLoaded) "正在更新本机隐藏偏好…" else "正在恢复本机隐藏偏好…",
                    Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
    state.hiddenError?.let { message ->
        item(key = "hidden_error", contentType = "hidden_error") {
            CompactNotice("隐藏偏好未恢复", message)
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = vm::retryHiddenSeats,
                enabled = !state.hiddenBusy,
            ) { Text("重试") }
        }
    }
    item(key = "seat_presentation_control", contentType = "seat_presentation_control") {
        val showFilterChip = !showMap && state.layout != null && state.hiddenLoaded && !state.hiddenBusy
        if (wrapToolbar) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SeatPresentationModeControl(showMap = showMap, onShowMapChange = onShowMapChange)
                if (showFilterChip) {
                    com.upcpocket.app.ui.components.CampusFilterChip(
                        selected = onlyAvailable,
                        onClick = { onOnlyAvailableChange(!onlyAvailable) },
                        modifier = Modifier.testTag("seat_filter_available_only"),
                        label = { Text("仅看可用") },
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SeatPresentationModeControl(showMap = showMap, onShowMapChange = onShowMapChange)
                Spacer(Modifier.weight(1f))
                if (showFilterChip) {
                    com.upcpocket.app.ui.components.CampusFilterChip(
                        selected = onlyAvailable,
                        onClick = { onOnlyAvailableChange(!onlyAvailable) },
                        modifier = Modifier.testTag("seat_filter_available_only"),
                        label = { Text("仅看可用") },
                    )
                }
            }
        }
    }
    item(key = "seat_legend", contentType = "seat_legend") {
        SeatLegend(
            hiddenCount = state.hiddenSeatIds.size,
            availableCount = availableCount,
            occupiedCount = occupiedCount,
            showLongPressHint = !showMap && totalSeatCount > 0,
        )
    }
    if (state.loading && state.layout == null) {
        item(key = "seat_map_loading", contentType = "seat_map_loading") {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("正在读取座位…", style = MaterialTheme.typography.bodySmall)
            }
        }
    } else if (state.layout == null) {
        item(key = "seat_map_missing", contentType = "seat_map_missing") {
            CompactNotice("没有座位布局", "学校未返回该区域的座位布局，不能显示虚构平面图。")
        }
    } else if (showMap) {
        item(key = "seat_map", contentType = "seat_map") {
            SeatMap(
                layout = requireNotNull(state.layout),
                selectedId = seat?.id,
                onSelect = vm::chooseSeat,
                hiddenIds = state.hiddenSeatIds,
                onLongClick = vm::hideSeat,
                selectionEnabled = state.hiddenLoaded && !state.hiddenBusy &&
                    state.hiddenError == null && !state.loading,
                mapScopeKey = mapScopeKey,
                viewportState = mapViewportState,
            )
        }
    } else {
        if (totalSeatCount == 0) {
            item(key = "seat_list_empty", contentType = "seat_list_empty") { CompactNotice("没有座位", "学校未返回可显示的真实座位。") }
        } else if (sortedSeats.isEmpty()) {
            item(key = "seat_list_filtered_empty", contentType = "seat_list_filtered_empty") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactNotice("当前没有可用座位", "可切换筛选查看全部座位。")
                    com.upcpocket.app.ui.components.CampusTextButton(
                        onClick = { onOnlyAvailableChange(false) },
                    ) { Text("显示全部座位") }
                }
            }
        } else {
            items(
                items = seatRows,
                key = { row -> "libseat-row-${row.first().id}" },
                contentType = { "seat_list_row" },
            ) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        LibrarySeatListTile(
                            modifier = Modifier.weight(1f),
                            seat = item,
                            selected = item.id == seat?.id,
                            hidden = item.id in state.hiddenSeatIds,
                            hiddenLoaded = state.hiddenLoaded,
                            hiddenBusy = state.hiddenBusy,
                            onSelect = { vm.chooseSeat(item) },
                            onHide = { vm.hideSeat(item) },
                        )
                    }
                    repeat(listColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun SeatPresentationModeControl(
    showMap: Boolean,
    onShowMapChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SeatPresentationSegment(
                label = "座位列表",
                selected = !showMap,
                onClick = { onShowMapChange(false) },
                modifier = Modifier.testTag("seat_presentation_list"),
            )
            SeatPresentationSegment(
                label = "布局图",
                selected = showMap,
                onClick = { onShowMapChange(true) },
                modifier = Modifier.testTag("seat_presentation_map"),
            )
        }
    }
}

@Composable
private fun SeatPresentationSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .background(if (selected) scheme.primaryContainer else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
internal fun rememberSeatPresentationMapState(
    systemKey: String,
    areaKey: String,
    roomKey: String,
): androidx.compose.runtime.MutableState<Boolean> = rememberSaveable(systemKey, areaKey, roomKey) {
    mutableStateOf(false)
}

internal data class SeatMapViewportState(
    val zoomMultiplier: androidx.compose.runtime.MutableState<Float>,
    val centerXFraction: androidx.compose.runtime.MutableState<Float>,
    val centerYFraction: androidx.compose.runtime.MutableState<Float>,
)

@Composable
internal fun rememberSeatMapViewportState(
    systemKey: String,
    areaKey: String,
    roomKey: String,
): SeatMapViewportState {
    val zoomMultiplier = rememberSaveable(systemKey, areaKey, roomKey, "zoom") { mutableStateOf(1f) }
    val centerXFraction = rememberSaveable(systemKey, areaKey, roomKey, "center-x") { mutableStateOf(0.5f) }
    val centerYFraction = rememberSaveable(systemKey, areaKey, roomKey, "center-y") { mutableStateOf(0.5f) }
    return remember(zoomMultiplier, centerXFraction, centerYFraction) {
        SeatMapViewportState(zoomMultiplier, centerXFraction, centerYFraction)
    }
}

@Composable
private fun LibrarySeatListTile(
    modifier: Modifier,
    seat: LibrarySeat,
    selected: Boolean,
    hidden: Boolean,
    hiddenLoaded: Boolean,
    hiddenBusy: Boolean,
    onSelect: () -> Unit,
    onHide: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val canSelect = seat.selectable && hiddenLoaded && !hiddenBusy && !hidden
    val canHide = seat.isSeat && hiddenLoaded && !hiddenBusy && !hidden
    val occupied = seat.enabled && !seat.localOnly &&
        (seat.status == "IN_USE" || seat.status == "BOOKED" || seat.status == "FULL")
    val away = seat.enabled && !seat.localOnly && seat.status == "AWAY"
    val description = when {
        hidden -> "本机已隐藏"
        seat.localOnly -> "仅本地布局元素，不可预约"
        !seat.enabled -> "不可预约"
        else -> com.upcpocket.app.data.library.LibrarySeatStatus.label(seat.status)
    }
    val shortLabel = when {
        hidden -> "已隐藏"
        seat.localOnly || !seat.enabled -> "不可约"
        selected -> "已选"
        seat.status == "FREE" || seat.status == "YESSELECT" -> "可用"
        seat.status == "AWAY" -> "暂离"
        seat.status == "IN_USE" -> "使用中"
        seat.status == "BOOKED" -> "已约"
        seat.status == "FULL" -> "已满"
        else -> com.upcpocket.app.data.library.LibrarySeatStatus.label(seat.status)
    }
    val containerColor = when {
        hidden -> scheme.surfaceContainerHighest.copy(alpha = 0.55f)
        selected -> scheme.primary
        canSelect && (seat.status == "FREE" || seat.status == "YESSELECT") -> scheme.surfaceContainerLow
        away -> scheme.tertiaryContainer.copy(alpha = 0.5f)
        occupied -> scheme.errorContainer.copy(alpha = 0.42f)
        else -> scheme.surfaceContainerHighest.copy(alpha = 0.45f)
    }
    val border = when {
        hidden || selected -> null
        canSelect && (seat.status == "FREE" || seat.status == "YESSELECT") ->
            BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f))
        away -> BorderStroke(0.8.dp, scheme.tertiary.copy(alpha = 0.4f))
        occupied -> BorderStroke(0.8.dp, scheme.error.copy(alpha = 0.35f))
        else -> BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.4f))
    }
    val titleColor = when {
        hidden -> scheme.outline
        selected -> scheme.onPrimary
        away -> scheme.onTertiaryContainer
        occupied -> scheme.onSurface.copy(alpha = 0.85f)
        canSelect -> scheme.onSurface
        else -> scheme.onSurfaceVariant
    }
    val statusColor = when {
        hidden -> scheme.outline
        selected -> scheme.onPrimary.copy(alpha = 0.92f)
        away -> scheme.tertiary
        occupied -> scheme.error
        canSelect -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier.heightIn(min = 54.dp)
            .semantics {
                contentDescription = "座位 ${seat.name}，$description"
                this.selected = selected
            }
            .testTag("library_seat_list_${seat.id}")
            .combinedClickable(
                enabled = canSelect || canHide,
                role = Role.RadioButton,
                onClick = { if (canSelect) onSelect() },
                onLongClickLabel = if (canHide) "隐藏座位 ${seat.name}" else null,
                onLongClick = { if (canHide) onHide() },
            ),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = border,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Text(
                seat.name,
                modifier = Modifier.fillMaxWidth().testTag("library_seat_name_${seat.id}"),
                style = MaterialTheme.typography.titleSmall.tabularNums(),
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                when {
                    selected -> Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(11.dp),
                    )
                    hidden -> Icon(
                        Icons.Filled.VisibilityOff,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(11.dp),
                    )
                    else -> Box(
                        Modifier.size(6.dp).clip(CircleShape).background(statusColor),
                    )
                }
                Text(
                    shortLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickDialog(
    visible: Boolean,
    title: String,
    initial: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val minute = initial?.let(::parseHhmm) ?: 8 * 60
    val picker = rememberTimePickerState(
        initialHour = (minute / 60) % 24,
        initialMinute = minute % 60,
        is24Hour = true,
    )
    com.upcpocket.app.ui.components.CampusAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = picker) },
        confirmButton = {
            com.upcpocket.app.ui.components.CampusTextButton(onClick = { onConfirm(formatHhmm(picker.hour * 60 + picker.minute)) }) {
                Text("确定")
            }
        },
        dismissButton = { com.upcpocket.app.ui.components.CampusTextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 按时段找页面的主体（生产组件）：模式切换 + 时间输入 + 结果列表。
 *
 * debug 合成预览用同一个 [state] 类型与同一套派生规则、无网络回调调用它，
 * 不复制第二份布局，也不硬编码计数/hasMore/时长/确认可用性。
 */
@Composable
internal fun LibraryTimeSearchContent(
    state: LibrarySeatViewModel.UiState,
    onMode: (RoomSeatMode) -> Unit,
    onPickBegin: () -> Unit,
    onPickFinish: () -> Unit,
    onSearch: () -> Unit,
    onSelect: (LibrarySeat) -> Unit,
    onHide: (LibrarySeat) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryHidden: () -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "time_mode_controls", contentType = "time_mode_controls") {
            CampusSegmentedTabs(
                tabs = listOf("按座位选", "按时段找"),
                selectedIndex = if (state.seatMode == RoomSeatMode.TIME) 1 else 0,
                onSelect = { index ->
                    onMode(if (index == 1) RoomSeatMode.TIME else RoomSeatMode.SEAT)
                },
                showSelectedIcon = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(contentType = "time_range_controls") {
            TimeRangeControls(
                begin = state.timeBegin,
                finish = state.timeFinish,
                onPickBegin = onPickBegin,
                onPickFinish = onPickFinish,
                onSearch = onSearch,
                canSearch = validTimeRange(state.timeBegin, state.timeFinish) &&
                    state.timeResult?.querying != true,
                querying = state.timeResult?.querying == true,
            )
        }
        if (state.hiddenBusy) {
            item(contentType = "hidden_loading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        if (state.hiddenLoaded) "正在更新本机隐藏偏好…" else "正在恢复本机隐藏偏好…",
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        state.hiddenError?.let { message ->
            item(contentType = "hidden_error") {
                CompactNotice("隐藏偏好未恢复", message)
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onRetryHidden,
                    enabled = !state.hiddenBusy,
                ) { Text("重试") }
            }
        }
        item(contentType = "time_results") {
            TimeSearchResults(
                state = state,
                onSelect = onSelect,
                onHide = onHide,
                onRetry = onRetry,
                onLoadMore = onLoadMore,
            )
        }
        item(contentType = "time_notice") {
            state.notice?.let { notice ->
                Text(notice, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun TimeRangeControls(
    begin: String?,
    finish: String?,
    onPickBegin: () -> Unit,
    onPickFinish: () -> Unit,
    onSearch: () -> Unit,
    canSearch: Boolean,
    querying: Boolean,
) {
    com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("开始时间", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    com.upcpocket.app.ui.components.CampusOutlinedButton(onClick = onPickBegin, modifier = Modifier.fillMaxWidth()) {
                        Text(begin ?: "选择开始", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("结束时间", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    com.upcpocket.app.ui.components.CampusOutlinedButton(onClick = onPickFinish, modifier = Modifier.fillMaxWidth()) {
                        Text(finish ?: "选择结束", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onSearch,
                enabled = canSearch,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (querying) "查找中…" else "查找座位")
            }
            if (querying) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * 按时段找的底部摘要与确认（生产组件，debug 合成预览也复用同一套派生规则）。
 * 时长、可选状态、按钮文案都由 [state] 推导，不硬编码「2 小时」或 chosen!=null。
 */
@Composable
internal fun TimeSearchBottomBar(
    state: LibrarySeatViewModel.UiState,
    onConfirm: () -> Unit,
) {
    val chosen = state.timeSelectedSeat
    val start = state.timeStart
    val stop = state.timeStop
    val summary = if (start != null && stop != null) {
        "${start.value}–${stop.value}" +
            (durationText(start, stop)?.let { " · $it" } ?: "")
    } else if (state.timeBegin != null && state.timeFinish != null) {
        "${state.timeBegin}–${state.timeFinish}"
    } else {
        "选择时段"
    }
    val hiddenPreferencesReady = state.hiddenLoaded && !state.hiddenBusy && state.hiddenError == null
    SeatSelectionBottomBar(
        chosen?.name,
        summary,
        hiddenPreferencesReady && state.canConfirmTimeReservation(),
        onConfirm,
    )
}

@Composable
internal fun SeatSelectionBottomBar(
    selectedName: String?,
    summary: String,
    canConfirm: Boolean,
    onConfirm: () -> Unit,
    actionLabel: String = "确认预约",
    onHideSelected: (() -> Unit)? = null,
    canHideSelected: Boolean = false,
) {
    Surface(tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
            BoxWithConstraints(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                val stacked = maxWidth < 320.dp || LocalDensity.current.fontScale >= 1.4f
                @Composable fun Summary() {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            selectedName?.let { "已选 $it" } ?: "请选择座位",
                            style = MaterialTheme.typography.titleSmall.tabularNums(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            summary,
                            style = MaterialTheme.typography.labelSmall.tabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.weight(1f)) { Summary() }
                            if (selectedName != null && onHideSelected != null) {
                                IconButton(onClick = onHideSelected, enabled = canHideSelected) {
                                    Icon(
                                        Icons.Filled.VisibilityOff,
                                        contentDescription = "隐藏座位 $selectedName",
                                    )
                                }
                            }
                        }
                        com.upcpocket.app.ui.components.CampusButton(
                            onClick = onConfirm,
                            enabled = canConfirm,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(actionLabel) }
                    }
                } else Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) { Summary() }
                    if (selectedName != null && onHideSelected != null) {
                        IconButton(onClick = onHideSelected, enabled = canHideSelected) {
                            Icon(
                                Icons.Filled.VisibilityOff,
                                contentDescription = "隐藏座位 $selectedName",
                            )
                        }
                    }
                    com.upcpocket.app.ui.components.CampusButton(onClick = onConfirm, enabled = canConfirm) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimeSearchResults(
    state: LibrarySeatViewModel.UiState,
    onSelect: (LibrarySeat) -> Unit,
    onHide: (LibrarySeat) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val result = state.timeResult
    val visible = result?.visibleCandidates(state.hiddenSeatIds).orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            result == null -> CompactNotice("按时段找", "选择时段，查找可约座位")
            result.querying && result.loadedPages == 0 ->
                CompactNotice("正在查找", "只查询当前房间。")
            result.failed ->
                Column {
                    CompactNotice("查询失败", result.failureMessage ?: "请重试")
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry, enabled = !result.querying) { Text("重试") }
                }
            result.complete && result.seats.isEmpty() ->
                CompactNotice("这个时段暂无可约座位", "可以修改时段再找。")
            result.complete && visible.isEmpty() && result.seats.isNotEmpty() ->
                CompactNotice("可约座位已被隐藏", "可在右上角查看或恢复隐藏项。")
            else -> {
                // 数量：只有完整读完且无失败才写「共 N 个」，否则只写「已加载 N 个」。
                val countLabel = if (result.complete && !result.partialFailure) {
                    "共 ${result.seats.size} 个"
                } else {
                    "已加载 ${result.seats.size} 个"
                }
                // 已隐藏数只取「已加载候选 ∩ 个人隐藏」，不是整个房间的隐藏总数。
                val hiddenAmongLoaded = result.hiddenAmongLoaded(state.hiddenSeatIds)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(countLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (hiddenAmongLoaded > 0) {
                        Text(
                            "已加载中隐藏 $hiddenAmongLoaded",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                visible.forEach { candidate ->
                    TimeCandidateRow(
                        candidate = candidate,
                        selected = state.timeSelectedSeat?.id == candidate.id,
                        interactionsEnabled = state.hiddenLoaded && !state.hiddenBusy &&
                            state.hiddenError == null,
                        onSelect = { onSelect(candidate) },
                        onHide = { onHide(candidate) },
                    )
                }
                when {
                    result.partialFailure ->
                        Column {
                            Text("部分结果未加载", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry, enabled = !result.querying) { Text("重试") }
                        }
                    result.pageLimitReached ->
                        Text("已加载前 ${result.seats.size} 个，请缩小范围", style = MaterialTheme.typography.labelSmall)
                    result.hasMore ->
                        com.upcpocket.app.ui.components.CampusTextButton(onClick = onLoadMore, enabled = !result.querying) { Text("加载更多") }
                }
                if (state.timeSelecting) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                state.error?.let { message ->
                    Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimeCandidateRow(
    candidate: LibrarySeat,
    selected: Boolean,
    interactionsEnabled: Boolean,
    onSelect: () -> Unit,
    onHide: () -> Unit,
) = SeatCandidateRow(
    name = candidate.name,
    selectable = candidate.timeSelectable && interactionsEnabled,
    selected = selected,
    onSelect = onSelect,
    onHide = onHide,
    canHide = interactionsEnabled,
)

@Composable
internal fun SeatCandidateRow(
    name: String,
    selectable: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    onHide: () -> Unit,
    canHide: Boolean = true,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = selectable, onClick = onSelect)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = selectable,
            )
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                val facility = buildList {
                    if (selectable) add("可选")
                }
                if (facility.isNotEmpty()) {
                    Text(facility.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box {
                IconButton(onClick = { menu = true }, enabled = canHide) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("隐藏此座位") },
                        enabled = canHide,
                        onClick = { menu = false; onHide() },
                        leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HiddenSeatsSheet(
    state: LibrarySeatViewModel.UiState,
    vm: LibrarySeatViewModel,
    visible: Boolean,
) {
    HiddenSeatManagementSheet(
        entries = state.hiddenEntries,
        visible = visible,
        onClose = vm::closeHiddenSheet,
        onRestore = vm::restoreHidden,
        onRestoreAll = vm::restoreAllHidden,
        busy = state.hiddenBusy,
        loaded = state.hiddenLoaded,
        error = state.hiddenError,
        onRetry = vm::retryHiddenSeats,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HiddenSeatManagementSheet(
    entries: List<LibraryHiddenSeat>, onClose: () -> Unit,
    onRestore: (String) -> Unit, onRestoreAll: () -> Unit,
    busy: Boolean = false,
    loaded: Boolean = true,
    error: String? = null,
    onRetry: () -> Unit = {},
    visible: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        visible = visible,
        skipPartiallyExpanded = true,
        onDismissRequest = onClose,
        sheetState = sheetState,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("隐藏的座位（${entries.size}）", style = MaterialTheme.typography.titleMedium)
            if (busy) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        if (loaded) "正在更新隐藏名单…" else "正在读取隐藏名单…",
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            error?.let { message ->
                CompactNotice("隐藏偏好未恢复", message)
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onRetry,
                    enabled = !busy,
                ) { Text("重试") }
            }
            if (!loaded && !busy && error == null) {
                CompactNotice("隐藏偏好未读取", "读取完成前不会将名单显示为空。")
            } else if (loaded && !busy && entries.isEmpty()) {
                Text("没有隐藏的座位。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (loaded && entries.isNotEmpty()) {
                entries.forEach { entry ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(entry.nameSnapshot, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        com.upcpocket.app.ui.components.CampusTextButton(
                            onClick = { onRestore(entry.seatId) },
                            enabled = !busy,
                        ) { Text("恢复") }
                    }
                }
                if (!busy) {
                    com.upcpocket.app.ui.components.CampusOutlinedButton(
                        onClick = onRestoreAll,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("全部恢复")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SeatTimeSheet(
    state: LibrarySeatViewModel.UiState,
    vm: LibrarySeatViewModel,
    room: LibraryRoom?,
    seat: LibrarySeat,
    visible: Boolean,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        visible = visible,
        skipPartiallyExpanded = true,
        onDismissRequest = vm::closeTimeDialog,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("选择时间", style = MaterialTheme.typography.titleMedium)
            Text(
                "${room?.name.orEmpty()} · ${seat.name} · ${state.date.orEmpty()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            room?.maxDurationLabel?.let { maxDuration ->
                Text(
                    maxDuration,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("开始时间", style = MaterialTheme.typography.labelLarge)
            if (state.startTimes.isEmpty()) {
                Text("当天没有可预约时间。", color = MaterialTheme.colorScheme.error)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.startTimes.forEach { option ->
                        com.upcpocket.app.ui.components.CampusFilterChip(
                            selected = state.start?.id == option.id,
                            onClick = { vm.chooseStart(option) },
                            label = { Text(option.value) },
                        )
                    }
                }
            }
            Text("结束时间", style = MaterialTheme.typography.labelLarge)
            if (state.start == null) {
                Text("先选择开始时间。", style = MaterialTheme.typography.bodySmall)
            } else if (state.endTimes.isEmpty()) {
                Text("没有可选结束时间。", color = MaterialTheme.colorScheme.error)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.endTimes.forEach { option ->
                        com.upcpocket.app.ui.components.CampusFilterChip(
                            selected = state.end?.id == option.id,
                            onClick = { vm.chooseEnd(option) },
                            label = { Text(option.value) },
                        )
                    }
                }
            }
            if (state.start != null && state.end != null) {
                Text(
                    "已选 ${state.start.value}–${state.end.value}" +
                        (durationText(state.start, state.end)?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            com.upcpocket.app.ui.components.CampusButton(
                onClick = vm::closeTimeDialog,
                enabled = state.start != null && state.end != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("完成") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeatLegend(
    hiddenCount: Int = 0,
    availableCount: Int? = null,
    occupiedCount: Int? = null,
    showLongPressHint: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SeatLegendSwatch(
            fill = scheme.surfaceContainerLow,
            borderColor = scheme.outlineVariant.copy(alpha = 0.7f),
            dotColor = scheme.primary,
            label = availableCount?.let { "可用 $it" } ?: "可用",
        )
        SeatLegendSwatch(
            fill = scheme.errorContainer.copy(alpha = 0.42f),
            borderColor = scheme.error.copy(alpha = 0.35f),
            dotColor = scheme.error,
            label = occupiedCount?.let { "已约 $it" } ?: "已约/使用中",
        )
        SeatLegendSwatch(
            fill = scheme.tertiaryContainer.copy(alpha = 0.5f),
            borderColor = scheme.tertiary.copy(alpha = 0.4f),
            dotColor = scheme.tertiary,
            label = "暂离",
        )
        SeatLegendSwatch(
            fill = scheme.primary,
            label = "已选",
        )
        SeatLegendSwatch(
            fill = scheme.surfaceContainerHighest.copy(alpha = 0.45f),
            borderColor = scheme.outlineVariant.copy(alpha = 0.4f),
            dotColor = scheme.outline,
            label = "不可选",
        )
        if (hiddenCount > 0) {
            SeatLegendSwatch(
                fill = scheme.surfaceContainerHighest.copy(alpha = 0.55f),
                label = "已隐藏 $hiddenCount",
            )
        }
        if (showLongPressHint) {
            Text(
                "长按座位可隐藏",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun SeatLegendSwatch(
    fill: Color,
    label: String,
    borderColor: Color? = null,
    dotColor: Color? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(fill)
                .then(
                    if (borderColor != null) {
                        Modifier.border(0.8.dp, borderColor, RoundedCornerShape(4.dp))
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (dotColor != null) {
                Box(
                    Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.tabularNums(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
internal fun CompactNotice(title: String, body: String) {
    com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun LibrarySeatViewModel.UiState.visibleSeatRooms(): List<LibraryRoom> =
    rooms.filter { selectedFloor == null || it.floor == selectedFloor }

internal fun LibrarySeatViewModel.UiState.withStartOptions(
    start: LibraryTimeOption,
    ends: List<LibraryTimeOption>,
): LibrarySeatViewModel.UiState =
    copy(
        start = start,
        end = null,
        endTimes = ends,
        loading = false,
        error = if (ends.isEmpty()) "该开始时间没有可选的结束时间" else null,
    )

internal fun LibrarySeatViewModel.UiState.clearTimeSelection(): LibrarySeatViewModel.UiState =
    copy(
        startTimes = emptyList(),
        endTimes = emptyList(),
        start = null,
        end = null,
        showTimeDialog = false,
        showConfirm = false,
        reservationSubmitted = false,
        timeResult = null,
        timeSelectedSeat = null,
        timeStartTimes = emptyList(),
        timeEndTimes = emptyList(),
        timeStart = null,
        timeStop = null,
        timeSelecting = false,
    )

internal fun LibrarySeatViewModel.UiState.afterCloseRoom(): LibrarySeatViewModel.UiState =
    copy(
        room = null,
        layout = null,
        seat = null,
        startTimes = emptyList(),
        endTimes = emptyList(),
        start = null,
        end = null,
        showTimeDialog = false,
        showConfirm = false,
        error = null,
        reservationSubmitted = false,
        seatMode = RoomSeatMode.SEAT,
        timeBegin = null,
        timeFinish = null,
        timeResult = null,
        timeSelectedSeat = null,
        timeStartTimes = emptyList(),
        timeEndTimes = emptyList(),
        timeStart = null,
        timeStop = null,
        timeSelecting = false,
        hiddenSeatIds = emptySet(),
        hiddenEntries = emptyList(),
        hiddenLoaded = false,
        hiddenBusy = false,
        hiddenError = null,
        showHiddenSheet = false,
        hiddenActionError = null,
        undoHidden = null,
    )

internal fun LibrarySeatViewModel.UiState.canConfirmReservation(
    shanghaiNow: LocalDateTime? = null,
): Boolean {
    if (reservationSubmitted) return false
    if (!hiddenLoaded || hiddenBusy || hiddenError != null) return false
    val selectedSeat = seat ?: return false
    if (selectedSeat.id in hiddenSeatIds) return false
    val selectedStart = start ?: return false
    val selectedEnd = end ?: return false
    val currentLayout = layout ?: return false
    if (loading || !selectedSeat.selectable) return false
    if (currentLayout.seats.none { it.id == selectedSeat.id && it.selectable }) return false
    if (selectedStart !in startTimes) return false
    if (selectedEnd !in endTimes) return false
    return validSeatTimeSelection(selectedStart, selectedEnd, date, shanghaiNow)
}

private fun validSeatTimeSelection(
    start: LibraryTimeOption,
    end: LibraryTimeOption,
    date: String?,
    shanghaiNow: LocalDateTime?,
): Boolean {
    if (start.id in LIBSEAT_NOW_START_IDS) {
        if (end.id in LIBSEAT_NOW_START_IDS) return false
        if (clockMinutesOrNull(end.value) == null || shanghaiNow == null) return false
        return !nowStartExpired(start, end, date, shanghaiNow)
    }
    return timeDurationMinutes(start, end) != null
}

internal fun nowStartExpired(
    start: LibraryTimeOption?,
    end: LibraryTimeOption?,
    date: String?,
    shanghaiNow: LocalDateTime?,
): Boolean {
    if (start == null || start.id !in LIBSEAT_NOW_START_IDS) return false
    if (end == null || end.id in LIBSEAT_NOW_START_IDS) return false
    val endMinute = clockMinutesOrNull(end.value) ?: return false
    val now = shanghaiNow ?: return false
    return date != now.toLocalDate().toString() || endMinute <= now.hour * 60 + now.minute
}

internal fun seatNowRefreshDelayMillis(
    start: LibraryTimeOption?,
    end: LibraryTimeOption?,
    date: String?,
    shanghaiNow: LocalDateTime?,
): Long? {
    if (start == null || end == null || shanghaiNow == null) return null
    if (start.id !in LIBSEAT_NOW_START_IDS) return null
    if (!validSeatTimeSelection(start, end, date, shanghaiNow)) return null
    val endMinute = clockMinutesOrNull(end.value) ?: return null
    val endsAt = shanghaiNow.toLocalDate().atTime(endMinute / 60, endMinute % 60)
    val remainingNanos = Duration.between(shanghaiNow, endsAt).toNanos()
    return ((remainingNanos + 999_999) / 1_000_000).takeIf { it > 0 }
}

internal fun timeDurationMinutes(start: LibraryTimeOption?, end: LibraryTimeOption?): Int? {
    if (start == null || end == null) return null
    if (start.id in LIBSEAT_NOW_START_IDS || end.id in LIBSEAT_NOW_START_IDS) return null
    val startMinute = clockMinutesOrNull(start.value) ?: return null
    val endMinute = clockMinutesOrNull(end.value) ?: return null
    return (endMinute - startMinute).takeIf { it > 0 }
}

private fun clockMinutesOrNull(value: String): Int? {
    val parts = value.trim().split(':')
    if (parts.size < 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

internal fun durationText(start: LibraryTimeOption?, end: LibraryTimeOption?): String? =
    timeDurationMinutes(start, end)?.let { minutes ->
        when {
            minutes < 60 -> "$minutes 分钟"
            minutes % 60 == 0 -> "${minutes / 60} 小时"
            else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
        }
    }

private fun shortDate(value: String): String = value.takeLast(5)

private fun openSeatOfficial(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(LibraryLinks.tangdaowanLibrarySeats))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryLoginGate(
    service: LibraryService,
    onBack: () -> Unit,
    onLogin: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val accountState by service.accountState.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val canAutoLogin = accountState.isCredentialSaved && service.hasSavedAccount()

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = { Text("图书馆座位") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Text("登录学校账号", style = MaterialTheme.typography.titleLarge)
            Text(
                if (canAutoLogin) {
                    "使用已保存的学校账号登录；需要验证码时打开学校网页。"
                } else {
                    "使用学校网页登录后即可查询、预约和取消。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canAutoLogin) {
                com.upcpocket.app.ui.components.CampusButton(
                    onClick = {
                        if (busy) return@CampusButton
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                when (val result = service.loginWithSavedAccount()) {
                                    LibraryAccountLoginResult.Success -> Unit
                                    is LibraryAccountLoginResult.Failure -> {
                                        busy = false
                                        error = libraryAuthMessage(result.reason)
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                busy = false
                                error = "登录失败，请用网页登录。"
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (busy) "正在登录…" else "用已保存账号登录")
                }
            }
            com.upcpocket.app.ui.components.CampusOutlinedButton(
                onClick = onLogin,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("网页登录")
            }
            error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

internal fun libraryAuthMessage(reason: LibraryAccountAuthFailure): String = when (reason) {
    LibraryAccountAuthFailure.INVALID_CREDENTIALS -> "账号或密码不正确，请更新后重试。"
    LibraryAccountAuthFailure.INTERACTION_REQUIRED -> "需要验证码或二次验证，请用网页登录。"
    LibraryAccountAuthFailure.NETWORK_UNAVAILABLE -> "网络不可用，请稍后重试。"
    LibraryAccountAuthFailure.TLS_ERROR -> "无法安全连接学校服务，请稍后重试。"
    LibraryAccountAuthFailure.UPSTREAM_ERROR -> "学校服务暂时不可用，请稍后重试。"
    LibraryAccountAuthFailure.PROTOCOL_ERROR -> "登录返回异常，请用网页登录。"
    LibraryAccountAuthFailure.ACCOUNT_UNAVAILABLE -> "没有可用的已保存账号。"
    LibraryAccountAuthFailure.ACCOUNT_CHANGED -> "账号已更换，请重新打开。"
    LibraryAccountAuthFailure.ACCESS_DENIED -> LibraryEdition.accessDenied
    LibraryAccountAuthFailure.IDENTITY_MISMATCH ->
        "登录账号与已保存账号不一致，未保存。"
    LibraryAccountAuthFailure.PERSISTENCE_FAILED ->
        "登录成功，但本机保存失败，请重试。"
    LibraryAccountAuthFailure.SESSION_EXPIRED ->
        "登录已失效，请重新登录。"
}

@Composable
private fun ReservationCard(
    reservation: LibraryReservation,
    enabled: Boolean,
    pending: Boolean,
    onCancel: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(reservation.location.ifBlank { "座位" }, fontWeight = FontWeight.SemiBold)
                Text(
                    if (pending) "待确认" else reservation.statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (pending) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                "${reservation.date} · ${reservation.begin}–${reservation.end}",
                style = MaterialTheme.typography.bodySmall,
            )
            if (pending) {
                Text(
                    "取消请求已发出，最终状态尚未核对；请刷新，不会自动重试。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (reservation.cancellable && !pending) {
                com.upcpocket.app.ui.components.CampusTextButton(enabled = enabled, onClick = onCancel) { Text("取消预约") }
            }
        }
    }
}

/** 上一次成功读取的时间（HH:mm）。 */
private fun clockLabel(epochMs: Long): String {
    val time = java.time.Instant.ofEpochMilli(epochMs)
        .atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    return "%02d:%02d".format(time.hour, time.minute)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SeatMap(
    layout: LibrarySeatLayout,
    selectedId: String?,
    onSelect: (LibrarySeat) -> Unit,
    hiddenIds: Set<String> = emptySet(),
    onLongClick: (LibrarySeat) -> Unit = {},
    selectionEnabled: Boolean = true,
    mapScopeKey: String = "libseat|default",
    viewportState: SeatMapViewportState? = null,
) {
    val bounds = remember(layout) {
        seatMapBoundsForGrid(
            rowCount = layout.rows,
            columnCount = layout.cols,
            allLayoutElements = layout.seats,
            rowOf = LibrarySeat::row,
            columnOf = LibrarySeat::col,
        )
    }
    if (bounds == null) {
        CompactNotice("没有有效布局", "学校未返回可显示的座位坐标。")
        return
    }

    val byPosition = remember(layout) { layout.seats.associateBy { it.row to it.col } }
    val cellSeats = remember(layout) {
        byPosition.values.filter { it.row in 0 until layout.rows && it.col in 0 until layout.cols }
    }
    val density = LocalDensity.current
    var fallbackZoom by rememberSaveable("libseat", mapScopeKey, "zoom") { mutableStateOf(1f) }
    var fallbackCenterX by rememberSaveable("libseat", mapScopeKey, "center-x") { mutableStateOf(0.5f) }
    var fallbackCenterY by rememberSaveable("libseat", mapScopeKey, "center-y") { mutableStateOf(0.5f) }
    val zoom = viewportState?.zoomMultiplier?.value ?: fallbackZoom
    val centerX = viewportState?.centerXFraction?.value ?: fallbackCenterX
    val centerY = viewportState?.centerYFraction?.value ?: fallbackCenterY

    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .height(368.dp)
                .clip(RoundedCornerShape(18.dp))
                .glassPane(RoundedCornerShape(18.dp), MaterialTheme.colorScheme.surfaceContainerLow)
                .testTag("seat_map_viewport"),
        ) {
            val controlsHeightPx = with(density) { 48.dp.roundToPx() }
            val viewportSize = SeatMapSize(
                width = constraints.maxWidth.toFloat(),
                height = (constraints.maxHeight - controlsHeightPx).coerceAtLeast(1).toFloat(),
            )
            val paddingPx = with(density) { 12.dp.toPx() }
            val targetSeatPx = with(density) { 48.dp.toPx() }
            val overview = SeatMapViewportTransform.overview(bounds, viewportSize, paddingPx)
            if (overview == null) {
                CompactNotice("无法显示布局", "当前窗口空间不足，请调整窗口后重试。")
            } else {
                val maxZoom = max(4f, targetSeatPx / overview.scale).coerceAtMost(64f)
                val pose = SeatMapViewportPose(zoom, centerX, centerY)
                val transform = remember(bounds, viewportSize, pose, maxZoom) {
                    pose.toTransform(bounds, viewportSize, paddingPx, maxZoom) ?: overview
                }
                val currentTransform = rememberUpdatedState(transform)
                val currentByPosition = rememberUpdatedState(byPosition)
                val currentHiddenIds = rememberUpdatedState(hiddenIds)
                val currentSelectionEnabled = rememberUpdatedState(selectionEnabled)
                val currentOnSelect = rememberUpdatedState(onSelect)
                val currentOnLongClick = rememberUpdatedState(onLongClick)

                fun saveTransform(next: SeatMapViewportTransform) {
                    val nextPose = SeatMapViewportPose.from(next)
                    if (viewportState == null) {
                        fallbackZoom = nextPose.zoomMultiplier
                        fallbackCenterX = nextPose.centerXFraction
                        fallbackCenterY = nextPose.centerYFraction
                    } else {
                        viewportState.zoomMultiplier.value = nextPose.zoomMultiplier
                        viewportState.centerXFraction.value = nextPose.centerXFraction
                        viewportState.centerYFraction.value = nextPose.centerYFraction
                    }
                }

                fun seatAt(offset: Offset): LibrarySeat? {
                    val position = roundedSeatMapGridPosition(
                        transform = currentTransform.value,
                        point = SeatMapPoint(offset.x, offset.y),
                        rows = layout.rows,
                        cols = layout.cols,
                    ) ?: return null
                    return currentByPosition.value[position.row to position.col]
                }

                val gestureModifier = Modifier
                    .pointerInput(mapScopeKey, bounds, viewportSize, maxZoom) {
                        detectTransformGestures { centroid, pan, zoomChange, _ ->
                            val current = currentTransform.value
                            val next = current
                                .zoomAt(SeatMapPoint(centroid.x, centroid.y), zoomChange)
                                .panBy(SeatMapPoint(pan.x, pan.y))
                            saveTransform(next)
                        }
                    }
                    .pointerInput(mapScopeKey, bounds, viewportSize, layout.rows, layout.cols) {
                        detectTapGestures(
                            onTap = { offset ->
                                val target = seatAt(offset) ?: return@detectTapGestures
                                if (currentSelectionEnabled.value && target.selectable &&
                                    target.id !in currentHiddenIds.value
                                ) {
                                    currentOnSelect.value(target)
                                }
                            },
                            onLongPress = { offset ->
                                val target = seatAt(offset) ?: return@detectTapGestures
                                if (target.isSeat && target.id !in currentHiddenIds.value &&
                                    currentSelectionEnabled.value
                                ) {
                                    currentOnLongClick.value(target)
                                }
                            },
                        )
                    }

                Column(Modifier.fillMaxSize()) {
                    SeatMapZoomControls(
                        onZoomOut = {
                            val center = SeatMapPoint(viewportSize.width / 2f, viewportSize.height / 2f)
                            saveTransform(transform.zoomAt(center, 1f / 1.6f))
                        },
                        onZoomIn = {
                            val center = SeatMapPoint(viewportSize.width / 2f, viewportSize.height / 2f)
                            saveTransform(transform.zoomAt(center, 1.6f))
                        },
                        onReset = { transform.reset()?.let(::saveTransform) },
                        modifier = Modifier.height(48.dp),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clipToBounds()
                            .then(gestureModifier)
                            .testTag("seat_map_content"),
                    ) {
                        SeatMapCells(
                            cells = cellSeats,
                            selectedId = selectedId,
                            hiddenIds = hiddenIds,
                            showLabels = with(density) { transform.scale.toDp() } >= 16.dp,
                            transform = transform,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 布局与命中共用的格边投影：网格线先投影到像素，再统一取整。
 */
private fun seatMapEdge(index: Int, scale: Float, translation: Float): Int =
    (index * scale + translation).roundToInt()

/**
 * 在单轴取整后的格边上二分定位指针所在格。格边单调不减，合并边
 * （不足 1px）不会成为任何格；落在末边上不算命中。
 */
private fun roundedSeatMapIndex(
    coordinate: Float,
    count: Int,
    scale: Float,
    translation: Float,
): Int? {
    if (!coordinate.isFinite()) return null
    if (seatMapEdge(0, scale, translation) > coordinate) return null
    var low = 0
    var high = count
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (seatMapEdge(mid, scale, translation) <= coordinate) low = mid else high = mid - 1
    }
    return if (low == count) null else low
}

/**
 * 点击与长按共用的命中：返回指针所在的原始行列，边界与绘制取整一致。
 */
private fun roundedSeatMapGridPosition(
    transform: SeatMapViewportTransform,
    point: SeatMapPoint,
    rows: Int,
    cols: Int,
): SeatMapGridPosition? {
    val row = roundedSeatMapIndex(point.y, rows, transform.scale, transform.translationY)
        ?: return null
    val col = roundedSeatMapIndex(point.x, cols, transform.scale, transform.translationX)
        ?: return null
    return SeatMapGridPosition(row = row, col = col)
}

/**
 * 按 [SeatMapViewportTransform] 的最终像素位置排布与视口相交的座位格；
 * 相邻格共享取整后的边，文字完整放得下才居中显示。
 */
@Composable
private fun SeatMapCells(
    cells: List<LibrarySeat>,
    selectedId: String?,
    hiddenIds: Set<String>,
    showLabels: Boolean,
    transform: SeatMapViewportTransform,
) {
    Layout(
        content = {
            cells.forEach { item ->
                val hidden = item.id in hiddenIds
                val selected = item.id == selectedId
                val positionStatus = if (!item.isSeat) "非座位布局元素" else when {
                    hidden -> "本机已隐藏"
                    item.localOnly || !item.enabled -> "不可预约"
                    item.status == "FREE" || item.status == "YESSELECT" -> "可用"
                    else -> com.upcpocket.app.data.library.LibrarySeatStatus.label(item.status)
                }
                val color = when {
                    !item.isSeat -> MaterialTheme.colorScheme.surfaceVariant
                    hidden -> MaterialTheme.colorScheme.surfaceContainerHighest
                    selected -> MaterialTheme.colorScheme.primary
                    !item.enabled || item.localOnly -> MaterialTheme.colorScheme.surfaceContainerHighest
                    item.status == "FREE" || item.status == "YESSELECT" -> MaterialTheme.colorScheme.primaryContainer
                    item.status == "AWAY" -> MaterialTheme.colorScheme.tertiaryContainer
                    item.status == "IN_USE" || item.status == "BOOKED" || item.status == "FULL" ->
                        MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                }
                val textColor = when {
                    hidden -> MaterialTheme.colorScheme.outline
                    selected -> MaterialTheme.colorScheme.onPrimary
                    !item.enabled || item.localOnly -> MaterialTheme.colorScheme.onSurfaceVariant
                    item.status == "FREE" || item.status == "YESSELECT" -> MaterialTheme.colorScheme.onPrimaryContainer
                    item.status == "AWAY" -> MaterialTheme.colorScheme.onTertiaryContainer
                    item.status == "IN_USE" || item.status == "BOOKED" || item.status == "FULL" ->
                        MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                SeatMapCell(
                    label = when {
                        !showLabels || !item.isSeat -> null
                        hidden -> "·"
                        else -> item.name
                    },
                    labelTag = "seat_map_label_${item.id}",
                    description = if (item.isSeat) "座位 ${item.name}，$positionStatus" else positionStatus,
                    backgroundColor = color,
                    textColor = textColor,
                    hidden = hidden,
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val scale = transform.scale
        val translationX = transform.translationX
        val translationY = transform.translationY
        val viewportWidth = constraints.maxWidth
        val viewportHeight = constraints.maxHeight
        val count = minOf(measurables.size, cells.size)
        val placements = ArrayList<SeatMapPlacedCell>(count)
        for (index in 0 until count) {
            val cell = cells[index]
            val left = seatMapEdge(cell.col, scale, translationX)
            val top = seatMapEdge(cell.row, scale, translationY)
            val right = seatMapEdge(cell.col + 1, scale, translationX)
            val bottom = seatMapEdge(cell.row + 1, scale, translationY)
            val width = right - left
            val height = bottom - top
            if (width <= 0 || height <= 0) continue
            if (right <= 0 || bottom <= 0 || left >= viewportWidth || top >= viewportHeight) continue
            placements += SeatMapPlacedCell(
                placeable = measurables[index].measure(Constraints.fixed(width, height)),
                x = left,
                y = top,
            )
        }
        layout(viewportWidth, viewportHeight) {
            for (placement in placements) {
                placement.placeable.place(placement.x, placement.y)
            }
        }
    }
}

private class SeatMapPlacedCell(
    val placeable: Placeable,
    val x: Int,
    val y: Int,
)

/** 单个座位：实像素尺寸的圆角色块，座号完整放得下时才居中显示。 */
@Composable
private fun SeatMapCell(
    label: String?,
    labelTag: String?,
    description: String,
    backgroundColor: Color,
    textColor: Color,
    hidden: Boolean,
) {
    Layout(
        content = {
            if (label != null) {
                Text(
                    text = label,
                    color = textColor,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier = if (labelTag != null) Modifier.testTag(labelTag) else Modifier,
                )
            }
        },
        modifier = Modifier
            .drawBehind {
                val inset = size.minDimension * 0.04f
                drawRoundRect(
                    color = backgroundColor,
                    topLeft = Offset(inset, inset),
                    size = Size(
                        width = (size.width - inset * 2f).coerceAtLeast(1f),
                        height = (size.height - inset * 2f).coerceAtLeast(1f),
                    ),
                    cornerRadius = CornerRadius(size.minDimension * 0.18f),
                )
                if (hidden) {
                    drawLine(
                        color = Color.Gray,
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                        strokeWidth = size.minDimension * 0.09f,
                    )
                }
            }
            .semantics { contentDescription = description },
    ) { measurables, constraints ->
        val textPlaceable = measurables.firstOrNull()?.measure(Constraints())
        val inset = minOf(constraints.maxWidth, constraints.maxHeight) * 0.04f
        val fits = textPlaceable != null &&
            textPlaceable.width <= constraints.maxWidth - inset * 2f &&
            textPlaceable.height <= constraints.maxHeight - inset * 2f
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (textPlaceable != null && fits) {
                textPlaceable.place(
                    x = (constraints.maxWidth - textPlaceable.width) / 2,
                    y = (constraints.maxHeight - textPlaceable.height) / 2,
                )
            }
        }
    }
}

@Composable
internal fun SeatMapZoomControls(
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "双指缩放 · 点击选座",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        com.upcpocket.app.ui.components.CampusTextButton(onClick = onZoomOut) { Text("缩小") }
        com.upcpocket.app.ui.components.CampusTextButton(onClick = onZoomIn) { Text("放大") }
        com.upcpocket.app.ui.components.CampusTextButton(onClick = onReset) { Text("复位") }
    }
}

internal class LibrarySeatViewModel(
    private val repo: LibrarySeatRepository,
    private val hiddenSeatsStore: LibraryHiddenSeatsStore,
    private val ops: LibrarySeatOps,
    private val startTimesLoader: suspend (String, String) -> List<LibraryTimeOption> = repo::startTimes,
    /** 默认读取原房间布局；测试可注入本地布局，避免触发学校请求。 */
    private val layoutLoader: suspend (String, String) -> LibrarySeatLayout = repo::layout,
    /** 默认读取学校筛选/楼层/房间；测试可注入本地数据，避免触发学校请求。 */
    private val filtersLoader: suspend () -> LibraryFilters = repo::filters,
    private val floorsLoader: suspend (String) -> List<LibraryFloor> = repo::floors,
    private val roomsLoader: suspend (String, String) -> List<LibraryRoom> = repo::rooms,
    private val logoutCleanup: () -> Unit = {},
    private val shanghaiNow: () -> LocalDateTime = { LocalDateTime.now(ZoneId.of("Asia/Shanghai")) },
    /** 仅供状态恢复/测试注入初始状态；生产 factory 不传。 */
    initialState: UiState = UiState(),
) : ViewModel() {
    data class UiState(
        val filters: LibraryFilters? = null,
        val building: LibraryBuilding? = null,
        val date: String? = null,
        val rooms: List<LibraryRoom> = emptyList(),
        val floors: List<LibraryFloor> = emptyList(),
        val selectedFloor: Int? = null,
        val room: LibraryRoom? = null,
        val layout: LibrarySeatLayout? = null,
        val seat: LibrarySeat? = null,
        val startTimes: List<LibraryTimeOption> = emptyList(),
        val endTimes: List<LibraryTimeOption> = emptyList(),
        val start: LibraryTimeOption? = null,
        val end: LibraryTimeOption? = null,
        val reservations: List<LibraryReservation> = emptyList(),
        /** 最近一次成功读取“我的预约”的时间；失败时保留它，界面据此标注旧数据。 */
        val reservationsUpdatedAt: Long? = null,
        val reservationsError: String? = null,
        /** 已提交取消、但最终状态尚未核对的预约 id。 */
        val pendingCancelIds: Set<String> = emptySet(),
        val reservationsBusy: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
        val notice: String? = null,
        val sessionExpired: Boolean = false,
        /** 触发失效的会话 token；只用于确认没有并发新登录，不写日志。 */
        val expiredToken: String? = null,
        val showTimeDialog: Boolean = false,
        val showConfirm: Boolean = false,
        /** 真正发出过一次提交后置位；结果未知/超时也不得再次启用同一选择的确认。 */
        val reservationSubmitted: Boolean = false,
        // ── 按时段找（与按座位模式的状态严格分开）──────────────────────
        val seatMode: RoomSeatMode = RoomSeatMode.SEAT,
        val timeBegin: String? = null,
        val timeFinish: String? = null,
        val timeResult: LibraryTimeSearchResult? = null,
        val timeSelectedSeat: LibrarySeat? = null,
        val timeStartTimes: List<LibraryTimeOption> = emptyList(),
        val timeEndTimes: List<LibraryTimeOption> = emptyList(),
        val timeStart: LibraryTimeOption? = null,
        val timeStop: LibraryTimeOption? = null,
        val timeSelecting: Boolean = false,
        // ── 本机个人隐藏 ────────────────────────────────────────────────
        val hiddenSeatIds: Set<String> = emptySet(),
        val hiddenEntries: List<LibraryHiddenSeat> = emptyList(),
        val hiddenLoaded: Boolean = false,
        val hiddenBusy: Boolean = false,
        val hiddenError: String? = null,
        val showHiddenSheet: Boolean = false,
        val hiddenActionError: String? = null,
        val undoHidden: LibraryHiddenSeat? = null,
    )

    var state by mutableStateOf(initialState)
        private set
    private var filtersGeneration = 0L
    /** 正在读取筛选的会话 token；只用于避免同一会话重复发起。 */
    private var filtersInFlightToken: String? = null
    private var roomRequestGeneration = 0L
    private var timeRequestGeneration = 0L
    private var roomDetailRequestGeneration = 0L
    private var timeSearchGeneration = 0L
    private var hiddenGeneration = 0L
    private val hiddenStoreMutex = Mutex()

    /**
     * 进入选座页时调用：重新读取学校日期/馆区，避免跨日或学校刚开放次日预约后
     * 仍沿用旧列表。房间详情打开期间（如旋转重建）不打断当前房间。
     */
    fun ensureLoaded() {
        if (state.room != null) return
        val token = repo.session.value?.token
        // 只有同一会话的筛选请求仍在途时才跳过；房间查询或刷新按钮不在此列。
        if (token != null && filtersInFlightToken == token) return
        loadFilters()
    }

    /**
     * 进入页面、点「刷新」或筛选失败后重试时读取学校日期/馆区，再查询房间。
     *
     * 当前馆区/日期仍出现在新列表里就保留用户选择；否则回到学校返回的第一项，
     * 不自行推算日期或营业时间。一次调用只发一次 filters 请求。迟到的日期/房间
     * 响应按请求代次与会话 token 丢弃，不发布到已登出或已换号的界面。
     */
    fun loadFilters() {
        val requestToken = repo.session.value?.token
        val generation = ++filtersGeneration
        filtersInFlightToken = requestToken
        roomRequestGeneration++ // 旧筛选条件下的房间查询立即作废
        val initialLoad = state.filters == null
        state = state.copy(
            loading = true,
            error = null,
            rooms = emptyList(),
            room = null,
            layout = null,
            seat = null,
        ).clearTimeSelection()
        viewModelScope.launch {
            try {
                val filters = filtersLoader()
                if (generation != filtersGeneration) return@launch
                if (repo.session.value?.token != requestToken) {
                    // 会话已变化：旧会话的日期/馆区不得发布到新会话。
                    discardStaleCatalog()
                    return@launch
                }
                val currentBuilding = state.building
                val building = currentBuilding
                    ?.let { selected -> filters.buildings.firstOrNull { it.id == selected.id } }
                    ?: filters.buildings.first()
                val date = state.date?.takeIf { it in filters.dates } ?: filters.dates.first()
                val buildingChanged = currentBuilding?.id != building.id
                state = state.copy(
                    filters = filters,
                    building = building,
                    date = date,
                    floors = if (buildingChanged) emptyList() else state.floors,
                    selectedFloor = if (buildingChanged) null else state.selectedFloor,
                    loading = false,
                )
                if (initialLoad) refreshReservations()
                queryRooms()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (generation != filtersGeneration) return@launch
                // 当前会话过期（repo 已清会话）必须上报；换号后的旧请求过期只丢弃。
                val currentToken = repo.session.value?.token
                if (currentToken == requestToken ||
                    (e is LibrarySessionExpiredException && currentToken == null)
                ) {
                    fail(e, requestToken)
                } else {
                    discardStaleCatalog()
                }
            } finally {
                if (generation == filtersGeneration) filtersInFlightToken = null
            }
        }
    }

    /** 会话已换且没有更新的筛选请求时，不保留上一会话的日期/馆区展示。 */
    private fun discardStaleCatalog() {
        state = state.copy(
            filters = null,
            building = null,
            date = null,
            rooms = emptyList(),
            floors = emptyList(),
            selectedFloor = null,
            loading = false,
        )
    }

    fun selectBuilding(value: LibraryBuilding) {
        state = state.copy(
            building = value,
            rooms = emptyList(),
            floors = emptyList(),
            selectedFloor = null,
            room = null,
            layout = null,
            seat = null,
            error = null,
        ).clearTimeSelection()
        queryRooms()
    }

    fun selectDate(value: String) {
        state = state.copy(
            date = value,
            rooms = emptyList(),
            floors = emptyList(),
            selectedFloor = null,
            room = null,
            layout = null,
            seat = null,
            error = null,
        ).clearTimeSelection()
        queryRooms()
    }

    fun selectFloor(floor: Int?) {
        if (state.selectedFloor == floor) return
        state = state.copy(
            selectedFloor = floor,
            room = null,
            layout = null,
            seat = null,
        ).clearTimeSelection()
    }

    fun queryRooms() {
        val building = state.building ?: return
        val date = state.date ?: return
        val requestToken = repo.session.value?.token
        val generation = ++roomRequestGeneration
        state = state.copy(loading = true, error = null, rooms = emptyList(), room = null, layout = null, seat = null)
        viewModelScope.launch {
            try {
                val floors = runCatching { floorsLoader(building.id) }.getOrDefault(emptyList())
                val names = floors.associate { it.floorNum to it.floorName }
                val rooms = roomsLoader(building.id, date)
                    .map { if (it.floorName == null) it.copy(floorName = names[it.floor]) else it }
                    .sortedWith(compareBy({ it.floor }, { it.name }))
                if (!isRoomRequestCurrent(generation, building.id, date)) return@launch
                if (repo.session.value?.token != requestToken) {
                    discardStaleCatalog()
                    return@launch
                }
                state = state.copy(
                    rooms = rooms,
                    floors = floors,
                    selectedFloor = state.selectedFloor?.takeIf { floor ->
                        rooms.any { it.floor == floor }
                    },
                    loading = false,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (generation != roomRequestGeneration) return@launch
                // 当前会话过期（repo 已清会话）必须上报；换号后的旧请求过期只丢弃。
                val currentToken = repo.session.value?.token
                if (currentToken == requestToken ||
                    (e is LibrarySessionExpiredException && currentToken == null)
                ) {
                    fail(e, requestToken)
                } else {
                    discardStaleCatalog()
                }
            }
        }
    }

    /** 房间响应必须仍属于当前请求代次、馆区和日期；会话另在发布前核对。 */
    private fun isRoomRequestCurrent(
        generation: Long,
        buildingId: String,
        date: String,
    ): Boolean =
        generation == roomRequestGeneration &&
            state.building?.id == buildingId &&
            state.date == date

    fun openRoom(room: LibraryRoom) {
        val date = state.date ?: return
        val requestToken = repo.session.value?.token
        val generation = ++roomDetailRequestGeneration
        timeRequestGeneration++
        timeSearchGeneration++
        state = state.copy(
            loading = true,
            error = null,
            room = room,
            layout = null,
            seat = null,
            seatMode = RoomSeatMode.SEAT,
            timeBegin = null,
            timeFinish = null,
            hiddenSeatIds = emptySet(),
            hiddenEntries = emptyList(),
            hiddenLoaded = false,
            hiddenBusy = false,
            hiddenError = null,
            showHiddenSheet = false,
            hiddenActionError = null,
            undoHidden = null,
        ).clearTimeSelection()
        loadHiddenSeats()
        viewModelScope.launch {
            try {
                val layout = layoutLoader(room.roomId, date)
                if (generation != roomDetailRequestGeneration || state.room?.roomId != room.roomId) {
                    return@launch
                }
                state = state.copy(layout = layout, loading = false)
            } catch (e: Exception) {
                if (generation == roomDetailRequestGeneration) fail(e, requestToken)
            }
        }
    }

    fun chooseSeat(seat: LibrarySeat) {
        when {
            state.hiddenBusy -> {
                state = state.copy(
                    error = if (state.hiddenLoaded) {
                        "本机隐藏偏好正在更新，请稍后再选座"
                    } else {
                        "正在恢复本机隐藏偏好，请稍后再选座"
                    },
                )
                return
            }
            state.hiddenError != null -> {
                state = state.copy(error = "隐藏偏好未恢复，请重试后再选座")
                return
            }
            !state.hiddenLoaded -> {
                state = state.copy(error = "隐藏偏好未恢复，请重试后再选座")
                return
            }
            seat.id in state.hiddenSeatIds -> {
                state = state.copy(error = "该座位已在本机隐藏，可在隐藏列表中恢复")
                return
            }
            !seat.selectable -> return
        }
        val currentSeat = state.layout?.seats?.firstOrNull { it.id == seat.id && it.selectable } ?: return
        val date = state.date ?: return
        val requestToken = repo.session.value?.token
        val generation = ++timeRequestGeneration
        state = state.copy(
            loading = true,
            error = null,
            seat = currentSeat,
            startTimes = emptyList(),
            endTimes = emptyList(),
            start = null,
            end = null,
            showTimeDialog = false,
        )
        viewModelScope.launch {
            try {
                val starts = startTimesLoader(currentSeat.id, date)
                if (generation != timeRequestGeneration || state.seat?.id != currentSeat.id) return@launch
                state = state.copy(
                    startTimes = starts,
                    loading = false,
                    error = if (starts.isEmpty()) "该座位当天没有可预约时间" else null,
                )
            } catch (e: Exception) {
                if (generation == timeRequestGeneration) fail(e, requestToken)
            }
        }
    }

    fun closeRoom() {
        timeRequestGeneration++
        roomDetailRequestGeneration++
        hiddenGeneration++
        state = state.afterCloseRoom()
    }

    fun openTimeSheet() {
        val selectedSeat = state.seat ?: return
        if (state.hiddenLoaded && !state.hiddenBusy &&
            state.hiddenError == null && selectedSeat.id !in state.hiddenSeatIds
        ) {
            state = state.copy(showTimeDialog = true, showConfirm = false)
        }
    }

    fun chooseStart(option: LibraryTimeOption) {
        val date = state.date ?: return
        val seat = state.seat ?: return
        val requestToken = repo.session.value?.token
        val generation = ++timeRequestGeneration
        state = state.copy(
            loading = true,
            start = option,
            end = null,
            endTimes = emptyList(),
            error = null,
        )
        viewModelScope.launch {
            try {
                val ends = repo.endTimes(seat.id, date, option.id)
                if (generation != timeRequestGeneration ||
                    state.seat?.id != seat.id ||
                    state.start?.id != option.id
                ) {
                    return@launch
                }
                state = state.withStartOptions(option, ends)
            } catch (e: Exception) {
                if (generation == timeRequestGeneration) fail(e, requestToken)
            }
        }
    }

    fun chooseEnd(option: LibraryTimeOption) {
        if (state.start == null) return
        if (state.endTimes.none { it.id == option.id }) return
        state = state.copy(end = option, error = null)
    }

    fun closeTimeDialog() {
        state = state.copy(showTimeDialog = false, showConfirm = false)
    }

    internal fun currentShanghaiNow(): LocalDateTime = shanghaiNow()

    internal fun canConfirmSeatReservation(now: LocalDateTime? = null): Boolean =
        state.canConfirmReservation(now ?: shanghaiNow())

    internal fun seatTimeExpired(now: LocalDateTime? = null): Boolean =
        nowStartExpired(state.start, state.end, state.date, now ?: shanghaiNow())

    internal fun nowSeatRefreshDelayMillis(): Long? {
        if (state.seatMode != RoomSeatMode.SEAT) return null
        val start = state.start ?: return null
        val end = state.end ?: return null
        if (start !in state.startTimes || end !in state.endTimes) return null
        return seatNowRefreshDelayMillis(start, end, state.date, shanghaiNow())
    }

    fun requestReservation() {
        if (!canConfirmSeatReservation()) {
            state = state.copy(error = "所选座位或时段已不可用，请重新选择")
            return
        }
        state = state.copy(showConfirm = true)
    }

    fun dismissConfirm() {
        state = state.copy(showConfirm = false)
    }


    // ───────────────── 按时段找 ─────────────────

    /** 切换房间页两种模式；切模式清空另一模式的确认状态与时段结果。 */
    fun setSeatMode(mode: RoomSeatMode) {
        if (state.seatMode == mode) return
        timeSearchGeneration++      // 在途查询作废
        timeRequestGeneration++     // 在途选时作废
        state = state.copy(
            seatMode = mode,
            showTimeDialog = false,
            showConfirm = false,
            error = null,
            timeResult = null,
            timeSelectedSeat = null,
            timeStartTimes = emptyList(),
            timeEndTimes = emptyList(),
            timeStart = null,
            timeStop = null,
            timeSelecting = false,
        )
        if (mode == RoomSeatMode.TIME) loadHiddenSeats()
    }

    fun setTimeBegin(text: String) {
        onTimeInputChanged(begin = text, finish = state.timeFinish)
    }

    fun setTimeFinish(text: String) {
        onTimeInputChanged(begin = state.timeBegin, finish = text)
    }

    /** 时段变化：清空候选/选择/分页/确认状态，旧查询作废，不自动联网。 */
    private fun onTimeInputChanged(begin: String?, finish: String?) {
        timeSearchGeneration++
        timeRequestGeneration++
        state = state.copy(
            timeBegin = begin,
            timeFinish = finish,
            timeResult = null,
            timeSelectedSeat = null,
            timeStartTimes = emptyList(),
            timeEndTimes = emptyList(),
            timeStart = null,
            timeStop = null,
            timeSelecting = false,
            showConfirm = false,
            error = null,
        )
    }

    /** 点「查找座位」：只查当前房间一页；同一在途查询不重复发起。 */
    fun searchByTime() {
        val key = state.currentTimeSearchKey() ?: return
        val inFlight = state.timeResult
        if (inFlight?.querying == true && inFlight.key == key) return
        val generation = ++timeSearchGeneration
        val token = ops.sessionToken()
        val context = TimeQueryContext(generation, token, key)
        state = state.copy(
            timeResult = LibraryTimeSearchResult(key = key, querying = true),
            timeSelectedSeat = null,
            timeStartTimes = emptyList(),
            timeEndTimes = emptyList(),
            timeStart = null,
            timeStop = null,
            showConfirm = false,
            error = null,
        )
        loadTimePage(context, firstPage = true)
    }

    /** 点「加载更多」：按服务端分页前进；同一在途页不重复发起。 */
    fun loadMoreTime() {
        val current = state.timeResult ?: return
        val key = state.currentTimeSearchKey() ?: return
        if (current.key != key || current.querying || current.pageLimitReached) return
        if (!current.hasMore && !current.partialFailure) return
        val generation = timeSearchGeneration
        val token = ops.sessionToken()
        val context = TimeQueryContext(generation, token, key)
        state = state.copy(
            timeResult = current.copy(querying = true, partialFailure = false, failureMessage = null),
        )
        loadTimePage(context, firstPage = false)
    }

    /**
     * 「重试」：首屏失败重新查找（page 1），下一页失败/不前进重新发出当前合法页。
     * 不是空操作 —— 两种情况都会真正走 [loadTimePage]。
     */
    fun retryTime() {
        val current = state.timeResult ?: return
        if (current.key != state.currentTimeSearchKey()) return
        if (current.failed) {
            searchByTime()
        } else {
            loadMoreTime()
        }
    }

    private fun loadTimePage(context: TimeQueryContext, firstPage: Boolean) {
        val page = if (firstPage) 1 else state.timeResult?.nextPage ?: return
        viewModelScope.launch {
            try {
                val result = ops.timeSearchSeats(
                    key = context.key,
                    page = page,
                    batch = TIME_SEARCH_BATCH,
                ) { isTimeContextCurrent(context) }
                if (!isTimeContextCurrent(context)) return@launch
                val merged = if (firstPage) {
                    foldTimePage(
                        LibraryTimeSearchResult(key = context.key),
                        result,
                        page,
                    ).copy(querying = false)
                } else {
                    foldTimePage(
                        state.timeResult ?: LibraryTimeSearchResult(key = context.key),
                        result,
                        page,
                    ).copy(querying = false)
                }
                state = state.copy(timeResult = merged)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!isTimeContextCurrent(context)) return@launch
                if (e is LibrarySessionExpiredException) {
                    fail(e, context.token)
                    return@launch
                }
                val message = (e as? LibrarySeatException)?.message ?: "查询失败"
                state = state.copy(
                    timeResult = if (firstPage) {
                        LibraryTimeSearchResult(key = context.key).asFirstPageFailure(message)
                    } else {
                        (state.timeResult ?: LibraryTimeSearchResult(key = context.key))
                            .asNextPageFailure()
                    },
                )
            }
        }
    }

    private fun isTimeContextCurrent(context: TimeQueryContext): Boolean =
        state.seatMode == RoomSeatMode.TIME &&
            context.isCurrent(
                timeSearchGeneration,
                ops.sessionToken(),
                state.currentTimeSearchKey(),
            )

    /** 选中一个区间候选：调官方 startTimes/endTimes 匹配 HH:mm，只用原始 id。 */
    fun selectTimeCandidate(seat: LibrarySeat) {
        if (!state.hiddenLoaded || state.hiddenBusy || state.hiddenError != null) {
            state = state.copy(error = "隐藏偏好未恢复，请重试后再选座")
            return
        }
        if (!seat.timeSelectable) return
        val key = state.currentTimeSearchKey() ?: return
        val result = state.timeResult ?: return
        if (result.key != key || result.seats.none { it.id == seat.id }) return
        if (seat.id in state.hiddenSeatIds) return
        val generation = ++timeRequestGeneration
        val token = ops.sessionToken()
        state = state.copy(
            timeSelecting = true,
            timeSelectedSeat = seat,
            timeStartTimes = emptyList(),
            timeEndTimes = emptyList(),
            timeStart = null,
            timeStop = null,
            showConfirm = false,
            error = null,
        )
        viewModelScope.launch {
            try {
                val starts = ops.startTimes(seat.id, key.date)
                val start = matchOfficialTime(starts, key.beginText)
                    ?: throw LibrarySeatException("该座位时段已变化，请重新查找")
                val ends = ops.endTimes(seat.id, key.date, start.id)
                val stop = matchOfficialTime(ends, key.endText)
                    ?: throw LibrarySeatException("该座位时段已变化，请重新查找")
                // 迟到响应：代次/token/完整键/模式/所选座位任一变化都不得恢复确认。
                if (generation != timeRequestGeneration ||
                    ops.sessionToken() != token ||
                    state.currentTimeSearchKey() != key ||
                    state.seatMode != RoomSeatMode.TIME ||
                    state.timeSelectedSeat?.id != seat.id ||
                    seat.id in state.hiddenSeatIds
                ) {
                    return@launch
                }
                state = state.copy(
                    timeSelecting = false,
                    timeStartTimes = starts,
                    timeEndTimes = ends,
                    timeStart = start,
                    timeStop = stop,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (generation != timeRequestGeneration) return@launch
                if (e is LibrarySessionExpiredException) {
                    fail(e, token)
                    return@launch
                }
                state = state.copy(
                    timeSelecting = false,
                    timeSelectedSeat = null,
                    timeStartTimes = emptyList(),
                    timeEndTimes = emptyList(),
                    timeStart = null,
                    timeStop = null,
                    error = (e as? LibrarySeatException)?.message ?: "该座位时段已变化，请重新查找",
                )
            }
        }
    }

    fun requestTimeReservation() {
        if (state.reservationSubmitted) return
        if (!state.hiddenLoaded || state.hiddenBusy || state.hiddenError != null ||
            !state.canConfirmTimeReservation()
        ) {
            state = state.copy(error = "所选座位或时段已变化，请重新查找")
            return
        }
        state = state.copy(showConfirm = true)
    }

    /**
     * 按时段模式最终提交。防重由两层保证：
     *  - 会话范围 repository 闩（[LibraryReservationRequest]）阻止真正再次 POST；
     *  - [reservationSubmitted] UI 状态阻止再次显示可确认。
     * 关闭重进 / 切模式 / 重建 ViewModel 只要 repository 仍是同一会话，就不能绕过。
     * POST 前的验证码/CAPTCHA 不算已发送，不置 submitted，正常网页回退仍可再试。
     */
    fun confirmTimeReservation() {
        if (state.reservationSubmitted) return
        if (!state.hiddenLoaded || state.hiddenBusy || state.hiddenError != null ||
            !state.canConfirmTimeReservation()
        ) {
            state = state.copy(showConfirm = false, error = "所选座位或时段已变化，请重新查找")
            return
        }
        val key = state.currentTimeSearchKey() ?: return
        val seat = state.timeSelectedSeat ?: return
        val start = state.timeStart ?: return
        val stop = state.timeStop ?: return
        submitReservation(
            context = ReservationContext(
                token = ops.sessionToken(),
                date = key.date,
                seatId = seat.id,
                seatName = seat.name,
                startId = start.id,
                endId = stop.id,
                startValue = start.value,
                endValue = stop.value,
                buildingId = key.buildingId,
                roomId = key.roomId,
            ),
            mode = RoomSeatMode.TIME,
        )
    }

    /** 按座位模式最终提交，复用同一防重闩与响应校验。 */
    fun confirmReservation() {
        if (state.reservationSubmitted) return
        if (!canConfirmSeatReservation()) {
            state = state.copy(showConfirm = false, error = "所选座位或时段已不可用，请重新选择")
            return
        }
        val date = state.date ?: return
        val seat = state.seat ?: return
        val start = state.start ?: return
        val end = state.end ?: return
        submitReservation(
            context = ReservationContext(
                token = ops.sessionToken(),
                date = date,
                seatId = seat.id,
                seatName = seat.name,
                startId = start.id,
                endId = end.id,
                startValue = start.value,
                endValue = end.value,
                buildingId = state.building?.id,
                roomId = state.room?.roomId,
            ),
            mode = RoomSeatMode.SEAT,
        )
    }

    /** 一次提交的完整上下文；迟到响应据此核对账号/会话/房间，不写新房间/新账号。 */
    private data class ReservationContext(
        val token: String?,
        val date: String,
        val seatId: String,
        val seatName: String,
        val startId: String,
        val endId: String,
        val startValue: String,
        val endValue: String,
        val buildingId: String?,
        val roomId: String?,
    )

    private var reservationSubmitting = false

    private fun submitReservation(context: ReservationContext, mode: RoomSeatMode) {
        if (reservationSubmitting) return
        reservationSubmitting = true
        val beforeIds = state.reservations.map { it.id }.toSet()
        viewModelScope.launch {
            if (!isReservationContextCurrent(context, mode)) return@launch
            // 请求与最终状态分开：请求失败/超时也不等于「没预约上」，先查询核对再下结论。
            val attempt = try {
                ops.reserve(context.date, context.seatId, context.startId, context.endId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!isReservationContextCurrent(context, mode)) return@launch
                if (e is LibrarySessionExpiredException) {
                    // 会话失效：不能确定是否发出，但 repository 闩已按当前会话登记；
                    // 只做失效处理，不重提。
                    fail(e, context.token)
                    return@launch
                }
                if (e is LibraryReservationDuplicateException) {
                    // 防重闩拒绝：确认这不是新发出请求，保持 UI 不可再确认。
                    state = state.copy(
                        loading = false,
                        showConfirm = false,
                        reservationSubmitted = true,
                        error = e.message ?: "这次预约已提交，请勿重复提交。",
                    )
                    return@launch
                }
                if (e is LibraryReservationPreflightFailedException) {
                    // POST 前验证失败：没有发出提交，不置 submitted，网页回退仍可再试。
                    state = state.copy(
                        loading = false,
                        showConfirm = false,
                        error = e.message ?: "提交前验证失败，请在学校页面预约。",
                    )
                    return@launch
                }
                if (e is LibraryReservationContextStaleException) {
                    // 提交前/提交时会话已变化：本次整体中止，没有发出 POST；
                    // 不占新会话防重键、不清新账号会话、不冒充已发送。
                    state = state.copy(
                        loading = false,
                        showConfirm = false,
                        error = e.message ?: "登录状态已变化，请重新确认后再试。",
                    )
                    return@launch
                }
                // 其它异常（含超时/未知）：结果未知，已尝试发出或可能发出，登记为已提交。
                state = state.copy(loading = true, error = null, notice = null,
                    showConfirm = false, reservationSubmitted = true)
                checkReservationsAfterAttempt(context, mode, beforeIds, e)
                return@launch
            }
            if (!isReservationContextCurrent(context, mode)) return@launch
            when (attempt) {
                LibraryReservationAttempt.NOT_SENT -> {
                    // POST 前验证/CAPTCHA 拒绝：不算已发送，不影响正常网页回退，
                    // 也不置 reservationSubmitted。
                    state = state.copy(
                        loading = false,
                        showConfirm = false,
                        error = "需要验证码或学校未允许本次提交，请在学校页面预约。",
                    )
                }
                LibraryReservationAttempt.SENT -> {
                    state = state.copy(loading = true, error = null, notice = null,
                        showConfirm = false, reservationSubmitted = true)
                    checkReservationsAfterAttempt(context, mode, beforeIds, null)
                }
            }
        }.invokeOnCompletion { reservationSubmitting = false }
    }

    private fun isReservationContextCurrent(context: ReservationContext, mode: RoomSeatMode): Boolean =
        ops.sessionToken() == context.token && state.building?.id == context.buildingId &&
            state.room?.roomId == context.roomId && state.date == context.date &&
            state.seatMode == mode && when (mode) {
                RoomSeatMode.TIME -> state.timeSelectedSeat?.id == context.seatId &&
                    state.timeBegin == context.startValue && state.timeFinish == context.endValue
                RoomSeatMode.SEAT -> state.seat?.id == context.seatId &&
                    state.start?.id == context.startId && state.end?.id == context.endId
            }

    /** 提交后核对「我的预约」；迟到/新账号/新房间响应不得写回状态。 */
    private suspend fun checkReservationsAfterAttempt(
        context: ReservationContext,
        mode: RoomSeatMode,
        beforeIds: Set<String>,
        requestError: Throwable?,
    ) {
        val checked = try {
            Result.success(ops.myReservations())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
        // 核对响应迟到：会话/房间/模式已变就丢弃，不写新上下文。
        if (!isReservationContextCurrent(context, mode)) return
        checked.onSuccess { list ->
            val current = activeReservations(list)
            val matched = current.firstOrNull { it.id !in beforeIds }?.takeIf {
                LibraryReservationMatch.matches(
                    it, context.date, context.startValue, context.endValue, context.seatName,
                )
            }
            val legacyMatchWithoutNewId = current.firstOrNull {
                it.id in beforeIds && LibraryReservationMatch.matches(
                    it, context.date, context.startValue, context.endValue, context.seatName,
                )
            }
            val notice = when {
                matched != null ->
                    "预约成功，已在“我的预约”中核对到该座位与完整时段（记录 ${matched.id}）。"
                legacyMatchWithoutNewId != null ->
                    "学校已接受请求，但“我的预约”里只有同步前就存在的记录，不能证明本次预约成功；请刷新核对，不要重复提交。"
                requestError != null ->
                    "预约请求结果不确定（${requestError.friendly()}），核对后也没有看到新记录；请先刷新核对，不要重复提交。"
                else ->
                    "学校已接受预约请求，但“我的预约”暂未出现新记录；结果待核对，请刷新，不要重复提交。"
            }
            state = state.copy(
                loading = false,
                reservations = current,
                reservationsUpdatedAt = System.currentTimeMillis(),
                reservationsError = null,
                notice = notice,
            )
        }.onFailure { error ->
            state = state.copy(
                loading = false,
                notice = if (requestError == null) {
                    "预约请求已提交，但核对“我的预约”失败（${error.friendly()}）；结果待确认，请稍后刷新，不要重复提交。"
                } else {
                    "预约请求与核对都没有成功（${requestError.friendly()}）；结果不确定，请先刷新核对，不要重复提交。"
                },
            )
        }
    }

    // ───────────────── 本机个人隐藏 ─────────────────

    /**
     * 读取当前房间隐藏名单：只做一次 [LibraryHiddenSeatsStore.entries] 读取，
     * ids 由同一次结果派生，避免两份快照不一致。响应校验房间+代次，旧房间响应
     * 不污染新房间。
     */
    private fun loadHiddenSeats() {
        if (state.hiddenBusy) return
        val buildingId = state.building?.id
        val roomId = state.room?.roomId
        if (buildingId == null || roomId == null) {
            state = state.copy(
                hiddenLoaded = false,
                hiddenBusy = false,
                hiddenError = "当前房间信息不完整，无法恢复隐藏偏好",
            )
            return
        }
        val generation = ++hiddenGeneration
        state = state.copy(hiddenBusy = true, hiddenLoaded = false, hiddenError = null)
        viewModelScope.launch {
            hiddenStoreMutex.lock()
            try {
                if (!isHiddenContextCurrent(generation, buildingId, roomId)) return@launch
                val entries = hiddenSeatsStore.entries(buildingId, roomId)
                if (!isHiddenContextCurrent(generation, buildingId, roomId)) return@launch
                publishHiddenEntries(entries)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isHiddenContextCurrent(generation, buildingId, roomId)) {
                    state = state.copy(
                        hiddenLoaded = false,
                        hiddenBusy = false,
                        hiddenError = "隐藏名单读取失败",
                    )
                }
            } finally {
                hiddenStoreMutex.unlock()
            }
        }
    }

    private fun publishHiddenEntries(
        entries: List<LibraryHiddenSeat>,
        updateUndo: (LibraryHiddenSeat?) -> LibraryHiddenSeat? = { it },
    ) {
        val hiddenIds = entries.mapTo(linkedSetOf()) { it.seatId }
        val selectedSeatHidden = state.seat?.id?.let { it in hiddenIds } == true
        val selectedTimeSeatHidden = state.timeSelectedSeat?.id?.let { it in hiddenIds } == true
        if (selectedSeatHidden || selectedTimeSeatHidden) timeRequestGeneration++
        state = state.copy(
            hiddenSeatIds = hiddenIds,
            hiddenEntries = entries,
            hiddenLoaded = true,
            hiddenBusy = false,
            hiddenError = null,
            seat = state.seat.takeUnless { selectedSeatHidden },
            startTimes = if (selectedSeatHidden) emptyList() else state.startTimes,
            endTimes = if (selectedSeatHidden) emptyList() else state.endTimes,
            start = if (selectedSeatHidden) null else state.start,
            end = if (selectedSeatHidden) null else state.end,
            showTimeDialog = if (selectedSeatHidden) false else state.showTimeDialog,
            timeSelectedSeat = state.timeSelectedSeat.takeUnless { selectedTimeSeatHidden },
            timeStartTimes = if (selectedTimeSeatHidden) emptyList() else state.timeStartTimes,
            timeEndTimes = if (selectedTimeSeatHidden) emptyList() else state.timeEndTimes,
            timeStart = if (selectedTimeSeatHidden) null else state.timeStart,
            timeStop = if (selectedTimeSeatHidden) null else state.timeStop,
            timeSelecting = if (selectedTimeSeatHidden) false else state.timeSelecting,
            showConfirm = if (selectedSeatHidden || selectedTimeSeatHidden) false else state.showConfirm,
            undoHidden = updateUndo(state.undoHidden),
            error = null,
        )
    }

    private fun performHiddenWrite(
        buildingId: String,
        roomId: String,
        mutation: suspend () -> Boolean,
        beforeWrite: (UiState) -> UiState = { it },
        updateUndo: (LibraryHiddenSeat?) -> LibraryHiddenSeat? = { it },
    ) {
        if (state.hiddenBusy) return
        val generation = ++hiddenGeneration
        state = beforeWrite(state).copy(
            hiddenBusy = true,
            hiddenActionError = null,
            hiddenError = null,
            error = null,
        )
        viewModelScope.launch {
            hiddenStoreMutex.lock()
            try {
                if (!mutation()) error("hidden preference write failed")
                val entries = hiddenSeatsStore.entries(buildingId, roomId)
                if (!isHiddenContextCurrent(generation, buildingId, roomId)) return@launch
                publishHiddenEntries(entries, updateUndo)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isHiddenContextCurrent(generation, buildingId, roomId)) {
                    state = state.copy(
                        hiddenBusy = false,
                        hiddenLoaded = false,
                        hiddenError = "隐藏名单保存失败，请重试恢复",
                        hiddenActionError = "保存失败，请重试",
                    )
                }
            } finally {
                hiddenStoreMutex.unlock()
            }
        }
    }

    fun retryHiddenSeats() {
        loadHiddenSeats()
    }

    private fun isHiddenContextCurrent(generation: Long, buildingId: String, roomId: String): Boolean =
        generation == hiddenGeneration &&
            state.building?.id == buildingId &&
            state.room?.roomId == roomId

    fun hideSeat(seat: LibrarySeat) {
        if (state.hiddenBusy) {
            state = state.copy(error = "本机隐藏偏好正在更新，请稍后再隐藏")
            return
        }
        if (!state.hiddenLoaded || state.hiddenError != null) {
            state = state.copy(error = "隐藏偏好未恢复，请重试后再隐藏")
            return
        }
        val buildingId = state.building?.id ?: return
        val roomId = state.room?.roomId ?: return
        val entry = LibraryHiddenSeat(
            system = LibraryHiddenSeat.SYSTEM_LIBSEAT,
            buildingId = buildingId,
            roomId = roomId,
            seatId = seat.id,
            nameSnapshot = seat.name,
        )
        // 在写入前立即清掉选中状态；performHiddenWrite 同步置忙，
        // 直到持久化并重读房间名单完成后才允许再次选座或确认。
        timeRequestGeneration++
        performHiddenWrite(
            buildingId = buildingId,
            roomId = roomId,
            mutation = { hiddenSeatsStore.hide(entry) },
            beforeWrite = { current ->
                val selectedSeat = current.seat?.id == seat.id
                current.copy(
                    timeSelectedSeat = current.timeSelectedSeat?.takeUnless { it.id == seat.id },
                    seat = current.seat?.takeUnless { it.id == seat.id },
                    startTimes = if (selectedSeat) emptyList() else current.startTimes,
                    endTimes = if (selectedSeat) emptyList() else current.endTimes,
                    start = if (selectedSeat) null else current.start,
                    end = if (selectedSeat) null else current.end,
                    showTimeDialog = if (selectedSeat) false else current.showTimeDialog,
                    showConfirm = false,
                    timeStartTimes = emptyList(),
                    timeEndTimes = emptyList(),
                    timeStart = null,
                    timeStop = null,
                    timeSelecting = false,
                )
            },
            updateUndo = { entry },
        )
    }

    fun undoHide() {
        if (state.hiddenBusy) {
            state = state.copy(hiddenActionError = "隐藏名单正在更新，请稍后再撤销")
            return
        }
        if (!state.hiddenLoaded || state.hiddenError != null) return
        val entry = state.undoHidden ?: return
        if (state.building?.id != entry.buildingId || state.room?.roomId != entry.roomId) return
        performHiddenWrite(
            buildingId = entry.buildingId,
            roomId = entry.roomId,
            mutation = { hiddenSeatsStore.restore(entry.buildingId, entry.roomId, entry.seatId) },
            updateUndo = { null },
        )
    }

    fun clearUndoHide() {
        state = state.copy(undoHidden = null)
    }

    fun openHiddenSheet() {
        state = state.copy(showHiddenSheet = true)
        if (!state.hiddenBusy) loadHiddenSeats()
    }

    fun closeHiddenSheet() {
        state = state.copy(showHiddenSheet = false)
    }

    fun restoreHidden(seatId: String) {
        if (!state.hiddenLoaded || state.hiddenBusy || state.hiddenError != null) return
        val buildingId = state.building?.id ?: return
        val roomId = state.room?.roomId ?: return
        performHiddenWrite(
            buildingId = buildingId,
            roomId = roomId,
            mutation = { hiddenSeatsStore.restore(buildingId, roomId, seatId) },
            updateUndo = { undo -> undo?.takeUnless { it.seatId == seatId } },
        )
    }

    fun restoreAllHidden() {
        if (!state.hiddenLoaded || state.hiddenBusy || state.hiddenError != null) return
        val buildingId = state.building?.id ?: return
        val roomId = state.room?.roomId ?: return
        performHiddenWrite(
            buildingId = buildingId,
            roomId = roomId,
            mutation = { hiddenSeatsStore.restoreAll(buildingId, roomId) },
            updateUndo = { null },
        )
    }

    fun clearHiddenActionError() {
        state = state.copy(hiddenActionError = null)
    }


    fun refreshReservations() {
        if (state.reservationsBusy) return
        val requestToken = repo.session.value?.token
        state = state.copy(reservationsBusy = true)
        viewModelScope.launch {
            loadReservations(requestToken)
            state = state.copy(reservationsBusy = false)
        }
    }

    /** 读取“我的预约”。失败时保留上一次已确认的记录，只标记“刷新失败 + 旧数据时间”。 */
    private suspend fun loadReservations(requestToken: String?) {
        try {
            val list = ops.myReservations()
            state = state.copy(
                reservations = activeReservations(list),
                reservationsUpdatedAt = System.currentTimeMillis(),
                reservationsError = null,
                pendingCancelIds = state.pendingCancelIds.intersect(activeReservations(list).map { it.id }.toSet()),
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is LibrarySessionExpiredException) {
                state = state.copy(
                    sessionExpired = true,
                    expiredToken = requestToken,
                )
                return
            }
            state = state.copy(
                reservationsError = "刷新“我的预约”失败：${e.friendly()}。" +
                    "下面仍是上一次成功读取的记录" +
                    (state.reservationsUpdatedAt?.let { "（${timeLabel(it)}）" } ?: "") +
                    "，不代表当前状态。",
            )
        }
    }

    fun cancel(reservation: LibraryReservation) {
        val requestToken = repo.session.value?.token
        state = state.copy(
            loading = true,
            error = null,
            notice = null,
            pendingCancelIds = state.pendingCancelIds + reservation.id,
        )
        viewModelScope.launch {
            val requestError = try {
                repo.cancel(reservation.id)
                null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                e
            }
            if (requestError is LibrarySessionExpiredException) {
                fail(requestError, requestToken)
                return@launch
            }
            // 取消请求返回只说明“学校收到”，最终状态必须再查一次。
            val checked = runCatching { repo.myReservations() }
            checked.onSuccess { list ->
                val current = activeReservations(list)
                val stillThere = current.any { it.id == reservation.id }
                state = state.copy(
                    loading = false,
                    reservations = current,
                    reservationsUpdatedAt = System.currentTimeMillis(),
                    reservationsError = null,
                    pendingCancelIds = if (stillThere) {
                        state.pendingCancelIds // 仍显示 = 结果未确认，保留“待确认”标记
                    } else {
                        state.pendingCancelIds - reservation.id
                    },
                    notice = when {
                        !stillThere && requestError == null ->
                            "取消已由学校确认，该记录不再出现在“我的预约”中。"
                        !stillThere ->
                            "取消请求返回不确定（${requestError?.friendly()}），但核对后记录已不在“我的预约”中。"
                        requestError == null ->
                            "取消请求已提交，但学校仍返回该预约；结果待确认，请稍后刷新，不会自动重试。"
                        else ->
                            "取消请求结果不确定（${requestError.friendly()}），学校仍返回该预约；请刷新核对，不会自动重试。"
                    },
                )
            }.onFailure { error ->
                // 关键：核对失败时不清空列表，也不能把“没读到”当成“已取消”。
                state = state.copy(
                    loading = false,
                    reservationsError = "取消请求已提交，但核对最终状态失败：${error.friendly()}。" +
                        "列表仍是取消前的记录；请稍后刷新，不会自动重复提交。",
                    notice = "该预约标记为“待确认”：请求已发出，最终状态尚未核对。",
                )
            }
        }
    }

    private fun activeReservations(list: List<LibraryReservation>) =
        list.filter { it.status == "RESERVE" || it.status == "CHECK_IN" || it.status == "AWAY" }

    private fun timeLabel(epochMs: Long): String {
        val time = java.time.Instant.ofEpochMilli(epochMs)
            .atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        return "%02d:%02d".format(time.hour, time.minute)
    }

    private fun Throwable.friendly(): String = when (this) {
        is LibrarySeatException -> message ?: "学校服务异常"
        else -> message ?: javaClass.simpleName
    }

    /** 退出图书馆时清理本业务 token 及默认 WebView Cookie。 */
    fun logout() {
        repo.clearSession()
        logoutCleanup()
        resetAfterLogout()
    }

    /** Service 已按 token/锁确认并清理后，只重置本 ViewModel 的展示状态。 */
    fun resetAfterLogout() {
        // 登出/换号后所有在途读取都不得再写回。
        filtersGeneration++
        filtersInFlightToken = null
        roomRequestGeneration++
        roomDetailRequestGeneration++
        timeRequestGeneration++
        timeSearchGeneration++
        hiddenGeneration++
        state = UiState()
    }

    fun clearError() {
        state = state.copy(error = null)
    }

    fun clearNotice() {
        state = state.copy(notice = null)
    }

    private fun fail(e: Exception, requestToken: String?) {
        if (e is CancellationException) throw e
        val message = when (e) {
            is LibrarySessionExpiredException -> {
                state = state.copy(
                    sessionExpired = true,
                    expiredToken = requestToken,
                )
                e.message
            }
            is LibraryCaptchaRequiredException -> e.message
            is LibrarySeatException -> e.message
            else -> e.message ?: "图书馆服务查询失败，请稍后重试"
        }
        state = state.copy(loading = false, error = message)
    }
}
