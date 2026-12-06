package com.upcpocket.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3Api
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.ui.theme.LocalUiStyle

/** Shared theme-aware controls; public upstream APIs keep native Material 3 semantics. */
@Composable
fun CampusButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun CampusTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    GlassFilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun CampusOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    GlassOutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun CampusTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.small,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    contentColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable RowScope.() -> Unit,
) {
    GlassTextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun CampusFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    paintSelection: Boolean = true,
) {
    GlassFilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        paintSelection = paintSelection,
    )
}

@Composable
fun campusFilterChipSelectionColor(): Color =
    if (LocalUiStyle.current.usesGlassMaterials) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }

@Composable
fun CampusSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    GlassSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
    GlassTopAppBar(
        title = title,
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        windowInsets = windowInsets,
    )
}

@Composable
fun CampusAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = if (LocalUiStyle.current == UiStyle.UPC) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        AlertDialogDefaults.containerColor
    },
    properties: DialogProperties = DialogProperties(),
    visible: Boolean = true,
) {
    GlassAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        containerColor = containerColor,
        properties = properties,
        visible = visible,
    )
}

@Composable
fun CampusPanel(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable BoxScope.() -> Unit,
) {
    val isGlass = LocalUiStyle.current.usesGlassMaterials
    val resolvedColor = if (
        !isGlass &&
        com.upcpocket.app.ui.theme.LocalHasCustomBackground.current &&
        containerColor == MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        containerColor.copy(alpha = 0.86f)
    } else {
        containerColor
    }
    GlassSurface(
        modifier = modifier,
        shape = shape,
        color = resolvedColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        optical = true,
    ) {
        Box(content = content)
    }
}

@Composable
fun CampusIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tonal: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (tonal) GlassFilledTonalIconButton(onClick, modifier, enabled, content = content)
    else GlassIconButton(onClick, modifier, enabled, content = content)
}

@Composable
fun CampusFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassFloatingActionButton(onClick = onClick, modifier = modifier, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tabStyle: Boolean = false,
    showSelectedIcon: Boolean = true,
    input: CampusTabInput = rememberCampusTabInput(),
    tabTestTags: List<String> = emptyList(),
) {
    if (tabs.isEmpty()) return
    val selected = selectedIndex.coerceIn(0, tabs.lastIndex)
    if (tabStyle) {
        GlassTabRow(selectedTabIndex = selected, modifier = modifier, input = input) {
            tabs.forEachIndexed { index, label ->
                val tag = tabTestTags.getOrNull(index)
                GlassTab(
                    selected = index == selected,
                    enabled = enabled,
                    onClick = { onSelect(index) },
                    modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
                    text = {
                        Text(
                            text = label,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    },
                )
            }
        }
    } else {
        val segmentDefaults = SegmentedButtonDefaults.colors()
        val layout = rememberCampusTabLayout()
        val labelHeights = remember { mutableStateMapOf<Int, Int>() }
        val contentPadding = if (showSelectedIcon) {
            SegmentedButtonDefaults.ContentPadding
        } else {
            PaddingValues(horizontal = 6.dp, vertical = 8.dp)
        }
        val selectionColor = glassSurfaceColor(
            if (enabled) segmentDefaults.activeContainerColor else segmentDefaults.disabledActiveContainerColor,
        )
        val colors = segmentDefaults.copy(
            activeContainerColor = Color.Transparent,
            inactiveContainerColor = Color.Transparent,
            disabledActiveContainerColor = Color.Transparent,
            disabledInactiveContainerColor = Color.Transparent,
        )
        val rowModifier = modifier
            .campusTabInput(input)
            .campusTabLayout(layout)
            .campusTabCapsule(
                selectedIndex = selected,
                count = tabs.size,
                color = selectionColor,
                input = input,
                shape = RectangleShape,
                trackShape = SegmentedButtonDefaults.baseShape,
                slotBounds = { index, _, density, _ ->
                    layout.bounds(index)?.let { bounds ->
                        val maxLabelHeight = tabs.indices.maxOfOrNull { labelHeights[it] ?: 0 } ?: 0
                        val visualHeight = with(density) {
                            val contentHeight = maxOf(maxLabelHeight, SegmentedButtonDefaults.IconSize.roundToPx())
                            val paddedHeight = contentHeight + contentPadding.calculateTopPadding().roundToPx() +
                                contentPadding.calculateBottomPadding().roundToPx()
                            maxOf(ButtonDefaults.MinHeight.roundToPx(), paddedHeight)
                        }
                        centeredTabSurface(bounds, visualHeight)
                    }
                },
            )
        GlassSingleChoiceSegmentedButtonRow(modifier = rowModifier) {
            tabs.forEachIndexed { index, label ->
                val tag = tabTestTags.getOrNull(index)
                GlassSegmentedButton(
                    selected = index == selected,
                    enabled = enabled,
                    onClick = { onSelect(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, tabs.size),
                    modifier = Modifier.campusTabSlot(layout, index).let {
                        if (tag != null) it.testTag(tag) else it
                    },
                    colors = colors,
                    contentPadding = contentPadding,
                    icon = if (showSelectedIcon) {
                        { SegmentedButtonDefaults.Icon(index == selected) }
                    } else {
                        {}
                    },
                ) {
                    Text(
                        label,
                        modifier = Modifier.onSizeChanged { labelHeights[index] = it.height },
                        maxLines = if (showSelectedIcon) 2 else 1,
                        softWrap = showSelectedIcon,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
