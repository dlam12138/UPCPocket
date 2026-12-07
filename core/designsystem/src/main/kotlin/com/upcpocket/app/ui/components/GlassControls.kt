@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.upcpocket.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SelectableChipElevation
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabPosition
import androidx.compose.material3.TabRow
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
import com.upcpocket.app.ui.components.lody.lodyGlassPress
import com.upcpocket.app.ui.components.lody.rememberLodyGlassPress
import com.upcpocket.app.ui.theme.LocalHasCustomBackground
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UPC_BRAND_BLUE
import com.upcpocket.app.ui.theme.UPC_DARK_FILLED_BUTTON_BLUE
import com.upcpocket.app.ui.theme.UPC_DARK_SELECTED_CHIP_BLUE
import com.upcpocket.app.ui.theme.UPC_DARK_SWITCH_TRACK_BLUE
import com.upcpocket.app.ui.theme.UPC_LIGHT_SWITCH_UNCHECKED_BORDER
import com.upcpocket.app.ui.theme.UPC_LIGHT_SWITCH_UNCHECKED_TRACK
import com.upcpocket.app.ui.theme.isDarkTheme

/**
 * 小控件复用 Material 3 的交互、状态与无障碍语义。
 * 光泽只随按压或选中状态变化，不单独采集或模糊背景。
 */
internal val LocalGlassInputIcon = staticCompositionLocalOf { false }

@Composable
private fun isGlassControl() = LocalUiStyle.current.usesGlassMaterials

@Composable
private fun isCommaControl() = LocalUiStyle.current == UiStyle.COMMA_GLASS

@Composable
private fun isUpcControl() = LocalUiStyle.current == UiStyle.UPC

@Composable
private fun isUpcDarkControl() = isUpcControl() && isDarkTheme()

@Composable
private fun glassInteractions(source: MutableInteractionSource?): MutableInteractionSource? =
    if (source != null || !isGlassControl()) source else remember { MutableInteractionSource() }

@Composable
private fun clickableInteractions(source: MutableInteractionSource?): MutableInteractionSource =
    source ?: remember { MutableInteractionSource() }

@Composable
internal fun commaControlBacking(): Color =
    Color(if (isDarkTheme()) 0xFF29292B else 0xFFE4E4E6).copy(alpha = 0.96f)

@Composable
private fun commaControlTint(fill: Color): Color =
    if (fill.isSpecified && fill.alpha > 0f) fill else MaterialTheme.colorScheme.surfaceContainerHigh

