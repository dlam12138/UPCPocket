package com.upcpocket.app.designsystem

/** 界面风格按枚举名保存，添加风格时需保持既有名称稳定。 */
enum class UiStyle {
    UPC,
    MATERIAL3,
    COMMA_GLASS,
}

/** Shared material behavior for the glass style. */
val UiStyle.usesGlassMaterials: Boolean
    get() = this == UiStyle.COMMA_GLASS
