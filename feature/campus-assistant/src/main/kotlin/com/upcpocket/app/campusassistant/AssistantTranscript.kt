package com.upcpocket.app.campusassistant

import android.icu.text.BreakIterator
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.upcpocket.app.ui.components.CampusTextButton
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import java.util.Locale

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
    LaunchedEffect(text, reveal, following, flushRevision, reduced, direct) {
        if (!reveal || reduced || direct || flushRevision > 0) {
            visible = total
            onProgress(visible)
            if (reveal) onRevealFinished()
            return@LaunchedEffect
        }
        if (!following) return@LaunchedEffect
        val start = visible
        val remaining = total - start
        if (remaining <= 0) { onRevealFinished(); return@LaunchedEffect }
        val durationNanos = ((remaining / 38f).coerceAtMost(.45f).coerceAtLeast(.18f) * 1_000_000_000L).toLong()
        var first = 0L
        var lastUpdate = 0L
        while (visible < total) {
            val frame = withFrameNanos { it }
            if (first == 0L) first = frame
            if (lastUpdate == 0L || frame - lastUpdate >= 33_000_000L || frame - first >= durationNanos) {
                visible = (start + (remaining * ((frame - first).toFloat() / durationNanos).coerceIn(0f, 1f)).toInt()).coerceAtMost(total)
                onProgress(visible)
                lastUpdate = frame
            }
        }
        onRevealFinished()
    }
    Text(text.subSequence(0, boundaries[visible.coerceIn(0, total)]),
        Modifier.clearAndSetSemantics { contentDescription = text.text }, style = style)
    }
}

/** A stable, full-row disclosure action with accessible expanded state. */
@Composable
internal fun AssistantDisclosureButton(expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable () -> Unit) {
    CampusTextButton(onClick = onToggle,
        modifier = modifier.semantics { stateDescription = if (expanded) "已展开" else "已折叠" }) {
        content()
        AssistantDisclosureChevron(expanded)
    }
}