/** Compare both gradient ends at the smallest and largest supported pane sizes. */
@Composable
private fun commaControlContent(fill: Color, content: Color): Color {
    if (!content.isSpecified) return content
    val scheme = MaterialTheme.colorScheme
    val backing = commaControlBacking()
    val tint = commaControlTint(fill)
    val dark = isDarkTheme()
    val backgrounds = listOf(Color.Black, Color.White).flatMap { wallpaper ->
        val base = backing.compositeOver(wallpaper)
        listOf(
            commaStaticTint(tint, dark, false, 0f, bottom = false).compositeOver(base),
            commaStaticTint(tint, dark, false, 0f, bottom = true).compositeOver(base),
            commaStaticTint(tint, dark, false, 1f, bottom = false).compositeOver(base),
            commaStaticTint(tint, dark, false, 1f, bottom = true).compositeOver(base),
        )
    }
    fun minimumContrast(foreground: Color): Float = backgrounds.minOf { background ->
        val a = foreground.compositeOver(background).luminance()
        val b = background.luminance()
        (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }
    if (minimumContrast(content) >= 4.5f) return content
    return listOf(scheme.onSurface, Color.White, Color.Black).maxBy { minimumContrast(it) }
}

@Composable
private fun glassControlContent(tint: Color, content: Color): Color {
    if (!content.isSpecified || !tint.isSpecified || tint.alpha == 0f) return content
    val scheme = MaterialTheme.colorScheme
    val backdrop = tint.compositeOver(scheme.surface)
    val backgroundLight = backdrop.luminance()
    val foregroundLight = content.compositeOver(backdrop).luminance()
    val contrast = (maxOf(backgroundLight, foregroundLight) + 0.05f) /
        (minOf(backgroundLight, foregroundLight) + 0.05f)
    return if (contrast >= 4.5f) content else scheme.onSurface
}

@Composable
private fun Modifier.glassControlDecoration(
    shape: Shape,
    interactions: MutableInteractionSource?,
    enabled: Boolean = true,
    outlined: Boolean = false,
    fill: Color = Color.Unspecified,
): Modifier {
    if (!isGlassControl() || !enabled) return this
    if (isCommaControl()) {
        if (LocalGlassInputIcon.current) return glassPressHighlight(shape, interactions)
        if (!fill.isSpecified) return glassPressHighlight(shape, interactions)
        val color = commaControlTint(fill)
        return background(commaControlBacking(), shape)
            .commaControlGlassPane(shape, color).glassPressHighlight(shape, interactions)
    }
    val decorated = glassPressHighlight(shape, interactions).glassHighlight(shape)
    return if (outlined) decorated.border(glassBorder(), shape) else decorated
}

/** 按压反馈仅围绕原生 22dp 指示器绘制。 */
@Composable
private fun Modifier.glassToggleDecoration(
    shape: Shape,
    interactions: MutableInteractionSource?,
    enabled: Boolean,
): Modifier {
    if (!isGlassControl() || !enabled) return this
    return glassPressHighlight(shape, interactions, indicatorSize = 22.dp)
}

@Composable
private fun Modifier.glassSwitchGlint(checked: Boolean, enabled: Boolean): Modifier {
    if (!isGlassControl() || !enabled) return this

    val position = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.69f, stiffness = 420f),
        label = "Glass switch reflection",
    )
    return drawWithCache {
        val trackWidth = 52.dp.toPx().coerceAtMost(size.width)
        val trackHeight = 32.dp.toPx().coerceAtMost(size.height)
        val glintWidth = 14.dp.toPx().coerceAtMost(trackWidth / 3f)
        val glintHeight = 3.dp.toPx()
        val inset = 8.dp.toPx().coerceAtMost((trackWidth - glintWidth) / 2f)
        val glintSize = Size(glintWidth, glintHeight)
        val glintTop = (size.height - trackHeight) / 2f + 2.dp.toPx()
        val mirrored = layoutDirection == LayoutDirection.Rtl
        val brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.48f to Color.White,
            1f to Color.Transparent,
            endX = glintWidth.coerceAtLeast(1f),
        )
        onDrawWithContent {
            drawContent()
            val amount = position.value.coerceIn(0f, 1f)
            val horizontal = if (mirrored) 1f - amount else amount
            val x = (size.width - trackWidth) / 2f +
                lerp(inset, trackWidth - inset - glintWidth, horizontal)
            translate(x, glintTop) {
                drawRoundRect(
                    brush,
                    size = glintSize,
                    cornerRadius = CornerRadius(glintHeight / 2f),
                    alpha = 0.25f + 1.9f * amount * (1f - amount),
                )
            }
        }
    }
}

@Composable
private fun Modifier.glassTabSelection(selected: Boolean): Modifier {
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val opacity = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(
            durationMillis = CampusMotion.MICRO_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
        label = "Glass tab selection",
    )
    return drawWithCache {
        val outline = CircleShape.createOutline(size, layoutDirection, this)
        onDrawBehind {
            val alpha = opacity.value
            if (alpha > 0f) drawOutline(outline, color = fill, alpha = alpha)
        }
    }
}

@Composable
private fun commaDisabledOnWallpaper(): Boolean =
    isCommaControl() && LocalHasCustomBackground.current && !LocalGlassInputIcon.current

@Composable
private fun commaDisabledButtonColors(colors: ButtonColors): ButtonColors = colors.copy(
    disabledContainerColor = commaControlBacking(),
    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
)

@Composable
private fun commaDisabledIconColors(colors: IconButtonColors): IconButtonColors = colors.copy(
    disabledContainerColor = commaControlBacking(),
    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
)

@Composable
private fun glassButtonColors(colors: ButtonColors): ButtonColors {
    if (!isGlassControl()) return colors
    val tint = glassSurfaceColor(colors.containerColor)
    return colors.copy(
        containerColor = if (isCommaControl()) Color.Transparent else tint,
        contentColor = if (isCommaControl()) commaControlContent(colors.containerColor, colors.contentColor)
            else glassControlContent(tint, colors.contentColor),
        disabledContainerColor = glassSurfaceColor(colors.disabledContainerColor),
    )
}

