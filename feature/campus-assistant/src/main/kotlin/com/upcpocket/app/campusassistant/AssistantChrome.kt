package com.upcpocket.app.campusassistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.lody.LodyMotion
import com.upcpocket.app.ui.components.lody.LodySpring
import com.upcpocket.app.ui.components.lody.lodyGlassPress
import com.upcpocket.app.ui.components.lody.lodyTactilePress
import com.upcpocket.app.ui.components.lody.rememberLodyGlassPress
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.theme.LocalUiStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class AssistantIcon { Back, History, New, Settings, Send, Stop, ShowFull, Delete }

internal fun assistantIcon(icon: AssistantIcon): ImageVector = ImageVector.Builder(
    name = "assistant-${icon.name}", defaultWidth = 16.dp, defaultHeight = 16.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    if (icon == AssistantIcon.Stop) {
        path(fill = SolidColor(Color.Black)) { moveTo(3f, 3f); lineTo(21f, 3f); lineTo(21f, 21f); lineTo(3f, 21f); close() }
    } else {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            when (icon) {
                AssistantIcon.Back -> { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
                AssistantIcon.History -> { moveTo(4f, 6f); lineTo(20f, 6f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 18f); lineTo(20f, 18f) }
                AssistantIcon.New -> { moveTo(12f, 4f); lineTo(12f, 20f); moveTo(4f, 12f); lineTo(20f, 12f) }
                AssistantIcon.Settings -> { moveTo(12f, 3f); lineTo(14f, 5f); lineTo(17f, 5f); lineTo(19f, 8f); lineTo(19f, 10f); lineTo(21f, 12f); lineTo(19f, 14f); lineTo(19f, 16f); lineTo(17f, 19f); lineTo(14f, 19f); lineTo(12f, 21f); lineTo(10f, 19f); lineTo(7f, 19f); lineTo(5f, 16f); lineTo(5f, 14f); lineTo(3f, 12f); lineTo(5f, 10f); lineTo(5f, 8f); lineTo(7f, 5f); lineTo(10f, 5f); close(); moveTo(15f, 12f); curveTo(15f, 16f, 9f, 16f, 9f, 12f); curveTo(9f, 8f, 15f, 8f, 15f, 12f) }
                AssistantIcon.Send -> { moveTo(12f, 20f); lineTo(12f, 4f); moveTo(6f, 10f); lineTo(12f, 4f); lineTo(18f, 10f) }
                AssistantIcon.ShowFull -> { moveTo(12f, 4f); lineTo(12f, 20f); moveTo(6f, 14f); lineTo(12f, 20f); lineTo(18f, 14f) }
                AssistantIcon.Delete -> { moveTo(5f, 6f); lineTo(19f, 6f); moveTo(9f, 3f); lineTo(15f, 3f); moveTo(7f, 6f); lineTo(8f, 20f); lineTo(16f, 20f); lineTo(17f, 6f); moveTo(10f, 10f); lineTo(10f, 16f); moveTo(14f, 10f); lineTo(14f, 16f) }
                AssistantIcon.Stop -> Unit
            }
        }
    }
}.build()

/** One accessible 48dp target with a smaller optical surface; the surface never handles clicks. */
@Composable
internal fun AssistantCircleButton(icon: AssistantIcon, description: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, visualSize: Dp = 48.dp,
    iconSize: Dp = 24.dp, content: (@Composable () -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    val glass = LocalUiStyle.current == UiStyle.LODY_GLASS
    val press = rememberLodyGlassPress(interaction, enabled)
    val surface = if (glass) Modifier.lodyGlassPress(press, growth = .06f)
        .lodyFloatingCapsule(pressAmount = { press.press })
    else Modifier.lodyTactilePress(interaction, pressedScale = .96f, enabled = enabled)
        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
    Box(modifier.size(48.dp).clickable(interactionSource = interaction, indication = null, enabled = enabled,
        role = Role.Button, onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(visualSize).then(surface).testTag("assistant-circle"), contentAlignment = Alignment.Center) {
            if (content != null) content() else Icon(remember(icon) { assistantIcon(icon) }, contentDescription = null,
                modifier = Modifier.size(iconSize).testTag("assistant-icon"), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f))
        }
    }
}

