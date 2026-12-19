package com.upcpocket.app.campusassistant

import android.icu.text.BreakIterator
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal enum class AssistantFollowState { Following, ReadingHistory }
/** In a reversed list positive physical drag consumption moves the viewport toward history. */
internal fun assistantDistanceAfterDrag(distancePx: Float, consumedY: Float): Float = (distancePx + consumedY).coerceAtLeast(0f)
internal fun assistantShouldShowJump(follow: AssistantFollowState, newValidated: Boolean, distancePx: Float, thresholdPx: Float): Boolean =
    follow == AssistantFollowState.ReadingHistory && (newValidated || distancePx > thresholdPx)
internal fun assistantFollowAfterUserScroll(atBottom: Boolean): AssistantFollowState =
    if (atBottom) AssistantFollowState.Following else AssistantFollowState.ReadingHistory

/** UTF-16 offsets at ICU character boundaries, including surrogate and combining sequences. */
internal fun assistantGraphemeBoundaries(text: String): List<Int> {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    val boundaries = mutableListOf(0)
    while (true) {
        val next = iterator.next()
        if (next == BreakIterator.DONE) break
        boundaries += next
    }
    return boundaries
}

/** Only the active tail reads the animation cursor; the pre-parsed blocks stay stable. */
@Composable
internal fun AssistantAnimatedInline(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    reveal: Boolean,
    following: Boolean,
    flushRevision: Long,
    initialVisible: Int? = null,
    viewportHeightPx: Int = 0,
    onProgress: (Int) -> Unit = {},
    onRevealFinished: () -> Unit,
) {
    val reduced = rememberCampusReducedMotion()
    BoxWithConstraints(modifier) {
    val measurer = rememberTextMeasurer()
    val direct = remember(text, style, constraints.maxWidth, viewportHeightPx) {
        viewportHeightPx > 0 && constraints.hasBoundedWidth &&
            measurer.measure(text, style = style, constraints = Constraints(maxWidth = constraints.maxWidth)).size.height > viewportHeightPx * 2
    }
    val boundaries = remember(text) { assistantGraphemeBoundaries(text.text) }
    val total = boundaries.lastIndex
    var visible by remember(text) { mutableIntStateOf(initialVisible?.coerceIn(0, total) ?: if (reveal && !reduced) (total - 192).coerceAtLeast(0) else total) }
    var softFront by remember(text) { mutableIntStateOf(if (reveal && !reduced) visible else total + SOFT_EDGE_GRAPHEMES) }
    LaunchedEffect(text, reveal, following, flushRevision, reduced, direct) {
        if (!reveal || reduced || direct || flushRevision > 0) {
            visible = total
            softFront = total + SOFT_EDGE_GRAPHEMES
            onProgress(visible)
            if (reveal) onRevealFinished()
            return@LaunchedEffect
        }
        if (!following) return@LaunchedEffect
        val start = visible
        val targetFront = total + SOFT_EDGE_GRAPHEMES
        val remaining = targetFront - start
        if (remaining <= 0) { onRevealFinished(); return@LaunchedEffect }
        val durationNanos = ((remaining / 38f).coerceAtMost(.48f).coerceAtLeast(.20f) * 1_000_000_000L).toLong()
        var first = 0L
        var lastUpdate = 0L
        while (softFront < targetFront) {
            val frame = withFrameNanos { it }
            if (first == 0L) first = frame
            if (lastUpdate == 0L || frame - lastUpdate >= 33_000_000L || frame - first >= durationNanos) {
                val nextFront = (start + (remaining * ((frame - first).toFloat() / durationNanos).coerceIn(0f, 1f)).toInt()).coerceAtMost(targetFront)
                softFront = nextFront
                val nextVisible = nextFront.coerceAtMost(total)
                if (nextVisible > visible) {
                    visible = nextVisible
                    onProgress(visible)
                }
                lastUpdate = frame
            }
        }
        onRevealFinished()
    }
    val inkColor = if (style.color != Color.Unspecified) style.color else MaterialTheme.colorScheme.onSurface
    val displayText = if (!reveal || reduced || softFront >= total + SOFT_EDGE_GRAPHEMES) {
        text.subSequence(0, boundaries[visible.coerceIn(0, total)])
    } else {
        val shown = visible.coerceIn(0, total)
        val rawSlice = text.subSequence(0, boundaries[shown])
        val builder = androidx.compose.ui.text.AnnotatedString.Builder(rawSlice)
        val fadeStart = (softFront - SOFT_EDGE_GRAPHEMES).coerceAtLeast(0).coerceAtMost(shown)
        for (i in fadeStart until shown) {
            val dist = (softFront - i).toFloat()
            val alpha = (dist / SOFT_EDGE_GRAPHEMES).coerceIn(0.22f, 1f)
            builder.addStyle(
                androidx.compose.ui.text.SpanStyle(color = inkColor.copy(alpha = alpha)),
                boundaries[i],
                boundaries[i + 1],
            )
        }
        builder.toAnnotatedString()
    }
    Text(displayText,
        Modifier.clearAndSetSemantics { contentDescription = text.text }, style = style)
    }
}

