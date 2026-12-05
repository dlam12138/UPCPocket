package com.upcpocket.app.ui.nav

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.commaGlassPane
import com.upcpocket.app.ui.components.glassHighlight
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UPC_BRAND_BLUE

/**
 * 平板与展开折叠屏（>= 600dp）左侧悬浮胶囊导航栏。
 *
 * 与手机端底部悬浮胶囊保持同一套视觉语言（石油大学 / 轻拟态玻璃 / Material 3）与
 * 无障碍/测试标记，同时释放底部垂直空间，避免大屏底部胶囊被拉成超长横条。
 */
@Composable
internal fun AdaptiveNavigationRail(
    destinations: List<Destination>,
    pagerState: PagerState,
    dockDark: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (destinations.isEmpty()) return
    val selectedIndex by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
    val style = LocalUiStyle.current
    val reducedMotion = rememberCampusReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val railShape = RoundedCornerShape(30.dp)
    val itemShape = RoundedCornerShape(20.dp)

    val isUpc = style == UiStyle.UPC
    val isGlass = style == UiStyle.COMMA_GLASS

    val railSurfaceModifier = when {
        isUpc -> {
            val brush = if (dockDark) {
                Brush.verticalGradient(listOf(Color(0xFF282D38), Color(0xFF1D212A)))
            } else {
                Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF6F8FB)))
            }
            val border = if (dockDark) {
                BorderStroke(
                    0.75.dp,
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.08f)),
                    ),
                )
            } else {
                BorderStroke(
                    0.75.dp,
                    Brush.verticalGradient(listOf(Color(0xFFE3EAF2), Color(0xFFCFD9E4))),
                )
            }
            val ambientShadow = if (dockDark) Color.Black.copy(alpha = 0.42f) else Color(0xFF0A243B).copy(alpha = 0.12f)
            val spotShadow = if (dockDark) Color.Black.copy(alpha = 0.60f) else Color(0xFF0A243B).copy(alpha = 0.18f)
            Modifier
                .shadow(
                    elevation = if (dockDark) 10.dp else 8.dp,
                    shape = railShape,
                    clip = false,
                    ambientColor = ambientShadow,
                    spotColor = spotShadow,
                )
                .clip(railShape)
                .background(brush, railShape)
                .border(border, railShape)
        }
        isGlass -> {
            val glassColor = scheme.surfaceContainerHigh.copy(alpha = if (dockDark) 0.90f else 0.88f)
            val shadowColor = Color.Black.copy(alpha = if (dockDark) 0.28f else 0.12f)
            Modifier
                .shadow(
                    elevation = if (dockDark) 2.dp else 4.dp,
                    shape = railShape,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .commaGlassPane(railShape, glassColor)
                .glassHighlight(railShape)
        }
        else -> Modifier
    }

    val railContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .width(84.dp)
                .padding(horizontal = 10.dp, vertical = 14.dp)
                .selectableGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            destinations.forEachIndexed { index, destination ->
                val selected = index == selectedIndex
                val focused = remember { mutableStateOf(false) }

                val activeContainerBrush = if (isUpc) {
                    if (dockDark) {
                        Brush.verticalGradient(listOf(Color(0xFF174E7D), Color(0xFF11395C)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFF1A527E), UPC_BRAND_BLUE))
                    }
                } else {
                    null
                }
                val activeContainerColor = when {
                    isUpc -> Color.Transparent
                    isGlass -> scheme.onSurface.copy(alpha = if (dockDark) 0.20f else 0.12f)
                    dockDark -> scheme.primaryContainer
                    else -> scheme.secondaryContainer.copy(alpha = 0.90f)
                }
                val targetIconTint = when {
                    selected && isUpc -> Color.White
                    selected && isGlass -> scheme.onSurface
                    selected && dockDark -> scheme.onPrimaryContainer
                    selected -> scheme.primary
                    isUpc -> if (dockDark) Color(0xFFA0A9B8) else Color(0xFF566170)
                    else -> scheme.onSurfaceVariant
                }
                val iconTint by animateColorAsState(
                    targetValue = targetIconTint,
                    animationSpec = tween(durationMillis = if (reducedMotion) 0 else CampusMotion.MICRO_MS),
                    label = "rail_tint_${destination.route}",
                )
                val focusRingColor = if (isUpc) {
                    if (dockDark) Color(0xFF4F94D4) else UPC_BRAND_BLUE
                } else {
                    scheme.primary
                }

                Box(
                    modifier = Modifier
                        .size(width = 64.dp, height = 58.dp)
                        .clip(itemShape)
                        .then(
                            if (selected) {
                                if (activeContainerBrush != null) {
                                    Modifier.background(activeContainerBrush, itemShape)
                                } else {
                                    Modifier.background(activeContainerColor, itemShape)
                                }
                            } else {
                                Modifier
                            },
                        )
                        .onFocusChanged { focused.value = it.isFocused }
                        .then(
                            if (focused.value) Modifier.border(1.dp, focusRingColor, itemShape)
                            else Modifier,
                        )
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        )
                        .semantics {
                            contentDescription = destination.label
                        }
                        .testTag("tab_${destination.route}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) destination.icon else destination.outlinedIcon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = destination.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = iconTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Start + WindowInsetsSides.Vertical,
                ),
            )
            .padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 20.dp)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        if (isUpc || isGlass) {
            Box(
                modifier = railSurfaceModifier.testTag("adaptive_nav_rail"),
            ) {
                railContent()
            }
        } else {
            Surface(
                shape = railShape,
                color = if (dockDark) scheme.surfaceContainerHigh else scheme.surface.copy(alpha = 0.94f),
                tonalElevation = if (dockDark) 2.dp else 4.dp,
                shadowElevation = if (dockDark) 2.dp else 6.dp,
                border = BorderStroke(
                    0.5.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.25f),
                            scheme.outlineVariant.copy(alpha = 0.6f),
                        ),
                    ),
                ),
                modifier = Modifier.testTag("adaptive_nav_rail"),
            ) {
                railContent()
            }
        }
    }
}
