package com.upcpocket.app.jwxt.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.jwxt.JwxtService
import com.upcpocket.app.jwxt.data.JwxtLoadState
import com.upcpocket.app.jwxt.data.JwxtSectionKind
import com.upcpocket.app.jwxt.data.JwxtSessionStatus
import com.upcpocket.app.jwxt.data.JwxtUiState
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusSharedKey
import com.upcpocket.app.ui.components.CampusSharedLayout
import com.upcpocket.app.ui.components.CampusSharedScene
import com.upcpocket.app.ui.components.LocalCampusSharedOrigins
import com.upcpocket.app.ui.components.rememberCampusSharedOrigins
import com.upcpocket.app.ui.components.rememberCampusSharedStepTransition
import com.upcpocket.app.ui.components.campusSharedOrigin
import com.upcpocket.app.ui.components.campusSharedContent
import com.upcpocket.app.ui.components.campusSharedSurface
import com.upcpocket.app.ui.components.campusSharedTitle
import com.upcpocket.app.ui.components.campusSharedTitleFocus
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.CampusBackPreview
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.components.rememberCampusBackFocus
import com.upcpocket.app.ui.components.rememberCampusBackTransition
import com.upcpocket.app.ui.components.track
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassDropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.theme.appScaffoldContainerColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JwxtScreen(
    service: JwxtService,
    onBack: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    val state by service.state.collectAsStateWithLifecycle()
    val activeSection = state.activeSection
    val pageActive = LocalPluginPageActive.current
    val currentPageActive by rememberUpdatedState(pageActive)
    val reducedMotion = rememberCampusReducedMotion()
    var sectionMenuOpen by remember { mutableStateOf(false) }
    var sourceSectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var accountFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    var accountPageVisited by rememberSaveable { mutableStateOf(false) }
    var initialWorkbenchFocus by rememberSaveable { mutableStateOf(activeSection == null && sourceSectionId == null) }
    var sourceVisible by rememberSaveable { mutableStateOf(false) }
    val origins = rememberCampusSharedOrigins()
    val workbenchScroll = rememberScrollState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = rememberCampusBackFocus()
    val titleFocus = remember { FocusRequester() }
    val sectionMotion = rememberCampusTabPaneMotion(
        selectedIndex = activeSection?.ordinal?.plus(1) ?: 0,
        input = rememberCampusTabInput(),
    )
    val retentionKey = state.owner.takeIf {
        pageActive && state.accountAvailable && !state.accountBlocked && !state.accountRestoring &&
            state.identityVerified && state.sessionStatus == JwxtSessionStatus.VERIFIED
    }
    val back = rememberCampusBackTransition(sceneKey = activeSection, enabled = pageActive && activeSection != null && !sectionMenuOpen)
    val sourceId = sourceSectionId?.let { "jwxt:$it" }
    val sharedPair = sourceId?.takeIf { sourceVisible && pageActive && !state.accountBlocked && !state.accountRestoring }?.let {
        CampusSharedKey("jwxt.workbench", it, "jwxt.section:${sourceSectionId}")
    }
    val seekBack = activeSection != null && !reducedMotion
    val sectionTransition = rememberCampusSharedStepTransition(
        current = activeSection?.name ?: "workbench",
        previous = if (seekBack) "workbench" else null,
        back = back,
        seekBack = seekBack,
        motionEnabled = !reducedMotion,
    )
    val sharedScenePair = sharedPair.takeIf {
        sectionTransition.currentState == "workbench" || sectionTransition.targetState == "workbench"
    }
    val closeSection: suspend (Boolean) -> Unit = { _ ->
        if (currentPageActive && activeSection != null && service.state.value.activeSection == activeSection) {
            JwxtSectionKind.entries.firstOrNull { it.name == sourceSectionId }?.let(focus::request)
            service.closeSection()
        }
    }
    val focusReady = !reducedMotion || sectionMotion.isComplete
    val sectionKey = activeSection?.name ?: "workbench"
    LaunchedEffect(activeSection, accountFocusKey) {
        if (activeSection != null || accountFocusKey != null) initialWorkbenchFocus = false
    }
    LaunchedEffect(activeSection, pageActive, focusReady, sectionTransition.targetState) {
        if (!pageActive) {
            sectionMenuOpen = false
            if (accountFocusKey != null) accountPageVisited = true
        } else if (activeSection != null && focusReady && sectionTransition.targetState == activeSection.name &&
            !(accountPageVisited && accountFocusKey?.startsWith("$sectionKey:") == true)
        ) {
            titleFocus.requestFocus()
        }
    }
    PredictiveBackHandler(enabled = pageActive && back.enabled) { events ->
        back.track(events, progress = { it.progress }, edge = {
            when (it.swipeEdge) {
                BackEventCompat.EDGE_LEFT -> 1
                BackEventCompat.EDGE_RIGHT -> -1
                else -> 0
            }
        }, onCommit = closeSection)
    }

    CompositionLocalProvider(
        LocalCampusSharedOrigins provides origins,
        LocalJwxtAccountFocus provides JwxtAccountFocus(
            section = sectionKey,
            pending = accountFocusKey,
            canRestore = pageActive && focusReady && accountPageVisited,
            onOpen = { key -> accountFocusKey = key; accountPageVisited = false },
            onRestored = { accountFocusKey = null; accountPageVisited = false },
        ),
    ) {
    Box(Modifier.fillMaxSize().then(
        if (reducedMotion) Modifier.campusTabViewport(sectionMotion, retentionKey = retentionKey) else Modifier,
    )) {
    CampusSharedLayout {
    Scaffold(
        modifier = (if (reducedMotion) Modifier.campusTabPane(sectionMotion) else Modifier).campusSharedSurface(),
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
        topBar = {
            CampusTopAppBar(
                title = {
                    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
                    sectionTransition.AnimatedContent(
                        transitionSpec = {
                            fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                        },
                    ) { sectionName ->
                    val titleSection = JwxtSectionKind.entries.firstOrNull { it.name == sectionName }
                    if (titleSection == null) {
                        val workbenchTitle: @Composable () -> Unit = {
                            Text(
                                text = "教务系统",
                                modifier = Modifier.campusSharedTitle("教务系统").campusSharedTitleFocus(
                                    active = pageActive && activeSection == null && initialWorkbenchFocus &&
                                        accountFocusKey == null && !back.showPreview,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (activeSection != null) CampusBackPreview { workbenchTitle() }
                        else workbenchTitle()
                    } else {
                        CampusSharedScene(sharedScenePair, this, destination = true) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .then(if (titleSection == activeSection) Modifier.focusRequester(titleFocus) else Modifier)
                                    .clip(RoundedCornerShape(10.dp))
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = titleSection == activeSection, role = Role.DropdownList) {
                                        sectionMenuOpen = true
                                    }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = titleSection.title,
                                    modifier = Modifier.weight(1f, fill = false).then(
                                        if (titleSection.name == sourceSectionId) Modifier.campusSharedTitle(titleSection.title)
                                        else Modifier.campusSharedContent(),
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = "切换教务功能",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.campusSharedContent(),
                                )
                            }
                            GlassDropdownMenu(
                                expanded = sectionMenuOpen && titleSection == activeSection,
                                onDismissRequest = { sectionMenuOpen = false },
                            ) {
                                JwxtSectionKind.entries.forEach { kind ->
                                    val selected = kind == titleSection
                                    GlassDropdownMenuItem(
                                        text = {
                                            Text(
                                                text = kind.title,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                        },
                                        trailingIcon = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = "当前子模块",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            sectionMenuOpen = false
                                            back.interrupt()
                                            service.openSection(kind)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    }
                    }
                    }
                },
                navigationIcon = {
                    CampusIconButton(
                        onClick = {
                            when {
                                sectionMenuOpen -> sectionMenuOpen = false
                                activeSection == null -> onBack()
                                !back.enabled -> keyboard?.hide()
                                else -> back.press(closeSection)
                            }
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    CampusTextButton(onClick = onOpenOfficialPage) {
                        Text("学校网页")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            BoxWithConstraints(modifier = Modifier.widthIn(max = 900.dp).fillMaxSize().clipToBounds()) {
                Column(modifier = Modifier.fillMaxSize()) {
                val sectionBody: @Composable (JwxtSectionKind) -> Unit = { section ->
                        when (section) {
                            JwxtSectionKind.GRADES -> JwxtGradesTab(
                                state = state,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.EXAMS -> JwxtExamsTab(
                                state = state.exams,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.PLAN -> JwxtPlanTab(
                                state = state.plan,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.SCHEDULE -> JwxtScheduleTab(
                                state = state.schedule,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.SELECTION -> JwxtSelectionTab(
                                state = state.selection,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.CLASSROOM -> JwxtClassroomTab(
                                state = state.classroom,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.PROFILE -> JwxtProfileTab(
                                state = state.profile,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                            JwxtSectionKind.NOTICES -> JwxtNoticesTab(
                                state = state.notices,
                                service = service,
                                onOpenAccountSettings = onOpenAccountSettings,
                                onOpenOfficialPage = onOpenOfficialPage,
                            )
                        }
                }
                val sectionContent: @Composable (JwxtSectionKind?) -> Unit = { section ->
                    if (section == null && activeSection != null && !reducedMotion) {
                        CampusBackPreview(Modifier.fillMaxSize()) {
                            val exitScroll = remember { ScrollState(workbenchScroll.value) }
                            JwxtWorkbench(
                                state = state,
                                scrollState = exitScroll,
                                focus = focus,
                                focusEnabled = false,
                                onOpenSection = {},
                                onVerifySession = {},
                                onOpenAccountSettings = {},
                                onOpenOfficialPage = {},
                            )
                        }
                    } else if (section != null && section != activeSection) {
                        if (activeSection == null && pageActive && !state.accountBlocked && !state.accountRestoring &&
                            (state.owner == null || state.identityVerified)
                        ) {
                            CompositionLocalProvider(
                                LocalPluginPageActive provides false,
                                LocalJwxtAccountFocus provides null,
                            ) {
                                CampusBackPreview(Modifier.fillMaxSize()) { sectionBody(section) }
                            }
                        } else {
                            Box(Modifier.fillMaxSize())
                        }
                    } else if (section == null) {
                        JwxtWorkbench(
                            state = state,
                            scrollState = workbenchScroll,
                            focus = focus,
                            focusEnabled = pageActive && activeSection == null && focusReady,
                            onOpenSection = { kind ->
                                sourceVisible = origins.isVisible("jwxt:${kind.name}")
                                sourceSectionId = kind.name
                                focus.clear()
                                service.openSection(kind)
                            },
                            onVerifySession = service::authenticateAndVerify,
                            onOpenAccountSettings = onOpenAccountSettings,
                            onOpenOfficialPage = onOpenOfficialPage,
                        )
                    } else {
                        sectionBody(section)
                    }
                }
                sectionTransition.AnimatedContent(
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                    },
                    modifier = Modifier.weight(1f),
                ) { sectionName ->
                    val section = JwxtSectionKind.entries.firstOrNull { it.name == sectionName }
                    CampusSharedScene(sharedScenePair, this, destination = section != null) {
                        Box(if (section != null) Modifier.fillMaxSize().clipToBounds().campusSharedSurface() else Modifier.fillMaxSize()) {
                            Box(if (section != null) Modifier.fillMaxSize().campusSharedContent() else Modifier.fillMaxSize()) {
                                sectionContent(section)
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
    }
}

@Composable
private fun JwxtWorkbench(
    state: JwxtUiState,
    scrollState: ScrollState,
    focus: CampusBackFocus,
    focusEnabled: Boolean,
    onOpenSection: (JwxtSectionKind) -> Unit,
    onVerifySession: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        JwxtSessionStatusCard(
            state = state,
            onVerifySession = onVerifySession,
            onOpenAccountSettings = onOpenAccountSettings,
            onOpenOfficialPage = onOpenOfficialPage,
        )

        Text(
            text = "按需查询（点击对应卡片后向学校教务发起只读请求）",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        JwxtSectionKind.entries.forEach { kind ->
            val badgeLabel = sectionStatusLabel(state, kind)
            GlassCard(
                onClick = { onOpenSection(kind) },
                enabled = !state.accountBlocked && !state.accountRestoring,
                modifier = Modifier.fillMaxWidth()
                    .campusSharedOrigin("jwxt:${kind.name}", active = focusEnabled)
                    .campusSharedSurface("jwxt:${kind.name}")
                    .campusBackFocus(focus, kind, enabled = focusEnabled),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(
                        icon = kind.icon(),
                        contentDescription = null,
                        modifier = Modifier.campusSharedContent("jwxt:${kind.name}"),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = kind.title,
                            modifier = if (state.activeSection != null && state.activeSection != kind) {
                                Modifier.campusSharedContent("jwxt:${kind.name}")
                            } else {
                                Modifier.campusSharedTitle(kind.title, "jwxt:${kind.name}")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = kind.subtitle,
                            modifier = Modifier.campusSharedContent("jwxt:${kind.name}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (badgeLabel != null) {
                        StatusPill(text = badgeLabel, modifier = Modifier.campusSharedContent("jwxt:${kind.name}"))
                    }
                }
            }
        }

        GlassCard(
            onClick = onOpenOfficialPage,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "打开学校教务网页（系统浏览器）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "选课、教学评价、补考报名、缓考/证明申请等写操作仅在官方网页办理",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun JwxtSessionStatusCard(
    state: JwxtUiState,
    onVerifySession: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenOfficialPage: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "强智本科教务（只读）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusPill(
                    text = when {
                        state.accountRestoring -> "账号恢复中"
                        state.accountBlocked -> "账号清理中"
                        !state.accountAvailable -> "未配置账号"
                        state.sessionStatus == JwxtSessionStatus.AUTHENTICATING -> "核验中"
                        state.sessionStatus == JwxtSessionStatus.VERIFIED && state.identityVerified -> "本人已核验"
                        state.sessionStatus == JwxtSessionStatus.FAILED -> "核验失败"
                        else -> "按需登录"
                    },
                )
            }
            Text(
                text = "本模块独立接入 jwxt.upc.edu.cn，不替代首页移动课表、移动成绩或空闲教室；会话与结果仅驻留本次运行内存，并在登录后校验学籍卡片学号。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.sessionStatus == JwxtSessionStatus.AUTHENTICATING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            state.sessionFailure?.let { failure ->
                Text(
                    text = failure.displayMessage(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.accountAvailable && !state.accountRestoring && !state.accountBlocked) {
                    JwxtAccountButton(onClick = onOpenAccountSettings, label = "去配置学校账号", source = "setup")
                } else if (state.accountAvailable && !state.accountBlocked) {
                    if (state.sessionStatus != JwxtSessionStatus.VERIFIED) {
                        CampusOutlinedButton(
                            enabled = state.sessionStatus != JwxtSessionStatus.AUTHENTICATING,
                            onClick = onVerifySession,
                        ) {
                            Text("建立并核验会话")
                        }
                    }
                    JwxtAccountButton(onClick = onOpenAccountSettings, label = "学校账号", source = "account", textButton = true)
                    if (state.interactionUrl != null) {
                        CampusTextButton(onClick = onOpenOfficialPage) {
                            Text("网页验证")
                        }
                    }
                }
            }
        }
    }
}

private fun sectionStatusLabel(state: JwxtUiState, kind: JwxtSectionKind): String? {
    val loadState: JwxtLoadState<*> = when (kind) {
        JwxtSectionKind.GRADES -> state.grades
        JwxtSectionKind.EXAMS -> state.exams.arrangements
        JwxtSectionKind.PLAN -> state.plan.completion
        JwxtSectionKind.SCHEDULE -> state.schedule.timetable
        JwxtSectionKind.SELECTION -> state.selection.selectionResults
        JwxtSectionKind.CLASSROOM -> state.classroom.grid
        JwxtSectionKind.PROFILE -> state.profile.profile
        JwxtSectionKind.NOTICES -> state.notices.announcements
    }
    return when (loadState) {
        JwxtLoadState.Idle -> null
        JwxtLoadState.Loading -> "查询中"
        is JwxtLoadState.Loaded -> "已加载"
        is JwxtLoadState.Failed -> "失败"
    }
}

private fun JwxtSectionKind.icon(): ImageVector = when (this) {
    JwxtSectionKind.GRADES -> Icons.Outlined.Assessment
    JwxtSectionKind.EXAMS -> Icons.AutoMirrored.Outlined.FactCheck
    JwxtSectionKind.PLAN -> Icons.Outlined.School
    JwxtSectionKind.SCHEDULE -> Icons.Outlined.CalendarMonth
    JwxtSectionKind.SELECTION -> Icons.AutoMirrored.Outlined.EventNote
    JwxtSectionKind.CLASSROOM -> Icons.Outlined.MeetingRoom
    JwxtSectionKind.PROFILE -> Icons.Outlined.Badge
    JwxtSectionKind.NOTICES -> Icons.Outlined.Notifications
}