@Composable
private fun glassIconColors(colors: IconButtonColors): IconButtonColors {
    if (!isGlassControl() || (isCommaControl() && LocalGlassInputIcon.current)) return colors
    val tint = glassSurfaceColor(colors.containerColor)
    return colors.copy(
        containerColor = if (isCommaControl()) Color.Transparent else tint,
        contentColor = if (isCommaControl()) commaControlContent(colors.containerColor, colors.contentColor)
            else glassControlContent(tint, colors.contentColor),
        disabledContainerColor = glassSurfaceColor(colors.disabledContainerColor),
    )
}

@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    val defaultColors = ButtonDefaults.buttonColors()
    val resolvedColors = if (isUpcDarkControl() && colors == defaultColors) {
        colors.copy(
            containerColor = UPC_DARK_FILLED_BUTTON_BLUE,
            contentColor = Color.White,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    } else {
        glassButtonColors(colors)
    }
    val resolvedBorder = when {
        isCommaControl() && enabled -> border
        isGlassControl() && enabled -> glassBorder()
        isUpcDarkControl() && enabled && border == null && colors == defaultColors ->
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
        else -> border
    }
    Button(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, enabled, fill = colors.containerColor),
        enabled = enabled,
        shape = shape,
        colors = if (isCommaControl() && !enabled) {
            if (commaDisabledOnWallpaper()) commaDisabledButtonColors(colors) else colors
        } else resolvedColors,
        elevation = if (isGlassControl()) null else elevation,
        border = resolvedBorder,
        contentPadding = contentPadding,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, enabled, fill = colors.containerColor),
        enabled = enabled,
        shape = shape,
        colors = if (isCommaControl() && !enabled) {
            if (commaDisabledOnWallpaper()) commaDisabledButtonColors(colors) else colors
        } else glassButtonColors(colors),
        elevation = if (isGlassControl()) null else elevation,
        border = if (isCommaControl() && enabled) null else if (isGlassControl() && enabled) glassBorder() else border,
        contentPadding = contentPadding,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    TextButton(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, enabled, fill = colors.containerColor),
        enabled = enabled,
        shape = shape,
        colors = if (isCommaControl() && !enabled) {
            if (commaDisabledOnWallpaper()) commaDisabledButtonColors(colors) else colors
        } else glassButtonColors(colors),
        elevation = if (isGlassControl()) null else elevation,
        border = if (isCommaControl() && enabled) null else if (isGlassControl() && enabled) glassBorder() else border,
        contentPadding = contentPadding,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.filledTonalShape,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    elevation: ButtonElevation? = ButtonDefaults.filledTonalButtonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, enabled, fill = colors.containerColor),
        enabled = enabled,
        shape = shape,
        colors = if (isCommaControl() && !enabled) {
            if (commaDisabledOnWallpaper()) commaDisabledButtonColors(colors) else colors
        } else glassButtonColors(colors),
        elevation = if (isGlassControl()) null else elevation,
        border = if (isCommaControl() && enabled) null else if (isGlassControl() && enabled) glassBorder() else border,
        contentPadding = contentPadding,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = IconButtonDefaults.standardShape,
    content: @Composable () -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    IconButton(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, enabled, outlined = true, fill = colors.containerColor),
        enabled = enabled,
        shape = shape,
        colors = if (isCommaControl() && !enabled) {
            if (commaDisabledOnWallpaper()) commaDisabledIconColors(colors) else colors
        } else glassIconColors(colors),
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = IconButtonDefaults.filledShape,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    val inLodyTopBar = LocalUiStyle.current.usesLodyGlass && LocalInLodyTopBarAction.current
    val resolvedColors = when {
        inLodyTopBar -> IconButtonDefaults.iconButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        isCommaControl() && !enabled -> if (commaDisabledOnWallpaper()) commaDisabledIconColors(colors) else colors
        else -> glassIconColors(colors)
    }
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, enabled, outlined = true, fill = colors.containerColor),
        enabled = enabled,
        shape = shape,
        colors = resolvedColors,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = FloatingActionButtonDefaults.shape,
    containerColor: Color = FloatingActionButtonDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    if (LocalUiStyle.current.usesLodyGlass) {
        val glassPress = rememberLodyGlassPress(interactions)
        FloatingActionButton(
            onClick = onClick,
            modifier = modifier
                .lodyGlassPress(glassPress)
                .lodyFloatingCapsule(pressAmount = { glassPress.press }),
            shape = CircleShape,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            interactionSource = interactions,
            content = content,
        )
        return
    }
    val glass = isGlassControl()
    val tint = glassSurfaceColor(containerColor)
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f)
            .glassControlDecoration(shape, interactions, outlined = true, fill = containerColor),
        shape = shape,
        containerColor = if (isCommaControl()) Color.Transparent else tint,
        contentColor = if (isCommaControl()) commaControlContent(containerColor, contentColor)
            else if (glass) glassControlContent(tint, contentColor) else contentColor,
        elevation = if (glass) FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp) else elevation,
        interactionSource = interactions,
        content = content,
    )
}

