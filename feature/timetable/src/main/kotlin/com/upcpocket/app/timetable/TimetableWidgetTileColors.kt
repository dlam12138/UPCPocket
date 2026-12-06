package com.upcpocket.app.timetable

/**
 * 桌面课表组件圆角课程块配色。
 *
 * 与参考图一致：深色模式使用柔和莫兰迪色块配高对比浅白文字，浅色模式使用柔和粉彩块配深色文字。
 */
internal data class WidgetTileColor(
    val backgroundArgb: Int,
    val titleArgb: Int,
    val subtitleArgb: Int,
)

private val DARK_TILE_BACKGROUNDS = intArrayOf(
    0xE0738CA8.toInt(), // slate blue
    0xE08B7FA3.toInt(), // lavender
    0xE0A6786D.toInt(), // terracotta
    0xE06C95A3.toInt(), // teal
    0xE0789A8E.toInt(), // sage
    0xE0A38E6B.toInt(), // warm sand
    0xE07582A8.toInt(), // steel indigo
    0xE0A3798B.toInt(), // dusty rose
    0xE0839977.toInt(), // olive
    0xE0947A9E.toInt(), // plum
)

private val LIGHT_TILE_BACKGROUNDS = intArrayOf(
    0xFFD9E6F5.toInt(), // slate blue pastel
    0xFFE6DFF5.toInt(), // lavender pastel
    0xFFF4DDD6.toInt(), // terracotta pastel
    0xFFD4EAF0.toInt(), // teal pastel
    0xFFD8EDE5.toInt(), // sage pastel
    0xFFF2E6CE.toInt(), // warm sand pastel
    0xFFDDE2F5.toInt(), // steel indigo pastel
    0xFFF3DCE6.toInt(), // dusty rose pastel
    0xFFDFECD8.toInt(), // olive pastel
    0xFFEADDF0.toInt(), // plum pastel
)

private const val DARK_TILE_TITLE = 0xFFF5F7FA.toInt()
private const val DARK_TILE_SUBTITLE = 0xFFDCE3EC.toInt()
private const val LIGHT_TILE_TITLE = 0xFF1A2332.toInt()
private const val LIGHT_TILE_SUBTITLE = 0xFF3E4A5C.toInt()

internal fun widgetCourseTileColors(colorSlot: Int, dark: Boolean): WidgetTileColor {
    val palette = if (dark) DARK_TILE_BACKGROUNDS else LIGHT_TILE_BACKGROUNDS
    val index = Math.floorMod(colorSlot, palette.size)
    return if (dark) {
        WidgetTileColor(
            backgroundArgb = palette[index],
            titleArgb = DARK_TILE_TITLE,
            subtitleArgb = DARK_TILE_SUBTITLE,
        )
    } else {
        WidgetTileColor(
            backgroundArgb = palette[index],
            titleArgb = LIGHT_TILE_TITLE,
            subtitleArgb = LIGHT_TILE_SUBTITLE,
        )
    }
}