/** Receives only a phase enum; model text stays behind the protocol validation gate. */
@Composable
internal fun AssistantReceivingIndicator(active: Boolean, stage: ReceivingStage?) {
    var showDot by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val reduced = rememberCampusReducedMotion()
    LaunchedEffect(active, reduced) {
        showDot = false
        if (active) {
            visible = true
            delay(120)
            showDot = true
        } else if (visible) {
            if (!reduced) delay(120)
            visible = false
        }
    }
    val visibility = animateFloatAsState(
        targetValue = if (active && showDot) 1f else 0f,
        animationSpec = tween(if (reduced) 0 else 120, easing = LodyMotion.smoothOut),
        label = "receiving visibility",
    )
    val label = when (stage) {
        ReceivingStage.THINKING -> "正在思考"
        ReceivingStage.BODY -> "正在生成回复"
        null -> "等待模型回复"
    }
    if (!visible) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val color = MaterialTheme.colorScheme.primary
        if (active && showDot && !reduced) {
            // Leaving this branch cancels the infinite transition immediately, including when the
            // page becomes inactive or the item leaves the lazy list viewport.
            val transition = rememberInfiniteTransition(label = "assistant receiving")
            val alpha = transition.animateFloat(1f, .45f,
                infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "receiving dot")
            Canvas(Modifier.size(7.dp)) { drawCircle(color, alpha = visibility.value * alpha.value) }
        } else {
            Canvas(Modifier.size(7.dp)) { drawCircle(color, alpha = visibility.value) }
        }
    }
}

/** One semantic action occupies the composer slot throughout a request/reveal transition. */
@Composable
internal fun AssistantActionButton(
    configured: Boolean, pending: Boolean, revealing: Boolean, enabled: Boolean,
    onConfigure: () -> Unit, onStop: () -> Unit, onShowFull: () -> Unit, onSend: () -> Unit,
) {
    val action = when {
        !configured -> "设置"
        pending -> "停止生成"
        revealing -> "显示全文"
        else -> "发送"
    }
    val actionEnabled = action != "发送" || enabled
    val reduced = rememberCampusReducedMotion()
    AssistantCircleButton(
        icon = when (action) { "设置" -> AssistantIcon.Settings; "停止生成" -> AssistantIcon.Stop; "显示全文" -> AssistantIcon.ShowFull; else -> AssistantIcon.Send },
        description = action,
        onClick = when (action) { "设置" -> onConfigure; "停止生成" -> onStop; "显示全文" -> onShowFull; else -> onSend },
        enabled = actionEnabled,
        visualSize = 29.dp, iconSize = 16.dp,
    ) {
        AnimatedContent(targetState = action, transitionSpec = {
            if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            else (fadeIn(tween(120, easing = LodyMotion.smoothOut)) + scaleIn(LodySpring.snappy(), initialScale = .86f)) togetherWith
                (fadeOut(tween(120, easing = LodyMotion.smoothOut)) + scaleOut(LodySpring.snappy(), targetScale = .86f))
        }, label = "assistant action") { current ->
            val icon = when (current) { "设置" -> AssistantIcon.Settings; "停止生成" -> AssistantIcon.Stop; "显示全文" -> AssistantIcon.ShowFull; else -> AssistantIcon.Send }
            Icon(remember(icon) { assistantIcon(icon) }, contentDescription = null,
                modifier = Modifier.size(16.dp).testTag("assistant-icon"),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (actionEnabled) 1f else .38f))
        }
    }
}

/** The caller owns one-shot eligibility by turn id outside the lazy item. */
@Composable
internal fun AssistantEntryMotion(
    play: Boolean,
    onConsumed: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduced = rememberCampusReducedMotion()
    val opacity = remember { Animatable(if (play && !reduced) 0f else 1f) }
    val position = remember { Animatable(if (play && !reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (play) {
            // Consume before animation: scrolling away mid-animation must not replay it.
            onConsumed()
            if (!reduced) {
                launch { opacity.animateTo(1f, tween(160, easing = LodyMotion.smoothOut)) }
                launch { position.animateTo(0f, LodySpring.spatial()) }
            }
        }
    }
    Box(modifier.graphicsLayer {
        alpha = opacity.value
        translationY = 8.dp.toPx() * position.value
    }) { content() }
}

/** The title owns click and state semantics; the glyph has no separate semantic node. */
@Composable
internal fun AssistantDisclosureChevron(expanded: Boolean) {
    val reduced = rememberCampusReducedMotion()
    val angle = animateFloatAsState(
        if (expanded) 0f else -90f,
        tween(if (reduced) 0 else 160, easing = LodyMotion.softInOut),
        label = "assistant disclosure",
    )
    Text("▾", Modifier.rotate(angle.value).clearAndSetSemantics {})
}

/** Keeps one fixed target; an exiting visual cannot receive clicks or focus. */
@Composable
internal fun AssistantJumpToBottom(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val reduced = rememberCampusReducedMotion()
    val duration = if (reduced) 0 else 320
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(duration, easing = LodyMotion.softInOut)),
        exit = fadeOut(tween(duration, easing = LodyMotion.softInOut)),
    ) {
        val interactionModifier = if (visible) Modifier.semantics { contentDescription = "回到底部" }
            else Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
        Box(Modifier.padding(7.dp)) {
            AssistantCircleButton(AssistantIcon.ShowFull, "回到底部", onClick,
                enabled = visible, modifier = interactionModifier)
        }
    }
}
