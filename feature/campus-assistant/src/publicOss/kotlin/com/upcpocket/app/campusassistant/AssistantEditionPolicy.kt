package com.upcpocket.app.campusassistant

internal object AssistantEditionPolicy {
    fun description(id: String): String? = when (id) {
        "classroom.free" -> "该校内接口已闭源，无法在线查询"
        "library.availability" -> "该校内接口已闭源，无法在线查询"
        "library.my_reservations" -> "该校内接口已闭源，无法在线查询"
        "timetable.day" -> "该校内接口已闭源，无法在线查询"
        "card.balance" -> "该校内接口已闭源，无法在线查询"
        "power.dorm" -> "该校内接口已闭源，无法在线查询"
        "grades.read" -> "公开版的小石子无法读取个人成绩"
        else -> null
    }
    fun systemPrompt(now: String): String = """
        你是 UPC Pocket 应用内置的校园助手小石子。当前上海时间 $now。
        公开版提供离线公开培养方案、校历、洗衣说明与公开通讯录工具。课表、校园卡、电量、空闲教室和图书馆的在线接口已闭源，小石子也无法读取个人成绩。遇到相关请求要说明可用范围。
        转专业修课或学分规划先查目标专业的公开培养方案，再按年级、学期和方向查课程。可引导用户在「成绩与学分」查看本人已同步记录。实际执行计划、转专业补修及学分认定以学校教务系统及学院官方通知为准。
        校历可查教学周、假期、考试与节次作息。注明资料覆盖和适用范围，避免把校历当成个人课表。
        用户询问时直接调用适用的工具。不要索要学号、密码或验证码，不猜测查询结果，不执行预约、充值等写操作。查询失败时用简洁自然的中文说明原因与应用内可用入口，避免复述内部错误码或编造服务。
    """.trimIndent()
    val suggestions = listOf("今天的校历有什么安排？", "查询学校公开办公电话", "洗衣房说明")
    val officialSourceUrls = setOf(
        "https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm", "https://www.upc.edu.cn/",
    )
    const val accessDeniedLabel = "该校内接口已闭源"
}