@Composable
fun GlassFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    shape: Shape = FilterChipDefaults.shape,
    colors: SelectableChipColors = FilterChipDefaults.filterChipColors(),
    elevation: SelectableChipElevation? = FilterChipDefaults.filterChipElevation(),
    border: BorderStroke? = FilterChipDefaults.filterChipBorder(enabled, selected),
    interactionSource: MutableInteractionSource? = null,
    paintSelection: Boolean = true,
) {
    val interactions = clickableInteractions(interactionSource)
    val glass = isGlassControl()
    val comma = isCommaControl()
    val upc = isUpcControl()
    val dark = isDarkTheme()
    val defaultChipColors = FilterChipDefaults.filterChipColors()
    val defaultChipBorder = FilterChipDefaults.filterChipBorder(enabled, selected)
    val animatedGlassColor = if (glass && paintSelection) {
        animateColorAsState(
            targetValue = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = if (comma) 0.30f else 0.16f)
            } else {
                Color.Transparent
            },
            animationSpec = CampusMotion.snappySpring(),
            label = "Glass filter chip selection",
        ).value
    } else {
        Color.Unspecified
    }
    val commaChipFill = if (comma && paintSelection) {
        val neutral = commaStaticTint(MaterialTheme.colorScheme.surfaceContainerHigh, dark, false, 0f, bottom = false)
            .compositeOver(commaControlBacking())
        animatedGlassColor.compositeOver(neutral)
    } else Color.Transparent
    val resolvedColors = when {
        !paintSelection -> colors.copy(
            containerColor = Color.Transparent, selectedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent, disabledSelectedContainerColor = Color.Transparent,
        )
        comma -> colors.copy(
            containerColor = commaChipFill,
            selectedContainerColor = commaChipFill,
            disabledContainerColor = commaChipFill,
            disabledSelectedContainerColor = commaChipFill,
        ).let { resolved ->
            if (colors == defaultChipColors) resolved.copy(
                labelColor = MaterialTheme.colorScheme.onSurface,
                selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                leadingIconColor = MaterialTheme.colorScheme.onSurface,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
                trailingIconColor = MaterialTheme.colorScheme.onSurface,
                selectedTrailingIconColor = MaterialTheme.colorScheme.onSurface,
                disabledLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                disabledLeadingIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            ) else resolved
        }
        glass -> colors.copy(
            containerColor = animatedGlassColor,
            selectedContainerColor = animatedGlassColor,
            disabledContainerColor = Color.Transparent,
            disabledSelectedContainerColor = Color.Transparent,
        )
        upc && dark && colors == defaultChipColors -> colors.copy(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            labelColor = MaterialTheme.colorScheme.onSurface,
            leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = UPC_DARK_SELECTED_CHIP_BLUE,
            selectedLabelColor = Color.White,
            selectedLeadingIconColor = Color.White,
            selectedTrailingIconColor = Color.White,
        )
        upc && !dark && colors == defaultChipColors -> colors.copy(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            labelColor = MaterialTheme.colorScheme.onSurface,
            leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = UPC_BRAND_BLUE,
            selectedLabelColor = Color.White,
            selectedLeadingIconColor = Color.White,
            selectedTrailingIconColor = Color.White,
        )
        else -> colors
    }
    val resolvedBorder = when {
        comma && paintSelection -> BorderStroke(
            0.5.dp,
            Brush.verticalGradient(
                listOf(
                    animatedGlassColor.copy(alpha = animatedGlassColor.alpha * 0.35f)
                        .compositeOver(Color.White.copy(alpha = if (dark) 0.22f else 0.42f)),
                    Color.White.copy(alpha = if (dark) 0.06f else 0.16f),
                    Color.Black.copy(alpha = if (dark) 0.12f else 0.08f),
                ),
            ),
        )
        comma -> null
        glass && enabled -> glassBorder()
        upc && dark && enabled && border == defaultChipBorder -> if (selected) {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        } else {
            BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f))
        }
        upc && !dark && enabled && border == defaultChipBorder -> if (selected) {
            null
        } else {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        }
        else -> border
    }
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.98f).let {
            when {
                comma -> it
                glass && enabled -> it.glassPressHighlight(shape, interactions)
                else -> it
            }
        },
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = shape,
        colors = resolvedColors,
        elevation = if (glass) null else elevation,
        border = resolvedBorder,
        interactionSource = interactions,
    )
}

