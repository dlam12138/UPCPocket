package com.upcpocket.app.designsystem

/** 界面风格按枚举名保存，添加风格时需保持既有名称稳定。 */
enum class UiStyle {
    UPC,
    MATERIAL3,
    LIQUID_GLASS,
    COMMA_GLASS,
}

/** Shared material behavior without changing the persisted legacy style. */
val UiStyle.usesGlassMaterials: Boolean
    get() = this == UiStyle.LIQUID_GLASS || this == UiStyle.COMMA_GLASS
