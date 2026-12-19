package com.upcpocket.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * Computes an inner corner radius concentric with its parent container:
 * `r = (outer - padding).coerceAtLeast(minRadius)`.
 */
fun concentricCornerRadius(
    outer: Dp,
    padding: Dp,
    minRadius: Dp = 4.dp,
): Dp = (outer - padding).coerceAtLeast(minRadius)

/** Creates a [RoundedCornerShape] concentric with an outer container and its inset padding. */
fun concentricRoundedCornerShape(
    outer: Dp,
    padding: Dp,
    minRadius: Dp = 4.dp,
): RoundedCornerShape = RoundedCornerShape(concentricCornerRadius(outer, padding, minRadius))

/** Applies tabular lining numerals (`tnum`) so changing digits do not shift adjacent UI. */
fun TextStyle.tabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

/**
 * Renders numeric values with tabular numerals and automatic step-down sizing before falling
 * back to ellipsis, preventing cramped dashboards from cutting digits.
 */
@Composable
fun CampusNumericText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    minFontSize: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
) {
    val resolvedColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val resolvedStyle = style.copy(
        color = resolvedColor,
        fontWeight = fontWeight ?: style.fontWeight,
    ).tabularNums()
    val maxSp = if (resolvedStyle.fontSize.isSpecified && resolvedStyle.fontSize.isSp) {
        resolvedStyle.fontSize.value
    } else {
        16f
    }
    val resolvedMin = when {
        minFontSize.isSpecified && minFontSize.isSp -> minFontSize.value.coerceAtMost(maxSp).sp
        else -> (maxSp * 0.72f).coerceAtLeast(11f).coerceAtMost(maxSp).sp
    }
    val resolvedMax = maxSp.sp
    val autoSize = if (resolvedMin < resolvedMax) {
        TextAutoSize.StepBased(
            minFontSize = resolvedMin,
            maxFontSize = resolvedMax,
            stepSize = 1.sp,
        )
    } else {
        null
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = resolvedStyle,
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = autoSize,
    )
}

/**
 * Draws horizontal scroll edge fade masks purely in the Draw phase so scrolling never triggers
 * recomposition. Each edge fade disappears when the scroll position reaches that boundary.
 */
fun Modifier.horizontalScrollEdgeFade(
    scrollState: ScrollState,
    fadeWidth: Dp = 20.dp,
): Modifier = horizontalEdgeFade(
    fadeWidth = fadeWidth,
    canScrollBackward = { scrollState.value > 0 },
    canScrollForward = { scrollState.value < scrollState.maxValue },
)

/** [LazyListState] overload of [horizontalScrollEdgeFade], evaluated purely in the Draw phase. */
fun Modifier.horizontalScrollEdgeFade(
    listState: LazyListState,
    fadeWidth: Dp = 20.dp,
): Modifier = horizontalEdgeFade(
    fadeWidth = fadeWidth,
    canScrollBackward = { listState.canScrollBackward },
    canScrollForward = { listState.canScrollForward },
)

private fun Modifier.horizontalEdgeFade(
    fadeWidth: Dp,
    canScrollBackward: () -> Boolean,
    canScrollForward: () -> Boolean,
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithCache {
        val requestedWidthPx = fadeWidth.toPx()
        val widthPx = requestedWidthPx.coerceAtMost(size.width * 0.35f).coerceAtLeast(0f)
        val startBrush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startX = 0f,
            endX = widthPx,
        )
        val endBrush = Brush.horizontalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startX = (size.width - widthPx).coerceAtLeast(0f),
            endX = size.width,
        )
        onDrawWithContent {
            drawContent()
            if (widthPx <= 0f || size.width <= 0f || size.height <= 0f) return@onDrawWithContent
            if (canScrollBackward()) {
                drawRect(
                    brush = startBrush,
                    topLeft = Offset.Zero,
                    size = Size(widthPx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (canScrollForward()) {
                val startX = (size.width - widthPx).coerceAtLeast(0f)
                drawRect(
                    brush = endBrush,
                    topLeft = Offset(startX, 0f),
                    size = Size(widthPx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
