package com.upcpocket.app.data.upc

/** 校内座位入口已闭源停用。 */
object UpcOfficialEntryLinks {
    const val SEAT = "about:blank"
    const val SEATENGINE = "about:blank"
    val chaoxingEntries: List<String> = emptyList()
    @Suppress("UNUSED_PARAMETER") fun isAllowedChaoxingHost(raw: String): Boolean = false
}
