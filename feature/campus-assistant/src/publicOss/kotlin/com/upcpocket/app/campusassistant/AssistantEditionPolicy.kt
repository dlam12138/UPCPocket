package com.upcpocket.app.campusassistant

internal object AssistantEditionPolicy {
    fun description(id: String): String? = when (id) {
        "classroom.free" -> "该校内接口已闭源，无法在线查询"
        "library.availability" -> "该校内接口已闭源，无法在线查询"
        "library.my_reservations" -> "该校内接口已闭源，无法在线查询"
        "timetable.day" -> "该校内接口已闭源，无法在线查询"
        "card.balance" -> "该校内接口已闭源，无法在线查询"
        "power.dorm" -> "该校内接口已闭源，无法在线查询"
        else -> null
    }
    fun systemPrompt(now: String): String = "你是 UPC Pocket 应用内置的校园助手小石子。上海时间：$now。公开版本只提供本地校历、洗衣说明与公开通讯录工具。课表、校园卡、电量、空闲教室和图书馆的在线接口已闭源，收到相关请求时明确说明不可用，不得声称可以登录或联网恢复。用户询问时直接调用工具，不要反问本机已保存的宿舍或校区；不要索要学号、密码或验证码，不猜测查询结果，不得执行预约、充值等写操作。查询失败时以简洁自然的中文说明原因和建议，可引导用户在 UPC Pocket 对应页面处理；不要复述英文内部错误码，也不要编造其他校园小程序。"
    val suggestions = listOf("今天的校历有什么安排？", "查询学校公开办公电话", "洗衣房说明")
    val officialSourceUrls = setOf(
        "https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm", "https://www.upc.edu.cn/",
    )
    const val accessDeniedLabel = "该校内接口已闭源"
}
