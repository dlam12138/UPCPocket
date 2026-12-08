package com.upcpocket.app.ui.library

internal object LibraryEdition {
    const val seatSubtitle = "校内接口已闭源"
    const val chaoxingSubtitle = "校内接口已闭源"
    const val chaoxingAction = "查看说明"
    const val notice = "图书馆校内接口已按安全要求闭源。"
    const val accessDenied = "该接口已按安全要求闭源。"
    fun seatAction(hasSession: Boolean) = "查看说明"
}