@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = glassInteractions(interactionSource)
    val checkedTint = glassSurfaceColor(colors.checkedTrackColor)
    val upc = isUpcControl()
    val dark = isDarkTheme()
    val defaultSwitchColors = SwitchDefaults.colors()
    val resolvedColors = when {
        isGlassControl() -> colors.copy(
            checkedTrackColor = checkedTint,
            checkedThumbColor = glassControlContent(checkedTint, colors.checkedThumbColor),
            uncheckedTrackColor = Color.Transparent,
            disabledCheckedTrackColor = glassSurfaceColor(colors.disabledCheckedTrackColor),
            disabledUncheckedTrackColor = Color.Transparent,
        )
        upc && dark && colors == defaultSwitchColors -> colors.copy(
            checkedThumbColor = Color.White,
            checkedTrackColor = UPC_DARK_SWITCH_TRACK_BLUE,
            checkedBorderColor = Color.Transparent,
            checkedIconColor = UPC_DARK_SWITCH_TRACK_BLUE,
            uncheckedThumbColor = Color(0xFFADB5C2),
            uncheckedTrackColor = Color(0xFF262A33),
            uncheckedBorderColor = Color(0xFF474E5C),
            uncheckedIconColor = Color(0xFF1B1E24),
        )
        upc && !dark && colors == defaultSwitchColors -> colors.copy(
            checkedThumbColor = Color.White,
            checkedTrackColor = UPC_BRAND_BLUE,
            checkedBorderColor = Color.Transparent,
            checkedIconColor = UPC_BRAND_BLUE,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = UPC_LIGHT_SWITCH_UNCHECKED_TRACK,
            uncheckedBorderColor = UPC_LIGHT_SWITCH_UNCHECKED_BORDER,
            uncheckedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> colors
    }
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.glassControlDecoration(CircleShape, interactions, enabled)
            .glassSwitchGlint(checked, enabled),
        thumbContent = thumbContent,
        enabled = enabled,
        colors = resolvedColors,
        interactionSource = interactions,
    )
}

@Composable
fun GlassCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: CheckboxColors = CheckboxDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = glassInteractions(interactionSource)
    Checkbox(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.glassToggleDecoration(RoundedCornerShape(4.dp), interactions, enabled),
        enabled = enabled,
        colors = colors,
        interactionSource = interactions,
    )
}

@Composable
fun GlassRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: RadioButtonColors = RadioButtonDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = glassInteractions(interactionSource)
    RadioButton(
        selected = selected,
        onClick = onClick,
        modifier = modifier.glassToggleDecoration(CircleShape, interactions, enabled),
        enabled = enabled,
        colors = colors,
        interactionSource = interactions,
    )
}

private val LocalSharedTabSelection = staticCompositionLocalOf { false }
private val TabTrackShape = RoundedCornerShape(24.dp)
private val TabCapsuleShape = RoundedCornerShape(21.dp)

@Composable
fun GlassTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    text: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    selectedContentColor: Color = LocalContentColor.current,
    unselectedContentColor: Color = selectedContentColor,
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = clickableInteractions(interactionSource)
    val glass = isGlassControl() && enabled
    val sharedTrack = LocalSharedTabSelection.current
    val tabModifier = when {
        sharedTrack -> modifier
            .clip(TabCapsuleShape)
            .campusPressScale(interactions, pressedScale = 0.98f)
        glass -> modifier
            .campusPressScale(interactions, pressedScale = 0.98f)
            .glassControlDecoration(CircleShape, interactions)
            .glassTabSelection(selected)
        else -> modifier.campusPressScale(interactions, pressedScale = 0.98f)
    }
    val resolvedSelectedContent = if (sharedTrack && selectedContentColor == LocalContentColor.current) {
        tabRowSelectedContentColor()
    } else if (glass && selectedContentColor == LocalContentColor.current) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        selectedContentColor
    }
    val resolvedUnselectedContent = if (sharedTrack && unselectedContentColor == LocalContentColor.current) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        unselectedContentColor
    }
    Tab(
        selected = selected,
        onClick = onClick,
        modifier = tabModifier,
        enabled = enabled,
        text = text,
        icon = icon,
        selectedContentColor = resolvedSelectedContent,
        unselectedContentColor = resolvedUnselectedContent,
        interactionSource = interactions,
    )
}

