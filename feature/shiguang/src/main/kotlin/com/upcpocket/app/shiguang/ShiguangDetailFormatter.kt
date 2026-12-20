package com.upcpocket.app.shiguang

internal data class ShiguangQuotaInfo(
    val total: Int? = null,
    val signedUp: Int? = null,
    val remaining: Int? = null,
    val reviewNote: String? = null,
    val extraNotes: List<String> = emptyList(),
) {
    val hasAny: Boolean
        get() = total != null || signedUp != null || remaining != null || reviewNote != null || extraNotes.isNotEmpty()
}

internal data class ShiguangFormattedDetail(
    val quota: ShiguangQuotaInfo?,
    val body: String?,
)

private val CountdownPlaceholderRegex = Regex("^(?:距(?:报名|活动)(?:开始|结束)还有)?\\s*天\\s*时\\s*分\\s*秒\\s*$")
private val TemplateStatusLabels = setOf(
    "活动报名中",
    "活动进行中",
    "活动已结束",
    "报名未开始",
    "报名已结束",
    "活动未开始",
    "待开始",
    "进行中",
    "已结束",
)
private val ReviewNoteRegex = Regex("^(?:报名)?(?:需审核|需要审核|无需审核|免审核|自动审核)$")
private val TotalQuotaClause = Regex("总名额\\s*(\\d+)\\s*人")
private val SignedUpClause = Regex("已报名\\s*(\\d+)\\s*人")
private val RemainingQuotaClause = Regex("(?:仅余|剩余)\\s*(\\d+)\\s*(?:名额|人)")
private val FullQuotaClause = Regex("名额已满|已满员")
private val UnlimitedQuotaClause = Regex("名额不限|不限名额|人数不限|不限人数")
private val QuotaClauseCombined = Regex(
    "总名额\\s*\\d+\\s*人|已报名\\s*\\d+\\s*人|(?:仅余|剩余)\\s*\\d+\\s*(?:名额|人)|名额已满|已满员|名额不限|不限名额|人数不限|不限人数"
)
private val QuotaPunctuation = Regex("[，,。；;、\\s]+")
private val LineSplitRegex = Regex("\\r\\n|\\n|\\r")

private val FieldAliases = mapOf(
    "地点" to "活动地点",
    "分类" to "活动分类",
)

internal fun mergeShiguangDetailFields(
    selected: ShiguangActivity?,
    detail: ShiguangDetail?,
): Map<String, String> {
    val merged = linkedMapOf<String, String>()
    selected?.fields?.forEach { (rawKey, rawValue) ->
        val key = rawKey.trim()
        val value = rawValue.trim()
        if (key.isNotEmpty() && value.isNotEmpty()) {
            merged[key] = value
        }
    }
    detail?.fields?.forEach { (rawKey, rawValue) ->
        val key = rawKey.trim()
        val value = rawValue.trim()
        if (key.isEmpty() || value.isEmpty()) return@forEach
        val canonical = FieldAliases[key]
        if (canonical != null && canonical in merged) {
            merged[canonical] = value
            merged.remove(key)
        } else {
            val alias = FieldAliases.entries.firstOrNull { it.value == key }?.key
            if (alias != null) merged.remove(alias)
            merged[key] = value
        }
    }
    FieldAliases.forEach { (alias, canonical) ->
        if (canonical in merged) merged.remove(alias)
    }
    return merged
}

internal fun parseShiguangDetailDescription(raw: String?): ShiguangFormattedDetail {
    if (raw.isNullOrBlank()) return ShiguangFormattedDetail(null, null)
    val lines = raw.split(LineSplitRegex).map { line ->
        line.replace('\u00A0', ' ').replace('\u3000', ' ').trim()
    }
    val isMultiStateTemplate = lines.any { CountdownPlaceholderRegex.matches(it) } ||
        lines.filter { it in TemplateStatusLabels }.distinct().size >= 2

    var total: Int? = null
    var signedUp: Int? = null
    var remaining: Int? = null
    var reviewNote: String? = null
    var sawFull = false
    val extraNotes = linkedSetOf<String>()
    val bodyLines = mutableListOf<String>()

    for (line in lines) {
        if (line.isEmpty()) {
            if (bodyLines.isNotEmpty() && bodyLines.last().isNotEmpty()) {
                bodyLines += ""
            }
            continue
        }
        if (CountdownPlaceholderRegex.matches(line)) continue
        if (isMultiStateTemplate && line in TemplateStatusLabels) continue
        if (ReviewNoteRegex.matches(line)) {
            reviewNote = line
            continue
        }
        val stripped = QuotaClauseCombined.replace(line, "")
        if (stripped != line && QuotaPunctuation.replace(stripped, "").isEmpty()) {
            TotalQuotaClause.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { total = it }
            SignedUpClause.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { signedUp = it }
            RemainingQuotaClause.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { remaining = it }
            if (FullQuotaClause.containsMatchIn(line)) sawFull = true
            if (UnlimitedQuotaClause.containsMatchIn(line)) extraNotes += "名额不限"
            continue
        }
        bodyLines += line
    }

    if (total == null && signedUp != null && remaining != null) {
        total = signedUp + remaining
    }
    if (remaining == null && total != null && signedUp != null) {
        remaining = (total - signedUp).coerceAtLeast(0)
    }
    if (sawFull && remaining == null) {
        if (total != null) remaining = 0 else extraNotes += "名额已满"
    }

    while (bodyLines.isNotEmpty() && bodyLines.last().isEmpty()) {
        bodyLines.removeAt(bodyLines.lastIndex)
    }
    val quota = ShiguangQuotaInfo(
        total = total,
        signedUp = signedUp,
        remaining = remaining,
        reviewNote = reviewNote,
        extraNotes = extraNotes.toList(),
    ).takeIf { it.hasAny }
    val body = bodyLines.joinToString("\n").takeIf(String::isNotBlank)
    return ShiguangFormattedDetail(quota = quota, body = body)
}