private const val SOFT_EDGE_GRAPHEMES = 8

@Composable
internal fun AssistantDisclosureButton(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .excludesKeyboardTapDismiss()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(end = 8.dp)) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                content()
            }
        }
        AssistantDisclosureChevron(expanded)
    }
}

/** The reversed list reports offsets from the bottom. Preserve the edge nearest the header. */
internal fun assistantDisclosureDelta(
    oldOffset: Int, oldSize: Int, newOffset: Int, newSize: Int,
): Float = ((newOffset + newSize) - (oldOffset + oldSize)).toFloat()

@Composable
internal fun rememberAssistantDisclosureAnchor(state: LazyListState, sessionId: String?): AssistantDisclosureAnchor {
    val view = LocalView.current
    val anchor = remember(view, state, sessionId) { AssistantDisclosureAnchor(view, state) }
    DisposableEffect(view, anchor) {
        val listener = ViewTreeObserver.OnPreDrawListener(anchor::restoreBeforeDraw)
        view.viewTreeObserver.addOnPreDrawListener(listener)
        onDispose {
            view.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
        }
    }
    return anchor
}

internal class AssistantDisclosureAnchor(private val view: View, private val state: LazyListState) {
    private data class Pending(
        val key: String,
        val previousLayout: LazyListLayoutInfo,
        val offset: Int,
        val size: Int,
        val expectedIndex: Int,
        val insertedRows: Int,
        val waitedForLayout: Boolean = false,
    )

    private var pending: Pending? = null

    fun toggle(key: String, insertedRows: Int = 0, change: () -> Unit) {
        val layout = state.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.key == key }
        pending = if (row != null && !state.isScrollInProgress) {
            Pending(key, layout, row.offset, row.size, row.index + insertedRows, insertedRows)
        } else {
            null
        }
        change()
        if (pending != null) view.postInvalidateOnAnimation()
    }

    internal fun restoreBeforeDraw(): Boolean {
        val anchor = pending ?: return true
        pending = null
        if (state.isScrollInProgress) return true
        val layout = state.layoutInfo
        if (layout === anchor.previousLayout) {
            // An unchanged layout can draw, but expire the anchor if nothing remeasures.
            if (!anchor.waitedForLayout) {
                pending = anchor.copy(waitedForLayout = true)
                view.postInvalidateOnAnimation()
            }
            return true
        }
        val row = layout.visibleItemsInfo.firstOrNull { it.key == anchor.key }
        if (row != null) {
            val delta = assistantDisclosureDelta(anchor.offset, anchor.size, row.offset, row.size)
            if (delta != 0f && state.dispatchRawDelta(delta) != 0f) {
                // A raw scroll may update only the placement pass. Let those placements
                // reach the view before drawing the expanded or collapsed heading.
                view.requestLayout()
                return false
            }
        } else if (anchor.insertedRows != 0 &&
            layout.totalItemsCount == anchor.previousLayout.totalItemsCount + anchor.insertedRows &&
            anchor.expectedIndex in 0 until layout.totalItemsCount
        ) {
            // If expanded results pushed the heading outside the measured rows, position it
            // directly at its previous offset and skip this draw while Compose remeasures.
            state.requestScrollToItem(anchor.expectedIndex, -anchor.offset)
            view.requestLayout()
            return false
        }
        return true
    }
}