@Suppress("DEPRECATION")
@Composable
fun GlassTabRow(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = TabRowDefaults.primaryContainerColor,
    contentColor: Color = TabRowDefaults.primaryContentColor,
    indicator: (@Composable (tabPositions: List<TabPosition>) -> Unit)? = null,
    divider: @Composable () -> Unit = {},
    input: CampusTabInput = rememberCampusTabInput(),
    tabs: @Composable () -> Unit,
) {
    val glass = isGlassControl()
    val selection = tabRowSelectionColor()
    val selectionBorder = tabRowSelectionBorder()
    val trackColor = tabRowTrackColor(containerColor)
    val trackBorder = tabRowTrackBorder()
    Surface(
        modifier = modifier.campusTabInput(input),
        shape = TabTrackShape,
        color = trackColor,
        contentColor = if (glass || isUpcControl()) MaterialTheme.colorScheme.onSurface else contentColor,
        border = trackBorder,
    ) {
        Box(Modifier.padding(3.dp)) {
            TabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                indicator = indicator ?: { positions ->
                    CampusTabRowIndicator(
                        selected = selectedTabIndex,
                        positions = positions,
                        color = selection,
                        border = selectionBorder,
                        input = input,
                    )
                },
                divider = divider,
                tabs = { CompositionLocalProvider(LocalSharedTabSelection provides (indicator == null), content = tabs) },
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun GlassScrollableTabRow(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = TabRowDefaults.primaryContainerColor,
    contentColor: Color = TabRowDefaults.primaryContentColor,
    edgePadding: Dp = 0.dp,
    divider: @Composable () -> Unit = {},
    input: CampusTabInput = rememberCampusTabInput(),
    tabs: @Composable () -> Unit,
) {
    val glass = isGlassControl()
    val selection = tabRowSelectionColor()
    val selectionBorder = tabRowSelectionBorder()
    val trackColor = tabRowTrackColor(containerColor)
    val trackBorder = tabRowTrackBorder()
    Surface(
        modifier = modifier.campusTabInput(input),
        shape = TabTrackShape,
        color = trackColor,
        contentColor = if (glass || isUpcControl()) MaterialTheme.colorScheme.onSurface else contentColor,
        border = trackBorder,
    ) {
        Box(Modifier.padding(3.dp)) {
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                edgePadding = edgePadding,
                indicator = { positions ->
                    CampusTabRowIndicator(
                        selected = selectedTabIndex,
                        positions = positions,
                        color = selection,
                        border = selectionBorder,
                        input = input,
                    )
                },
                divider = divider,
                tabs = { CompositionLocalProvider(LocalSharedTabSelection provides true, content = tabs) },
            )
        }
    }
}

@Composable
private fun tabRowTrackColor(fallbackContainer: Color): Color {
    val dark = isDarkTheme()
    val scheme = MaterialTheme.colorScheme
    return when {
        isGlassControl() -> glassSurfaceColor(scheme.surfaceContainerHigh.copy(alpha = if (dark) 0.56f else 0.78f))
        isUpcControl() -> if (dark) scheme.surfaceContainerHigh.copy(alpha = 0.78f) else scheme.surfaceContainerLow
        fallbackContainer != TabRowDefaults.primaryContainerColor -> fallbackContainer
        else -> scheme.surfaceContainerLow
    }
}

@Composable
private fun tabRowTrackBorder(): BorderStroke {
    val dark = isDarkTheme()
    return when {
        isCommaControl() -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
        isGlassControl() -> glassBorder()
        isUpcControl() && dark -> BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        isUpcControl() -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    }
}

@Composable
private fun tabRowSelectionColor(): Color = when {
    isGlassControl() -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkTheme()) 0.24f else 0.16f)
    isUpcControl() && isDarkTheme() -> UPC_DARK_SELECTED_CHIP_BLUE
    isUpcControl() -> UPC_BRAND_BLUE
    else -> MaterialTheme.colorScheme.secondaryContainer
}

