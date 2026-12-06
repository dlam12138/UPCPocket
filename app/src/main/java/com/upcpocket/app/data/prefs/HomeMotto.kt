package com.upcpocket.app.data.prefs

/** 首页自定义座右铭最大字符数，避免在双行头图区域过度截断。 */
const val MAX_HOME_CUSTOM_MOTTO_LENGTH = 60

/**
 * 首页座右铭内容来源。
 *
 * 仅影响本机首页头图展示，不触发网络请求，也不随学校账号清理。
 * 缺键或未知值回退 [RANDOM_POEM]，保持既有每日诗句行为。
 */
enum class HomeMottoMode(
    val label: String,
    val subtitle: String? = null,
) {
    RANDOM_POEM(label = "随机诗句", subtitle = "随节日与季节变化"),
    CUSTOM(label = "自定义");

    companion object {
        fun fromStoredValue(raw: String?): HomeMottoMode =
            entries.firstOrNull { it.name == raw } ?: RANDOM_POEM
    }
}

/** 编辑态清理换行并限制长度，保留输入中的空格以便自然键入。 */
fun sanitizeHomeCustomMottoDraft(raw: String): String =
    raw.replace("\r", "")
        .replace("\n", " ")
        .take(MAX_HOME_CUSTOM_MOTTO_LENGTH)

/** 落盘与展示用的自定义座右铭归一化结果。 */
fun normalizeHomeCustomMotto(raw: String): String =
    sanitizeHomeCustomMottoDraft(raw).trim()

/** 解析首页头图实际展示的座右铭；关闭或自定义为空时返回 null。 */
internal fun resolveHomeHeroMotto(
    enabled: Boolean,
    mode: HomeMottoMode,
    customMotto: String,
    randomPoem: String,
): String? {
    if (!enabled) return null
    return when (mode) {
        HomeMottoMode.RANDOM_POEM -> randomPoem.takeIf { it.isNotBlank() }
        HomeMottoMode.CUSTOM -> normalizeHomeCustomMotto(customMotto).takeIf { it.isNotEmpty() }
    }
}
