package com.upcpocket.app.timetable

import androidx.compose.ui.graphics.toArgb

/**
 * 桌面课表组件圆角课程块配色。
 *
 * 直接复用应用内课表（[courseToneColors]）的 20 色调色板，保证同一门课在
 * 应用内周课表、本周课表组件、今明课表组件和今日课表组件中颜色完全一致。
 */
internal data class WidgetTileColor(
    val backgroundArgb: Int,
    val titleArgb: Int,
    val subtitleArgb: Int,
)

internal fun widgetCourseTileColors(colorSlot: Int, dark: Boolean): WidgetTileColor {
    val tone = courseToneColors(colorSlot, dark = dark)
    val titleArgb = tone.content.toArgb()
    val subtitleAlpha = if (dark) 0xDD else 0xCC
    val subtitleArgb = (titleArgb and 0x00FFFFFF) or (subtitleAlpha shl 24)
    return WidgetTileColor(
        backgroundArgb = tone.container.toArgb(),
        titleArgb = titleArgb,
        subtitleArgb = subtitleArgb,
    )
}