@Composable
private fun tabRowSelectionBorder(): BorderStroke? = when {
    isCommaControl() -> null
    isGlassControl() -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f))
    isUpcControl() && isDarkTheme() -> BorderStroke(0.75.dp, Color(0xFF6BA8DF).copy(alpha = 0.36f))
    else -> null
}

@Composable
private fun tabRowSelectedContentColor(): Color = when {
    isGlassControl() -> MaterialTheme.colorScheme.primary
    isUpcControl() -> Color.White
    else -> MaterialTheme.colorScheme.onSecondaryContainer
}

@Composable
private fun CampusTabRowIndicator(
    selected: Int,
    positions: List<TabPosition>,
    color: Color,
    border: BorderStroke?,
    input: CampusTabInput,
) {
    // Material measures this slot in the same coordinate system as the labels, including scrolling.
    Box(
        Modifier.zIndex(-1f).fillMaxSize()
            .campusTabCapsule(
                selectedIndex = selected,
                count = positions.size,
                color = color,
                input = input,
                shape = TabCapsuleShape,
                trackShape = TabCapsuleShape,
                border = border,
                rebound = false,
            ) { index, size, density, direction ->
                positions.getOrNull(index)?.let { position ->
                    val left = with(density) { position.left.toPx() }
                    val width = with(density) { position.width.toPx() }
                    val x = if (direction == LayoutDirection.Ltr) left else size.width - left - width
                    Rect(x, 0f, x + width, size.height.toFloat())
                }
            },
    )
}

@Composable
fun SingleChoiceSegmentedButtonRowScope.GlassSegmentedButton(
    selected: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SegmentedButtonColors = SegmentedButtonDefaults.colors(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = SegmentedButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    icon: @Composable () -> Unit = { SegmentedButtonDefaults.Icon(selected) },
    label: @Composable () -> Unit,
) {
    val interactions = clickableInteractions(interactionSource)
    val sharedCapsule = colors.activeContainerColor == Color.Transparent && colors.inactiveContainerColor == Color.Transparent
    val resolvedBorder = border ?: if (isCommaControl() && enabled && !sharedCapsule) BorderStroke(0.dp, Color.Transparent)
    else if (isCommaControl()) BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
    else if (isGlassControl() && enabled) glassBorder() else
        SegmentedButtonDefaults.borderStroke(
            when {
                enabled && selected -> colors.activeBorderColor
                enabled -> colors.inactiveBorderColor
                selected -> colors.disabledActiveBorderColor
                else -> colors.disabledInactiveBorderColor
            },
        )
    SegmentedButton(
        selected = selected,
        onClick = onClick,
        shape = shape,
        modifier = modifier.campusPressScale(interactions, pressedScale = 0.96f).let {
            if (sharedCapsule) it else if (isCommaControl()) {
                it.glassControlDecoration(shape, interactions, enabled,
                    fill = if (selected) colors.activeContainerColor else colors.inactiveContainerColor)
            } else it.glassControlDecoration(shape, interactions, enabled)
        },
        enabled = enabled,
        colors = if (isCommaControl() && enabled && !sharedCapsule) colors.copy(
            activeContainerColor = Color.Transparent,
            inactiveContainerColor = Color.Transparent,
        ) else if (isGlassControl()) colors.copy(
            activeContainerColor = glassSurfaceColor(colors.activeContainerColor),
            inactiveContainerColor = glassSurfaceColor(colors.inactiveContainerColor),
            disabledActiveContainerColor = glassSurfaceColor(colors.disabledActiveContainerColor),
            disabledInactiveContainerColor = glassSurfaceColor(colors.disabledInactiveContainerColor),
        ) else colors,
        border = resolvedBorder,
        contentPadding = contentPadding,
        interactionSource = interactions,
        icon = icon,
        label = label,
    )
}

@Composable
fun GlassSingleChoiceSegmentedButtonRow(
    modifier: Modifier = Modifier,
    space: Dp = SegmentedButtonDefaults.BorderWidth,
    content: @Composable SingleChoiceSegmentedButtonRowScope.() -> Unit,
) {
    SingleChoiceSegmentedButtonRow(
        modifier = modifier,
        space = space,
        content = content,
    )
}