@Composable
internal fun Modifier.assistantTranscriptScrollbar(
    state: LazyListState,
    topPadding: Dp,
    bottomPadding: Dp,
): Modifier {
    val indicator = state.scrollIndicatorState ?: return this
    val reducedMotion = rememberCampusReducedMotion()
    var visible by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling && visible) delay(500)
            visible = scrolling
        }
    }
    val alpha = animateFloatAsState(
        targetValue = if (visible) .42f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(180),
        label = "assistant transcript scrollbar",
    )
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    return drawWithContent {
        drawContent()
        if (alpha.value <= 0f) return@drawWithContent
        val viewport = indicator.viewportSize
        val content = indicator.contentSize
        val scrollOffset = indicator.scrollOffset
        val trackHeight = size.height - topPadding.toPx() - bottomPadding.toPx()
        if (viewport <= 0 || content <= viewport || content == Int.MAX_VALUE ||
            scrollOffset == Int.MAX_VALUE || trackHeight <= 0f
        ) return@drawWithContent
        val thumbHeight = (trackHeight * viewport.toFloat() / content)
            .coerceIn(24.dp.toPx().coerceAtMost(trackHeight), trackHeight)
        // Foundation's indicator already accounts for reverseLayout.
        val progressFromTop = (scrollOffset.toFloat() / (content - viewport)).coerceIn(0f, 1f)
        val thumbWidth = 3.dp.toPx()
        val x = if (layoutDirection == LayoutDirection.Ltr) size.width - thumbWidth - 4.dp.toPx() else 4.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(x, topPadding.toPx() + progressFromTop * (trackHeight - thumbHeight)),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = CornerRadius(thumbWidth / 2),
            alpha = alpha.value,
        )
    }
}

@Composable
internal fun AssistantReplyActions(
    text: String,
    usage: TokenUsage?,
    onRegenerate: () -> Unit,
    regenerateEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AssistantCopyAction(text, description = "复制回复")
        TranscriptIconButton(TranscriptIcon.Regenerate, "重新生成", onRegenerate, regenerateEnabled)
        usage?.let {
            Text(
                "${it.total} tokens",
                modifier = Modifier.padding(start = 4.dp).clearAndSetSemantics {
                    contentDescription = "输入 ${it.prompt}，输出 ${it.completion}，共 ${it.total} tokens"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun AssistantCopyAction(text: String, description: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableIntStateOf(0) }
    LaunchedEffect(copied) {
        if (copied != 0) {
            delay(1_500)
            copied = 0
        }
    }
    TranscriptIconButton(
        icon = if (copied > 0) TranscriptIcon.Check else TranscriptIcon.Copy,
        description = if (copied > 0) "已复制" else description,
        onClick = {
            clipboard.setText(AnnotatedString(text))
            copied++
        },
    )
}

private enum class TranscriptIcon(val vector: ImageVector) {
    Copy(transcriptIcon("copy") {
        moveTo(9f, 9f); horizontalLineTo(20f); verticalLineTo(21f); horizontalLineTo(9f); close()
        moveTo(5f, 17f); verticalLineTo(4f); horizontalLineTo(16f)
    }),
    Check(transcriptIcon("check") {
        moveTo(5f, 12f); lineTo(10f, 17f); lineTo(19f, 7f)
    }),
    Regenerate(transcriptIcon("regenerate") {
        moveTo(20f, 4f); verticalLineTo(10f); horizontalLineTo(14f)
        moveTo(20f, 10f); curveTo(18f, 2f, 6f, 2f, 4f, 11f)
        curveTo(2f, 21f, 17f, 24f, 20f, 15f)
    }),
}

private fun transcriptIcon(name: String, body: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 16.dp, 16.dp, 24f, 24f).path(
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = body,
    ).build()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranscriptIconButton(icon: TranscriptIcon, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.excludesKeyboardTapDismiss()) {
            Icon(icon.vector, description, Modifier.size(16.dp), tint =
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f))
        }
    }
}
