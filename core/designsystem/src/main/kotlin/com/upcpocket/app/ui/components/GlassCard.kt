package com.upcpocket.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.ui.theme.LocalHasCustomBackground
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.isDarkTheme

/** Shared card surface; Material 3 semantics and the upstream nullable-click API are retained. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val interactions = remember(onClick != null) {
        if (onClick != null) MutableInteractionSource() else null
    }
    val style = LocalUiStyle.current
    val isGlass = style.usesGlassMaterials
    val dark = isDarkTheme()
    val border = when (style) {
        UiStyle.COMMA_GLASS -> null
        UiStyle.LODY_GLASS -> BorderStroke(
            0.5.dp,
            if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f),
        )
        UiStyle.UPC -> BorderStroke(
            0.5.dp,
            if (dark) Color.White.copy(alpha = 0.11f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
        )
        UiStyle.MATERIAL3 -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
    val baseColor = MaterialTheme.colorScheme.surfaceContainerLow
    val containerColor = if (!isGlass && LocalHasCustomBackground.current) {
        baseColor.copy(alpha = 0.86f)
    } else {
        baseColor
    }
    if (onClick != null) {
        GlassSurface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
            modifier = modifier.campusPressScale(checkNotNull(interactions), pressedScale = 0.98f),
            interactionSource = interactions,
            optical = true,
        ) {
            Box(content = { content() })
        }
    } else {
        GlassSurface(
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = border,
            modifier = modifier,
            optical = true,
        ) {
            Box(content = { content() })
        }
    }
}
