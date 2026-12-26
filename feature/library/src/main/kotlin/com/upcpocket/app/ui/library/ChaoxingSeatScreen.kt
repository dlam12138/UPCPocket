package com.upcpocket.app.ui.library

import com.upcpocket.app.ui.icons.CampusIcons
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.upcpocket.app.ui.components.GlassDropdownMenu as DropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem as DropdownMenuItem
import com.upcpocket.app.ui.components.GlassSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Button
import com.upcpocket.app.ui.components.CampusRetainedWindow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.ui.components.GlassModalBottomSheet as ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.upcpocket.app.ui.components.GlassSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.upcpocket.app.data.chaoxing.ChaoxingSeatKind
import com.upcpocket.app.data.chaoxing.ChaoxingSeatPlace
import com.upcpocket.app.data.chaoxing.ChaoxingSeatRoom
import com.upcpocket.app.data.chaoxing.ChaoxingSeatRoomDetail
import com.upcpocket.app.data.upc.UpcOfficialEntryLinks
import com.upcpocket.app.data.prefs.LibraryHiddenSeatsStore
import com.upcpocket.app.library.ChaoxingAuthFailure
import com.upcpocket.app.library.ChaoxingLoginResult
import com.upcpocket.app.library.ChaoxingService
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.glassPane
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.horizontalScrollEdgeFade
import com.upcpocket.app.ui.components.tabularNums
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChaoxingSeatScreen(
    service: ChaoxingService,
    hiddenSeatsStore: LibraryHiddenSeatsStore,
    initialKind: ChaoxingSeatKind = ChaoxingSeatKind.SEAT,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val session by service.session.collectAsStateWithLifecycle()
    val vm: ChaoxingSeatViewModel = viewModel(
        factory = ChaoxingSeatViewModel.factory(service, initialKind, hiddenSeatsStore),
    )
    val observedState by vm.state.collectAsStateWithLifecycle()
    val state = observedState
    val context = LocalContext.current
    val accountState by service.accountState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var autoLoginBusy by remember { mutableStateOf(false) }
    var autoLoginError by remember { mutableStateOf<String?>(null) }
    val canAutoLogin = accountState.isCredentialSaved && service.hasSavedAccount()

    if (state.detail != null) {
        ChaoxingSeatDetailPage(
            state = state,
            vm = vm,
            onExit = vm::closeRoom,
            onOpenOfficial = {
                // 需要安全验证时走应用内网页完成验证并预约（与提交后“完成验证”同一入口）；
                // 不需要验证时打开学校官方页（只读查看/记录）。
                if (state.interactionRequired || state.detail?.needVerify == true) onOpenLogin()
                else openChaoxingOfficial(context, state.officialUrl)
            },
        )
        return
    }

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Column {
                        Text("超星座位")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(contentType = "filters") {
                ChaoxingFilterPanel(
                    state = state,
                    onKind = vm::selectKind,
                    onDate = vm::selectDate,
                )
            }
            if (session == null) {
                item(contentType = "login_gate") {
                    GlassCard {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("登录后查看座位", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (canAutoLogin) {
                                com.upcpocket.app.ui.components.CampusButton(
                                    onClick = {
                                        if (autoLoginBusy) return@CampusButton
                                        autoLoginBusy = true
                                        autoLoginError = null
                                        scope.launch {
                                            try {
                                                when (val result = service.loginWithSavedAccount()) {
                                                    ChaoxingLoginResult.Success -> autoLoginBusy = false
                                                    is ChaoxingLoginResult.Failure -> {
                                                        autoLoginBusy = false
                                                        autoLoginError = chaoxingLoginMessage(result.reason)
                                                        if (result.reason == ChaoxingAuthFailure.INTERACTION_REQUIRED) {
                                                            onOpenLogin()
                                                        }
                                                    }
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Exception) {
                                                autoLoginBusy = false
                                                autoLoginError = "登录失败，请用网页登录。"
                                            }
                                        }
                                    },
                                    enabled = !autoLoginBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        if (autoLoginBusy) "正在登录…" else "用已保存账号登录",
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.upcpocket.app.ui.components.CampusOutlinedButton(onClick = onOpenLogin, enabled = !autoLoginBusy) {
                                    Text("网页登录")
                                }
                                com.upcpocket.app.ui.components.CampusOutlinedButton(onClick = { openChaoxingOfficial(context, state.officialUrl) }) {
                                    Text("学校页面")
                                }
                            }
                            autoLoginError?.let {
                                Text(
                                    it,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            } else {
                if (state.busy) item(contentType = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.error?.let { message ->
                    item(contentType = "error") {
                        CompactNotice("暂时无法读取", message)
                        com.upcpocket.app.ui.components.CampusTextButton(onClick = vm::refresh, enabled = !state.busy) { Text("重试") }
                    }
                }
                if (state.detailBusy) {
                    item(contentType = "detail_loading") {
                        Row(
                            Modifier.fillMaxWidth().padding(20.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) { CircularProgressIndicator() }
                    }
                }
                item(contentType = "area_summary") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "区域",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${state.rooms.size} 个 · ${shortChaoxingDate(state.selectedDate)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(onClick = vm::refresh, enabled = !state.busy) {
                            Icon(CampusIcons.Filled.Refresh, contentDescription = "刷新区域")
                        }
                    }
                }
                if (!state.busy && state.error == null && state.rooms.isEmpty()) {
                    item(contentType = "empty") {
                        CompactNotice(
                            "没有区域",
                            "换个日期再试；这不代表有座。",
                        )
                    }
                }
                items(state.rooms, key = { it.id }, contentType = { "area" }) { room ->
                    ChaoxingAreaRow(
                        room = room,
                        selectedDate = state.selectedDate,
                        onClick = { vm.openRoom(room) },
                    )
                }
                item(contentType = "official_page") {
                    com.upcpocket.app.ui.components.CampusOutlinedButton(
                        onClick = { openChaoxingOfficial(context, state.officialUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(CampusIcons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("学校预约页")
                    }
                }
                item(contentType = "reservation_note") {
                    Text(
                        "可提交预约；签到在学校页面完成。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ChaoxingFilterPanel(
    state: ChaoxingSeatUiState,
    onKind: (ChaoxingSeatKind) -> Unit,
    onDate: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .glassPane(RoundedCornerShape(18.dp), MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "校区",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val kindScroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(kindScroll)
                .horizontalScroll(kindScroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChaoxingSeatKind.entries.forEach { kind ->
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = state.kind == kind,
                    onClick = { onKind(kind) },
                    enabled = !state.busy,
                    label = { Text(kind.campusLabel) },
                )
            }
        }
        Text(
            "日期",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val dateScroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(dateScroll)
                .horizontalScroll(dateScroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.dates.forEach { date ->
                com.upcpocket.app.ui.components.CampusFilterChip(
                    selected = state.selectedDate == date,
                    onClick = { onDate(date) },
                    enabled = !state.busy,
                    label = { Text(shortChaoxingDate(date)) },
                )
            }
        }
    }
}

@Composable
internal fun ChaoxingAreaRow(
    room: ChaoxingSeatRoom,
    selectedDate: String,
    onClick: () -> Unit,
) {
    val free = room.usedCount?.let { (room.capacity - it).coerceAtLeast(0) }
    val occupancy = free?.let { if (room.capacity > 0) it.toFloat() / room.capacity else null }
    val full = free == 0
    val statusText = when {
        free == null -> "待查询"
        free == 0 -> "无余座"
        else -> "余 $free 座"
    }
    GlassCard(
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
                        containerColor = when {
                            full -> MaterialTheme.colorScheme.errorContainer
                            free == null -> MaterialTheme.colorScheme.surfaceContainerHighest
                            else -> MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = when {
                            full -> MaterialTheme.colorScheme.onErrorContainer
                            free == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
                Text(
                    "${formatMinute(room.startMinute)}–${formatMinute(room.endMinute)} · 共 ${room.capacity} 座",
                    style = MaterialTheme.typography.bodySmall.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                chaoxingAvailability(room, selectedDate)?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                occupancy?.let { value ->
                    LinearProgressIndicator(
                        progress = { value },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                        color = if (full) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
            Icon(
                CampusIcons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ChaoxingSeatDetailPage(
    state: ChaoxingSeatUiState, vm: ChaoxingSeatViewModel,
    onExit: () -> Unit, onOpenOfficial: () -> Unit,
) {
    ChaoxingSeatDetailContent(state, onExit, onOpenOfficial,
        vm::setSeatMode, vm::selectStart, vm::selectEnd, vm::searchSeats, vm::selectSeat,
        vm::hideSeat, vm::openHiddenSheet, vm::closeHiddenSheet, vm::restoreHidden,
        vm::restoreAllHidden, vm::reserveSelected, vm::clearHiddenNotice, vm::reloadHidden)
}

/** Production detail UI; debug screenshots invoke this exact component with synthetic state. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChaoxingSeatDetailContent(
    state: ChaoxingSeatUiState,
    onExit: () -> Unit, onOpenOfficial: () -> Unit,
    onMode: (RoomSeatMode) -> Unit, onStart: (Int) -> Unit, onEnd: (Int) -> Unit,
    onSearch: () -> Unit, onSelect: (String) -> Unit, onHide: (String) -> Unit,
    onOpenHidden: () -> Unit, onCloseHidden: () -> Unit, onRestore: (String) -> Unit,
    onRestoreAll: () -> Unit, onReserve: () -> Unit, onClearHiddenNotice: () -> Unit,
    onReloadHidden: () -> Unit,
) {
    val detail = state.detail ?: return
    val view = LocalView.current
    val lightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(view, lightBars) {
        val activity = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        val controller = activity?.window?.insetsController
        val previous = controller?.systemBarsAppearance ?: 0
        val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller?.setSystemBarsAppearance(if (lightBars) mask else 0, mask)
        onDispose { controller?.setSystemBarsAppearance(previous, mask) }
    }
    BackHandler(onBack = onExit)
    var timePart by remember { mutableStateOf<String?>(null) }
    var confirmKey by remember { mutableStateOf<ChaoxingSeatUiState?>(null) }
    var menu by remember { mutableStateOf(false) }
    val presentationAreaKey = state.kind.hiddenBuilding
    val presentationRoomKey = detail.roomId.toString()
    val mapViewportState = rememberSeatMapViewportState(
        state.kind.hiddenSystem,
        presentationAreaKey,
        presentationRoomKey,
    )
    var showSeatMap by rememberSeatPresentationMapState(
        state.kind.hiddenSystem,
        presentationAreaKey,
        presentationRoomKey,
    )
    var onlyAvailable by rememberSaveable(
        state.kind.hiddenSystem,
        presentationAreaKey,
        presentationRoomKey,
        "only-available",
    ) { mutableStateOf(false) }
    val sortedPlaces = remember(detail.roomId, detail.places) {
        sortSeatPresentations(
            detail.places,
            nameOf = ChaoxingSeatPlace::seatNum,
            stableIdOf = ChaoxingSeatPlace::seatNum,
        )
    }
    val minCellWidthDp = remember(sortedPlaces) {
        seatListMinimumCellWidthDp(sortedPlaces.map(ChaoxingSeatPlace::seatNum))
    }
    val visiblePlaces = remember(
        sortedPlaces,
        onlyAvailable,
        state.usedSeatsLoaded,
        state.usedSeats,
        state.hiddenLoaded,
        state.hiddenIds,
        detail.disabledSeatNums,
        state.selectedSeat,
    ) {
        if (onlyAvailable && state.usedSeatsLoaded) {
            sortedPlaces.filter { place ->
                place.seatNum == state.selectedSeat || (
                    place.seatNum !in state.usedSeats &&
                        place.seatNum !in detail.disabledSeatNums &&
                        (!state.hiddenLoaded || place.seatNum !in state.hiddenIds)
                    )
            }
        } else {
            sortedPlaces
        }
    }
    val usedCount = if (state.usedSeatsLoaded) {
        detail.places.count { it.seatNum in state.usedSeats }
    } else null
    val availableCount = if (state.usedSeatsLoaded && state.hiddenLoaded) {
        detail.places.count {
            it.seatNum !in state.usedSeats &&
                it.seatNum !in detail.disabledSeatNums &&
                it.seatNum !in state.hiddenIds
        }
    } else null
    val density = LocalDensity.current
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.undoHidden) {
        val entry = state.undoHidden ?: return@LaunchedEffect
        if (snack.showSnackbar("已隐藏座位 ${entry.nameSnapshot}", "撤销") == SnackbarResult.ActionPerformed) {
            onRestore(entry.seatId)
        }
        onClearHiddenNotice()
    }
    val range = if (state.selectedStart != null && state.selectedEnd != null) {
        "${formatMinute(state.selectedStart)}–${formatMinute(state.selectedEnd)} · " +
            formatDuration(state.selectedEnd - state.selectedStart)
    } else "选择时段"
    // Confirmation is tied to immutable selection + query generation, never revived by late results.
    val confirm = confirmKey?.takeIf {
        state.canConfirm() && it.kind == state.kind && it.selectedDate == state.selectedDate &&
            it.detail === state.detail && it.seatMode == state.seatMode &&
            it.queryGeneration == state.queryGeneration && it.selectedSeat == state.selectedSeat &&
            it.selectedStart == state.selectedStart && it.selectedEnd == state.selectedEnd
    }
    LaunchedEffect(state.kind, state.detail, state.selectedDate, state.seatMode,
        state.queryGeneration, state.selectedSeat, state.hiddenBusy, state.canConfirm()) { confirmKey = null }
    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Column {
                        Text(
                            detail.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${state.kind.campusLabel} · ${shortChaoxingDate(state.selectedDate)}",
                            style = MaterialTheme.typography.labelSmall.tabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onExit) { Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, "返回区域") }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(CampusIcons.Filled.MoreVert, "更多") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("隐藏的座位（${state.hiddenEntries.size}）") },
                                onClick = { menu = false; onOpenHidden() })
                            DropdownMenuItem(text = { Text("学校页面") }, onClick = { menu = false; onOpenOfficial() })
                        }
                    }
                },
            )
        },
        bottomBar = {
            val official = state.reservationUnknown || state.reservationSucceeded || state.interactionRequired
            val verifyRequired = detail.needVerify
            SeatSelectionBottomBar(
                selectedName = state.selectedSeat,
                summary = range,
                canConfirm = state.canConfirm() || official || verifyRequired,
                onConfirm = {
                    // 需要安全验证时不做原生提交：直接去学校页面完成验证并预约（进选座页时已预判并提示）。
                    if (official || verifyRequired) onOpenOfficial() else confirmKey = state
                },
                actionLabel = when {
                    state.reserving -> "提交中…"
                    state.reservationUnknown || state.reservationSucceeded -> "查看学校记录"
                    state.interactionRequired -> "完成验证"
                    verifyRequired -> "去学校页面完成预约"
                    else -> "确认预约"
                },
                onHideSelected = state.selectedSeat?.let { seat -> { onHide(seat) } },
                canHideSelected = state.hiddenLoaded && !state.hiddenBusy &&
                    state.selectedSeat != null && state.selectedSeat !in state.hiddenIds,
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val availableWidthDp = (maxWidth - 32.dp).coerceAtLeast(1.dp).value
            val listColumns = seatListColumnCount(
                availableWidthDp = availableWidthDp,
                fontScale = density.fontScale,
                minimumCellWidthDp = minCellWidthDp,
            )
            val seatRows = remember(visiblePlaces, listColumns) { visiblePlaces.chunked(listColumns) }
            val wrapToolbar = availableWidthDp < 300f || density.fontScale >= 1.3f
            val scheme = MaterialTheme.colorScheme
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            item(key = "seat_mode_controls", contentType = "seat_mode_controls") {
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
            item(key = "time_controls", contentType = "time_controls") {
                if (state.seatMode == RoomSeatMode.TIME) {
                    TimeRangeControls(state.selectedStart?.let(::formatMinute), state.selectedEnd?.let(::formatMinute),
                        { timePart = "start" }, { timePart = "end" }, onSearch,
                        state.validInterval() && !state.querying, state.querying)
                } else GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { timePart = "start" },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            CampusIcons.Filled.AccessTime,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                range,
                                style = MaterialTheme.typography.titleSmall.tabularNums(),
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "开放 ${formatMinute(detail.startMinute)}–${formatMinute(detail.endMinute)}",
                                style = MaterialTheme.typography.labelSmall.tabularNums(),
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "更改",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary,
                        )
                    }
                }
            }
            if (detail.needVerify) {
                item(key = "verify_required", contentType = "verify_required") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactNotice(
                            "该馆当前要求安全验证",
                            "学校要求：${detail.verifyReason}。可在这里查看座位与时段；提交预约请到学校页面完成安全验证，" +
                                "本应用不会绕过验证。",
                        )
                        com.upcpocket.app.ui.components.CampusOutlinedButton(
                            onClick = onOpenOfficial,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("去学校页面完成预约") }
                    }
                }
            } else if (!detail.guardKnown) {
                item(key = "verify_unknown", contentType = "verify_unknown") {
                    CompactNotice("提示", "未能预判是否需要安全验证；点“确认预约”时仍会校验，不会绕过验证。")
                }
            }
            if (state.seatMode == RoomSeatMode.SEAT && state.timeUnavailableReason != null) {
                item(key = "time_unavailable", contentType = "time_unavailable") {
                    CompactNotice("暂无可选时段", state.timeUnavailableReason)
                }
            }
            state.hiddenError?.let { item(key = "hidden_error", contentType = "hidden_error") {
                Text(it, color = MaterialTheme.colorScheme.error)
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onReloadHidden, enabled = !state.hiddenBusy) { Text("重试") }
            } }
            if (state.hiddenBusy && !state.hiddenLoaded) item(key = "hidden_loading", contentType = "hidden_loading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("正在恢复本机隐藏偏好…", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            state.reservationMessage?.let { item(key = "reservation_status", contentType = "reservation_status") {
                CompactNotice(if (state.reservationUnknown) "提交结果未知" else "预约状态", it)
            } }
            if (state.seatMode == RoomSeatMode.TIME) {
                item(key = "time_results", contentType = "time_results") { ChaoxingTimeResults(state, onSelect, onHide, onSearch) }
            } else {
                if (state.querying) item(key = "loading", contentType = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.detailError?.let { item(key = "detail_error", contentType = "detail_error") {
                    CompactNotice("查询失败", it)
                    com.upcpocket.app.ui.components.CampusTextButton(onClick = onSearch) { Text("重试") }
                } }
                item(key = "seat_presentation_control", contentType = "seat_presentation_control") {
                    val showFilterChip = !showSeatMap && state.usedSeatsLoaded
                    if (wrapToolbar) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SeatPresentationModeControl(showMap = showSeatMap, onShowMapChange = { showSeatMap = it })
                            if (showFilterChip) {
                                com.upcpocket.app.ui.components.CampusFilterChip(
                                    selected = onlyAvailable,
                                    onClick = { onlyAvailable = !onlyAvailable },
                                    modifier = Modifier.testTag("seat_filter_available_only"),
                                    label = { Text("仅看可选") },
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SeatPresentationModeControl(showMap = showSeatMap, onShowMapChange = { showSeatMap = it })
                            Spacer(Modifier.weight(1f))
                            if (showFilterChip) {
                                com.upcpocket.app.ui.components.CampusFilterChip(
                                    selected = onlyAvailable,
                                    onClick = { onlyAvailable = !onlyAvailable },
                                    modifier = Modifier.testTag("seat_filter_available_only"),
                                    label = { Text("仅看可选") },
                                )
                            }
                        }
                    }
                }
                item(key = "seat_legend", contentType = "seat_legend") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SeatLegendSwatch(
                            fill = scheme.surfaceContainerLow,
                            borderColor = scheme.outlineVariant.copy(alpha = 0.7f),
                            dotColor = scheme.primary,
                            label = availableCount?.let { "可选 $it" } ?: "可选",
                        )
                        SeatLegendSwatch(
                            fill = if (state.usedSeatsLoaded) scheme.errorContainer.copy(alpha = 0.42f) else scheme.surfaceContainerHighest.copy(alpha = 0.45f),
                            borderColor = if (state.usedSeatsLoaded) scheme.error.copy(alpha = 0.35f) else scheme.outlineVariant.copy(alpha = 0.4f),
                            dotColor = if (state.usedSeatsLoaded) scheme.error else scheme.outline,
                            label = when {
                                usedCount != null -> "已用 $usedCount"
                                state.usedSeatsLoaded -> "已用"
                                else -> "已用未知"
                            },
                        )
                        SeatLegendSwatch(
                            fill = scheme.primary,
                            label = "已选",
                        )
                        if (state.hiddenIds.isNotEmpty()) {
                            SeatLegendSwatch(
                                fill = scheme.surfaceContainerHighest.copy(alpha = 0.55f),
                                label = "已隐藏 ${state.hiddenIds.size}",
                            )
                        }
                        if (!showSeatMap && sortedPlaces.isNotEmpty()) {
                            Text(
                                "长按座位可隐藏",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (showSeatMap) {
                    item(key = "seat_map", contentType = "seat_map") {
                        ChaoxingSeatMap(
                            places = detail.places,
                            usedSeats = state.usedSeats,
                            usedSeatsLoaded = state.usedSeatsLoaded,
                            selectedSeat = state.selectedSeat,
                            onSelect = onSelect,
                            hiddenIds = state.hiddenIds,
                            onHide = onHide,
                            disabledIds = detail.disabledSeatNums,
                            selectionEnabled = state.hiddenLoaded && !state.hiddenBusy &&
                                !state.querying && !state.reserving,
                            mapScopeKey = "${state.kind.hiddenSystem}|$presentationAreaKey|$presentationRoomKey",
                            viewportState = mapViewportState,
                        )
                    }
                } else if (visiblePlaces.isEmpty() && onlyAvailable && state.usedSeatsLoaded) {
                    item(key = "chaoxing_seat_filtered_empty", contentType = "chaoxing_seat_filtered_empty") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactNotice("当前时段暂无可选座位", "可切换筛选查看全部座位。")
                            com.upcpocket.app.ui.components.CampusTextButton(
                                onClick = { onlyAvailable = false },
                            ) { Text("显示全部座位") }
                        }
                    }
                } else {
                    items(
                        items = seatRows,
                        key = { row -> "chaoxing-row-${state.kind.name}-${presentationRoomKey}-${row.first().seatNum}" },
                        contentType = { "chaoxing_seat_list_row" },
                    ) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { place ->
                                ChaoxingSeatListTile(
                                    modifier = Modifier.weight(1f),
                                    seatNum = place.seatNum,
                                    selected = state.selectedSeat == place.seatNum,
                                    hidden = place.seatNum in state.hiddenIds,
                                    disabled = place.seatNum in detail.disabledSeatNums,
                                    used = place.seatNum in state.usedSeats,
                                    usedSeatsLoaded = state.usedSeatsLoaded,
                                    hiddenLoaded = state.hiddenLoaded,
                                    hiddenBusy = state.hiddenBusy,
                                    querying = state.querying,
                                    reserving = state.reserving,
                                    onSelect = { onSelect(place.seatNum) },
                                    onHide = { onHide(place.seatNum) },
                                )
                            }
                            repeat(listColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    }
    key(state.kind, detail.roomId, state.selectedDate) {
        key(state.queryGeneration) {
            CampusRetainedWindow(confirm?.let { it to range }) { (snapshot, displayedRange), visible ->
                com.upcpocket.app.ui.components.CampusAlertDialog(
                    visible = visible,
                    onDismissRequest = { confirmKey = null },
                    title = { Text("确认预约") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${snapshot.kind.campusLabel} · ${detail.name} · ${snapshot.selectedSeat}")
                            Text("${snapshot.selectedDate} · $displayedRange")
                            Text("提交后占用座位；结果未知时请先核对学校记录。", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        com.upcpocket.app.ui.components.CampusTextButton(
                            onClick = {
                                if (visible && state.canConfirm()) {
                                    confirmKey = null
                                    onReserve()
                                }
                            },
                            enabled = snapshot.canConfirm(),
                        ) { Text("确认预约") }
                    },
                    dismissButton = {
                        com.upcpocket.app.ui.components.CampusTextButton(onClick = { confirmKey = null }) { Text("取消") }
                    },
                )
            }
        }
        CampusRetainedWindow(state.hiddenEntries.takeIf { state.showHiddenSheet }) { entries, visible ->
            HiddenSeatManagementSheet(entries, onCloseHidden, onRestore, onRestoreAll, visible = visible)
        }
        CampusRetainedWindow(timePart?.let { it to state }) { (displayPart, displayState), visible ->
            val choosingStart = displayPart == "start"
            ModalBottomSheet(
                visible = visible,
                skipPartiallyExpanded = true,
                onDismissRequest = { timePart = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(if (choosingStart) "开始时间" else "结束时间", style = MaterialTheme.typography.titleMedium)
                    val options = if (choosingStart) {
                        chaoxingStartOptions(detail, displayState.selectedDate)
                    } else {
                        displayState.selectedStart?.let { chaoxingEndOptions(detail, it, displayState.selectedDate) }.orEmpty()
                    }
                    if (options.isEmpty()) Text(displayState.timeUnavailableReason ?: "没有可选时间")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        options.forEach { minute ->
                            com.upcpocket.app.ui.components.CampusFilterChip(
                                selected = minute == if (choosingStart) displayState.selectedStart else displayState.selectedEnd,
                                onClick = {
                                    if (choosingStart) {
                                        onStart(minute)
                                        timePart = "end"
                                    } else {
                                        onEnd(minute)
                                        timePart = null
                                    }
                                },
                                label = { Text(formatMinute(minute)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChaoxingTimeResults(state: ChaoxingSeatUiState, onSelect: (String) -> Unit,
    onHide: (String) -> Unit, onRetry: () -> Unit) {
    val candidates = state.candidates
    val visible = candidates.filter { it.seatNum !in state.hiddenIds }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state.timeUnavailableReason != null -> CompactNotice("暂无可选时段", state.timeUnavailableReason)
            state.querying -> CompactNotice("正在查找", "只查询当前房间。")
            state.detailError != null -> {
                CompactNotice("查询失败", state.detailError)
                com.upcpocket.app.ui.components.CampusTextButton(onClick = onRetry) { Text("重试") }
            }
            !state.usedSeatsLoaded -> CompactNotice("按时段找", "选择时段，查找可约座位")
            candidates.isEmpty() -> CompactNotice("这个时段暂无可约座位", "可以修改时段再找。")
            visible.isEmpty() -> CompactNotice("可约座位已被隐藏", "可在右上角查看或恢复隐藏项。")
            else -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("共 ${candidates.size} 个", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    val hidden = candidates.size - visible.size
                    if (hidden > 0) Text("隐藏 $hidden", style = MaterialTheme.typography.labelSmall)
                }
                visible.forEach { place ->
                    val hiddenPreferencesReady = state.hiddenLoaded && !state.hiddenBusy
                    SeatCandidateRow(
                        name = place.seatNum,
                        selectable = hiddenPreferencesReady && !state.reserving,
                        selected = state.selectedSeat == place.seatNum,
                        onSelect = { onSelect(place.seatNum) },
                        onHide = { onHide(place.seatNum) },
                        canHide = hiddenPreferencesReady,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChaoxingSeatListTile(
    modifier: Modifier,
    seatNum: String,
    selected: Boolean,
    hidden: Boolean,
    disabled: Boolean,
    used: Boolean,
    usedSeatsLoaded: Boolean,
    hiddenLoaded: Boolean,
    hiddenBusy: Boolean,
    querying: Boolean,
    reserving: Boolean,
    onSelect: () -> Unit,
    onHide: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val canSelect = hiddenLoaded && !hiddenBusy && !querying && !reserving &&
        usedSeatsLoaded && !hidden && !disabled && !used
    val canHide = hiddenLoaded && !hiddenBusy && !hidden
    val semanticStatus = when {
        hidden -> "本机已隐藏"
        disabled -> "不可预约"
        hiddenBusy || !hiddenLoaded -> "隐藏偏好未就绪"
        !usedSeatsLoaded -> "当前座位状态未读取"
        used -> "当前时段已用"
        selected -> "已选"
        else -> "可选"
    }
    val shortLabel = when {
        hidden -> "已隐藏"
        disabled -> "不可约"
        hiddenBusy || !hiddenLoaded -> "待就绪"
        !usedSeatsLoaded -> "待读取"
        used -> "已用"
        selected -> "已选"
        else -> "可选"
    }
    val containerColor = when {
        hidden -> scheme.surfaceContainerHighest.copy(alpha = 0.55f)
        selected -> scheme.primary
        canSelect -> scheme.surfaceContainerLow
        usedSeatsLoaded && used -> scheme.errorContainer.copy(alpha = 0.42f)
        else -> scheme.surfaceContainerHighest.copy(alpha = 0.45f)
    }
    val border = when {
        hidden || selected -> null
        canSelect -> BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f))
        usedSeatsLoaded && used -> BorderStroke(0.8.dp, scheme.error.copy(alpha = 0.35f))
        else -> BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.4f))
    }
    val titleColor = when {
        hidden -> scheme.outline
        selected -> scheme.onPrimary
        canSelect -> scheme.onSurface
        usedSeatsLoaded && used -> scheme.onSurface.copy(alpha = 0.85f)
        else -> scheme.onSurfaceVariant
    }
    val statusColor = when {
        hidden -> scheme.outline
        selected -> scheme.onPrimary.copy(alpha = 0.92f)
        canSelect -> scheme.primary
        usedSeatsLoaded && used -> scheme.error
        else -> scheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier.heightIn(min = 54.dp)
            .semantics {
                contentDescription = "座位 $seatNum，$semanticStatus"
                this.selected = selected
            }
            .testTag("chaoxing_seat_tile_$seatNum")
            .combinedClickable(
                enabled = canSelect || canHide,
                role = Role.RadioButton,
                onClick = { if (canSelect) onSelect() },
                onLongClickLabel = if (canHide) "隐藏座位 $seatNum" else null,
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
                seatNum,
                modifier = Modifier.fillMaxWidth().testTag("chaoxing_seat_name_$seatNum"),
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
                        CampusIcons.Filled.Check,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(11.dp),
                    )
                    hidden -> Icon(
                        CampusIcons.Filled.VisibilityOff,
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ChaoxingSeatMap(
    places: List<ChaoxingSeatPlace>,
    usedSeats: Set<String>,
    usedSeatsLoaded: Boolean,
    selectedSeat: String?,
    onSelect: (String) -> Unit,
    hiddenIds: Set<String> = emptySet(),
    onHide: (String) -> Unit = {},
    disabledIds: Set<String> = emptySet(),
    selectionEnabled: Boolean = true,
    mapScopeKey: String = "chaoxing|default",
    viewportState: SeatMapViewportState? = null,
) {
    if (places.isEmpty()) return
    val rectangles = remember(places) {
        places.mapNotNull { place ->
            SeatMapRect(place.x, place.y, place.x + place.width, place.y + place.height)
                .rotatedBounds(place.rotate)
        }
    }
    val bounds = remember(rectangles) { seatMapBoundsFromRects(rectangles) } ?: return
    val smallestSeatDimension = remember(places) {
        places.mapNotNull { place ->
            val rect = SeatMapRect(place.x, place.y, place.x + place.width, place.y + place.height)
            minOf(rect.width, rect.height).takeIf { rect.isUsable() && it.isFinite() && it > 0f }
        }.minOrNull() ?: 1f
    }
    val density = LocalDensity.current
    var fallbackZoom by rememberSaveable("chaoxing", mapScopeKey, "zoom") { mutableStateOf(1f) }
    var fallbackCenterX by rememberSaveable("chaoxing", mapScopeKey, "center-x") { mutableStateOf(0.5f) }
    var fallbackCenterY by rememberSaveable("chaoxing", mapScopeKey, "center-y") { mutableStateOf(0.5f) }
    val zoom = viewportState?.zoomMultiplier?.value ?: fallbackZoom
    val centerX = viewportState?.centerXFraction?.value ?: fallbackCenterX
    val centerY = viewportState?.centerYFraction?.value ?: fallbackCenterY

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .height(368.dp)
                .clip(RoundedCornerShape(18.dp))
                .glassPane(RoundedCornerShape(18.dp), MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            val controlsHeightPx = with(density) { 48.dp.toPx() }
            val viewportSize = SeatMapSize(
                width = constraints.maxWidth.toFloat(),
                height = (constraints.maxHeight - controlsHeightPx).coerceAtLeast(1f),
            )
            val paddingPx = with(density) { 12.dp.toPx() }
            val targetSeatPx = with(density) { 48.dp.toPx() }
            val overview = SeatMapViewportTransform.overview(bounds, viewportSize, paddingPx)
            if (overview == null) {
                CompactNotice("无法显示布局", "当前窗口空间不足，请调整窗口后重试。")
            } else {
                val maxZoom = max(4f, targetSeatPx / (smallestSeatDimension * overview.scale))
                    .coerceAtMost(64f)
                val pose = SeatMapViewportPose(zoom, centerX, centerY)
                val transform = remember(bounds, viewportSize, pose, maxZoom) {
                    pose.toTransform(bounds, viewportSize, paddingPx, maxZoom) ?: overview
                }
                val currentTransform = rememberUpdatedState(transform)
                val currentPlaces = rememberUpdatedState(places)
                val currentHiddenIds = rememberUpdatedState(hiddenIds)
                val currentUsedSeats = rememberUpdatedState(usedSeats)
                val currentDisabledIds = rememberUpdatedState(disabledIds)
                val currentInteractionsEnabled = rememberUpdatedState(selectionEnabled)
                val currentUsedSeatsLoaded = rememberUpdatedState(usedSeatsLoaded)
                val currentOnSelect = rememberUpdatedState(onSelect)
                val currentOnHide = rememberUpdatedState(onHide)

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

                val gestureModifier = Modifier
                    .pointerInput(mapScopeKey, bounds, viewportSize, maxZoom) {
                        detectTransformGestures { centroid, pan, zoomChange, _ ->
                            val next = currentTransform.value
                                .zoomAt(SeatMapPoint(centroid.x, centroid.y), zoomChange)
                                .panBy(SeatMapPoint(pan.x, pan.y))
                            saveTransform(next)
                        }
                    }
                    .pointerInput(mapScopeKey, bounds, viewportSize) {
                        detectTapGestures(
                            onTap = { offset ->
                                val contentPoint = currentTransform.value.displayToContent(
                                    SeatMapPoint(offset.x, offset.y),
                                )
                                val target = currentPlaces.value.asReversed().firstOrNull { place ->
                                    SeatMapRect(place.x, place.y, place.x + place.width, place.y + place.height)
                                        .containsRotated(contentPoint, place.rotate)
                                } ?: return@detectTapGestures
                                if (currentInteractionsEnabled.value && currentUsedSeatsLoaded.value &&
                                    target.seatNum !in currentUsedSeats.value &&
                                    target.seatNum !in currentHiddenIds.value &&
                                    target.seatNum !in currentDisabledIds.value
                                ) {
                                    currentOnSelect.value(target.seatNum)
                                }
                            },
                            onLongPress = { offset ->
                                val contentPoint = currentTransform.value.displayToContent(
                                    SeatMapPoint(offset.x, offset.y),
                                )
                                val target = currentPlaces.value.asReversed().firstOrNull { place ->
                                    SeatMapRect(place.x, place.y, place.x + place.width, place.y + place.height)
                                        .containsRotated(contentPoint, place.rotate)
                                } ?: return@detectTapGestures
                                if (currentInteractionsEnabled.value && target.seatNum !in currentHiddenIds.value) {
                                    currentOnHide.value(target.seatNum)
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
                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().then(gestureModifier)) {
                        val showLabels = with(density) {
                            (smallestSeatDimension * transform.scale).toDp() >= 24.dp
                        }
                        Box(
                            Modifier
                                .offset {
                                    val current = currentTransform.value
                                    IntOffset(
                                        x = (current.translationX + current.contentBounds.left * current.scale).roundToInt(),
                                        y = (current.translationY + current.contentBounds.top * current.scale).roundToInt(),
                                    )
                                }
                                .graphicsLayer {
                                    val current = currentTransform.value
                                    val densityScale = current.scale / density.density
                                    scaleX = densityScale
                                    scaleY = densityScale
                                    transformOrigin = TransformOrigin(0f, 0f)
                                }
                                .size(bounds.width.dp, bounds.height.dp),
                        ) {
                            places.forEach { place ->
                                val rect = SeatMapRect(place.x, place.y, place.x + place.width, place.y + place.height)
                                if (!rect.isUsable()) return@forEach
                                val hidden = place.seatNum in hiddenIds
                                val disabled = place.seatNum in disabledIds
                                val used = place.seatNum in usedSeats
                                val selected = place.seatNum == selectedSeat
                                val status = when {
                                    hidden -> "本机已隐藏"
                                    disabled -> "不可预约"
                                    !usedSeatsLoaded -> "当前时段已用状态未取得"
                                    used -> "当前时段已用"
                                    else -> "当前时段可用"
                                }
                                val color = when {
                                    hidden -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    disabled -> MaterialTheme.colorScheme.surfaceVariant
                                    selected -> MaterialTheme.colorScheme.primary
                                    !usedSeatsLoaded -> MaterialTheme.colorScheme.surfaceVariant
                                    used -> MaterialTheme.colorScheme.errorContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                }
                                val textColor = when {
                                    hidden -> MaterialTheme.colorScheme.outline
                                    disabled || !usedSeatsLoaded -> MaterialTheme.colorScheme.onSurfaceVariant
                                    selected -> MaterialTheme.colorScheme.onPrimary
                                    used -> MaterialTheme.colorScheme.onErrorContainer
                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                }
                                Box(
                                    Modifier
                                        .offset(
                                            x = (place.x - bounds.left).dp,
                                            y = (place.y - bounds.top).dp,
                                        )
                                        .size(place.width.dp, place.height.dp)
                                        .graphicsLayer(rotationZ = place.rotate)
                                        .padding(1.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(color)
                                        .then(if (hidden) Modifier.drawBehind {
                                            drawLine(
                                                color = Color.Gray,
                                                start = Offset.Zero,
                                                end = Offset(size.width, size.height),
                                                strokeWidth = size.minDimension * 0.08f,
                                            )
                                        } else Modifier)
                                        .semantics { contentDescription = "座位 ${place.seatNum}，$status" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (showLabels && !hidden) {
                                        Text(
                                            place.seatNum,
                                            color = textColor,
                                            fontSize = with(density) { (12.dp.toPx() / transform.scale).sp },
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip,
                                        )
                                    } else if (showLabels) {
                                        Text("·", color = textColor,
                                            fontSize = with(density) { (12.dp.toPx() / transform.scale).sp }, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatDuration(minutes: Int): String = when {
    minutes <= 0 -> "时长未知"
    minutes < 60 -> "$minutes 分钟"
    minutes % 60 == 0 -> "${minutes / 60} 小时"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
}

private fun chaoxingAvailability(room: ChaoxingSeatRoom, selectedDate: String): String? {
    val today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString()
    if (selectedDate != today) return null
    val now = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Shanghai"))
    val minute = now.hour * 60 + now.minute
    return when {
        minute < room.startMinute -> "未到开放时间"
        minute >= room.endMinute -> "今日已结束"
        else -> null
    }
}

private fun shortChaoxingDate(value: String): String = value.takeLast(5)

private fun openChaoxingOfficial(context: android.content.Context, url: String) {
    if (!UpcOfficialEntryLinks.isAllowedChaoxingHost(url)) return
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
