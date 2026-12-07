package com.upcpocket.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import com.upcpocket.app.designsystem.DEFAULT_CUSTOM_BACKGROUND_OPACITY
import com.upcpocket.app.designsystem.UiStyle

/**
 * 当前宿主是否已启用自定义背景图。
 *
 * 仅在背景图有无变化时切换，避免调节背景可见度滑块时触发页面 Scaffold 整树重组。
 */
val LocalHasCustomBackground = staticCompositionLocalOf { false }

/**
 * 校园卡余额头部卡片的自定义背景图及可见度。
 *
 * 仅由校园卡余额页的余额卡片消费；通过 [compositionLocalOf] 提供，
 * 调整可见度或换图时只触发读取方重组。
 */
@Immutable
data class CustomCardBackground(
    val image: ImageBitmap,
    val opacity: Float = DEFAULT_CUSTOM_BACKGROUND_OPACITY,
)

/** 当前宿主配置的校园卡余额卡片自定义背景；未设置时为 `null`。 */
val LocalCustomCardBackground = compositionLocalOf<CustomCardBackground?> { null }

/**
 * 页面级 Scaffold / 根容器背景色。
 *
 * 未设置自定义背景图时返回主题 surface；启用自定义背景图后返回透明，
 * 让宿主外层绘制的背景图与可读性遮罩自然透出。
 */
@Composable
fun appScaffoldContainerColor(
    fallback: Color = MaterialTheme.colorScheme.surface,
): Color = if (
    LocalHasCustomBackground.current ||
    LocalUiStyle.current == UiStyle.COMMA_GLASS ||
    LocalUiStyle.current == UiStyle.LODY_GLASS
) Color.Transparent else fallback
