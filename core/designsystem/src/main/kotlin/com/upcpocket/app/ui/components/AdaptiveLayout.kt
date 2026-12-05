package com.upcpocket.app.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 窗口宽度分级（遵循 Material 3 / Android 大屏断点）：
 * - [COMPACT]：< 600dp（竖屏手机、窄分屏）
 * - [MEDIUM]：600dp..839dp（竖屏平板、展开折叠屏、横屏大手机）
 * - [EXPANDED]：>= 840dp（横屏平板、桌面窗口）
 */
enum class WindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Immutable
data class AdaptiveLayoutInfo(
    val widthDp: Dp = 411.dp,
    val heightDp: Dp = 891.dp,
    val widthClass: WindowWidthClass = WindowWidthClass.COMPACT,
) {
    /** 平板 / 展开折叠屏等宽屏形态（>= 600dp），主导航切换为侧边栏。 */
    val useNavigationRail: Boolean
        get() = widthClass != WindowWidthClass.COMPACT

    /** 宽屏双栏工作区（>= 840dp），适合首页仪表盘、课表+日程、专注双栏。 */
    val useTwoPaneLayout: Boolean
        get() = widthClass == WindowWidthClass.EXPANDED

    /** 页面外边距随屏幕宽度微调，避免平板上卡片贴边或留白失衡。 */
    val horizontalPadding: Dp
        get() = when (widthClass) {
            WindowWidthClass.COMPACT -> 20.dp
            WindowWidthClass.MEDIUM -> 24.dp
            WindowWidthClass.EXPANDED -> 28.dp
        }

    /** 单栏阅读类页面（设置、关于、待办列表等）的舒适最大宽度。 */
    val readableMaxWidth: Dp
        get() = when (widthClass) {
            WindowWidthClass.COMPACT -> Dp.Unspecified
            WindowWidthClass.MEDIUM -> 720.dp
            WindowWidthClass.EXPANDED -> 800.dp
        }

    /** 宽屏多栏仪表盘 / 网格页面的最大内容宽度。 */
    val dashboardMaxWidth: Dp
        get() = when (widthClass) {
            WindowWidthClass.COMPACT -> Dp.Unspecified
            WindowWidthClass.MEDIUM -> 840.dp
            WindowWidthClass.EXPANDED -> 1200.dp
        }
}

fun resolveWindowWidthClass(widthDp: Dp): WindowWidthClass = when {
    widthDp >= 840.dp -> WindowWidthClass.EXPANDED
    widthDp >= 600.dp -> WindowWidthClass.MEDIUM
    else -> WindowWidthClass.COMPACT
}

fun adaptiveLayoutInfoFor(widthDp: Dp, heightDp: Dp): AdaptiveLayoutInfo = AdaptiveLayoutInfo(
    widthDp = widthDp,
    heightDp = heightDp,
    widthClass = resolveWindowWidthClass(widthDp),
)

/**
 * 全局自适应布局信息，默认按标准手机尺寸（COMPACT）提供，保证单页测试与预览无需额外包裹即可工作。
 */
val LocalAdaptiveLayoutInfo = compositionLocalOf { AdaptiveLayoutInfo() }

/**
 * 依据当前根容器的实际约束动态计算并提供 [LocalAdaptiveLayoutInfo]。
 * 相比静态读取 Configuration，能够在分屏缩放、折叠屏展开/合拢与横竖屏旋转时实时响应。
 */
@Composable
fun ProvideAdaptiveLayoutInfo(
    modifier: Modifier = Modifier,
    content: @Composable (AdaptiveLayoutInfo) -> Unit,
) {
    BoxWithConstraints(modifier = modifier) {
        val info = adaptiveLayoutInfoFor(maxWidth, maxHeight)
        CompositionLocalProvider(LocalAdaptiveLayoutInfo provides info) {
            content(info)
        }
    }
}

/**
 * 约束宽屏单栏内容的最大宽度；手机端保持全宽不变。
 */
fun Modifier.adaptiveMaxWidth(maxWidth: Dp): Modifier =
    if (maxWidth == Dp.Unspecified) {
        this.fillMaxWidth()
    } else {
        this.widthIn(max = maxWidth).fillMaxWidth()
    }
