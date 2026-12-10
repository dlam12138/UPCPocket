package com.upcpocket.app.campusassistant

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.upcpocket.app.ui.components.lody.lodyFloatingSurface
import com.upcpocket.app.ui.components.rememberCampusReducedMotion

internal enum class AssistantComposerKeyboard {
    Awaiting, Docked, Floating, Closing;

    fun update(targetVisible: Boolean, insetVisible: Boolean, visible: Boolean): AssistantComposerKeyboard = when {
        this == Closing -> Closing
        targetVisible -> Docked
        this == Docked -> Closing
        this == Floating && !visible -> Closing
        visible && !insetVisible -> Floating
        else -> this
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantComposer(
    question: String,
    onQuestionChange: (String) -> Unit,
    status: String,
    providerId: String?,
    runtimeLabel: String,
    runtimeSelected: Boolean,
    configured: Boolean,
    pending: Boolean,
    revealing: Boolean,
    canSend: Boolean,
    onRuntimeConfig: () -> Unit,
    onConfigure: () -> Unit,
    onStop: () -> Unit,
    onShowFull: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    inputEnabled: Boolean = true,
    usage: @Composable () -> Unit = {},
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    var focused by remember { mutableStateOf(false) }
    var lastKeyboard by remember { mutableStateOf(AssistantComposerKeyboard.Awaiting) }
    val keyboardPhase = if (focused) {
        lastKeyboard.update(
            targetVisible = WindowInsets.imeAnimationTarget.getBottom(density) > 0,
            insetVisible = WindowInsets.ime.getBottom(density) > 0,
            visible = WindowInsets.isImeVisible,
        )
    } else AssistantComposerKeyboard.Awaiting
    SideEffect { if (lastKeyboard != keyboardPhase) lastKeyboard = keyboardPhase }
    LaunchedEffect(keyboardPhase) {
        if (keyboardPhase == AssistantComposerKeyboard.Closing) focus.clearFocus(force = true)
    }

    fun dismissInput() {
        focus.clearFocus(force = true)
        keyboard?.hide()
    }

    val editing = inputEnabled && focused && keyboardPhase != AssistantComposerKeyboard.Closing
    val reducedMotion = rememberCampusReducedMotion()
    val progress by animateFloatAsState(
        if (editing) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow),
        label = "assistant composer",
    )
    val expansion = progress.coerceIn(0f, 1f)
    val labelOpacity = ((expansion - .86f) / .14f).coerceIn(0f, 1f)
    val radius = lerp(32.dp, 18.dp, expansion)
    val placeholder = "发消息…（勿输学号、密码或验证码）"

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (status.isNotBlank()) {
            Text(
                status,
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Layout(
            modifier = Modifier.fillMaxWidth()
                .lodyFloatingSurface(shape = RoundedCornerShape(radius), surfaceAlpha = lerp(.92f, .97f, expansion))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            content = {
                BasicTextField(
                    value = question,
                    onValueChange = onQuestionChange,
                    enabled = inputEnabled,
                    modifier = Modifier.fillMaxWidth()
                        .onFocusChanged {
                            focused = it.isFocused
                            if (!it.isFocused) lastKeyboard = AssistantComposerKeyboard.Awaiting
                        }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .semantics { contentDescription = placeholder },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    minLines = if (editing || expansion > 0f) 3 else 1,
                    maxLines = if (editing || expansion > 0f) 10 else 1,
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (question.isEmpty()) {
                                Text(
                                    if (editing) placeholder else "发消息…",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                )
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(MaterialTheme.shapes.large)
                        .clickable(role = Role.Button) { dismissInput(); onRuntimeConfig() }
                        .semantics { contentDescription = "运行配置：$runtimeLabel" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        AssistantProviderMark(
                            provider = assistantProvider(providerId),
                            modifier = Modifier.size(22.dp).testTag("assistant-provider-mark"),
                            highlighted = runtimeSelected,
                        )
                    }
                    if (labelOpacity > 0f) {
                        Text(
                            text = runtimeLabel,
                            modifier = Modifier.weight(1f)
                                .graphicsLayer { alpha = labelOpacity }
                                .padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Box(Modifier.widthIn(max = 48.dp)) { usage() }
                AssistantActionButton(
                    configured = configured,
                    pending = pending,
                    revealing = revealing,
                    enabled = canSend,
                    onConfigure = { dismissInput(); onConfigure() },
                    onStop = onStop,
                    onShowFull = onShowFull,
                    onSend = onSend,
                    visualSize = lerp(29.dp, 32.dp, expansion),
                )
            },
        ) { children, constraints ->
            val width = constraints.maxWidth
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val action = children[3].measure(loose)
            val iconTarget = 48.dp.roundToPx()
            val usageButton = children[2].measure(loose.copy(maxWidth = (width - action.width - iconTarget).coerceAtLeast(0)))
            val trailingWidth = action.width + usageButton.width
            val providerMaxWidth = width - trailingWidth
            val providerCompactWidth = iconTarget.coerceAtMost(providerMaxWidth)
            val compactControls = providerCompactWidth + trailingWidth
            // Make room vertically before opening the controls across the field's former line.
            val rowWidthProgress = ((expansion - .67f) / .33f).coerceIn(0f, 1f)
            val fieldWidth = lerp(width - compactControls, width, rowWidthProgress)
            val providerWidth = lerp(providerCompactWidth, providerMaxWidth, rowWidthProgress)
            val provider = children[1].measure(loose.copy(minWidth = providerWidth, maxWidth = providerWidth))
            val controlsHeight = maxOf(provider.height, usageButton.height, action.height)
            val fieldMaxHeight = if (constraints.hasBoundedHeight) {
                (constraints.maxHeight - controlsHeight).coerceAtLeast(0)
            } else Constraints.Infinity
            val fieldPlaceable = children[0].measure(Constraints.fixedWidth(fieldWidth).copy(maxHeight = fieldMaxHeight))
            val editingHeight = maxOf(72.dp.roundToPx(), fieldPlaceable.height)
            val height = constraints.constrainHeight(controlsHeight + lerp(0, editingHeight, expansion))
            layout(width, height) {
                fieldPlaceable.placeRelative(0, 0)
                val controlsTop = height - controlsHeight
                provider.placeRelative(providerMaxWidth - providerWidth, controlsTop + (controlsHeight - provider.height) / 2)
                usageButton.placeRelative(providerMaxWidth, controlsTop + (controlsHeight - usageButton.height) / 2)
                action.placeRelative(width - action.width, controlsTop + (controlsHeight - action.height) / 2)
            }
        }
    }
}
