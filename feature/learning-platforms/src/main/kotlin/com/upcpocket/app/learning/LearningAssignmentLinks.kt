package com.upcpocket.app.learning

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Accept the platform's student-facing web pages with non-secret routing parameters.
 * The saved address is opened by the system only after a user action.
 */
internal fun validatedAssignmentUrl(platform: LearningAssignmentPlatform, value: String): String? {
    val address = value.trim()
    val uri = parseUri(address) ?: return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) ||
        uri.rawUserInfo != null || uri.port !in setOf(-1, 443) ||
        !uri.rawAuthority.equals(if (uri.port == -1) host else "$host:443", ignoreCase = true)
    ) return null

    val allowed = when (platform) {
        LearningAssignmentPlatform.KETANGPAI -> host == "www.ketangpai.com" && isKetangpaiAssignment(uri)
        LearningAssignmentPlatform.XUEXITONG -> host == "mooc1.chaoxing.com" && isXuexitongAssignment(uri)
        LearningAssignmentPlatform.YUKETANG -> host == "www.yuketang.cn" && isYuketangAssignment(uri)
    }
    return address.takeIf { allowed }
}

private fun isKetangpaiAssignment(uri: URI): Boolean {
    if (uri.rawPath != "/" || uri.rawQuery != null) return false
    val route = uri.rawFragment?.let(::parseUri) ?: return false
    if (route.scheme != null || route.rawAuthority != null || route.rawFragment != null) return false
    if (route.rawPath !in setOf("/homework", "/homeworkDetail")) return false
    val query = assignmentQuery(route.rawQuery) ?: return false
    return query.keys.all { it in KETANGPAI_KEYS } &&
        "courseid" in query && "homeworkid" in query &&
        (query["courserole"] == null || query["courserole"] == "0")
}

private fun isXuexitongAssignment(uri: URI): Boolean {
    if (uri.rawFragment != null || uri.rawPath !in XUEXITONG_PATHS) return false
    val query = assignmentQuery(uri.rawQuery) ?: return false
    return query.keys.all { it in XUEXITONG_KEYS } &&
        query.values.all { it.all(Char::isDigit) } &&
        query.keys.containsAll(setOf("courseid", "classid", "workid"))
}

private fun isYuketangAssignment(uri: URI): Boolean =
    uri.rawQuery == null && uri.rawFragment == null && YUKETANG_PATH.matches(uri.rawPath.orEmpty())

private fun assignmentQuery(raw: String?): Map<String, String>? {
    val entries = linkedMapOf<String, String>()
    for (parameter in raw?.split('&') ?: return null) {
        val key = parameter.substringBefore('=').lowercase(Locale.ROOT)
        val value = parameter.substringAfter('=', missingDelimiterValue = "")
        if (!SAFE_ID.matches(value) || entries.put(key, value) != null) return null
    }
    return entries
}

private fun parseUri(value: String): URI? = try {
    URI(value)
} catch (_: URISyntaxException) {
    null
}

internal fun openAssignmentPlatform(context: Context, platform: LearningAssignmentPlatform): Boolean {
    if (platform == LearningAssignmentPlatform.XUEXITONG) {
        val learningApp = context.packageManager.getLaunchIntentForPackage("com.chaoxing.mobile")
        if (learningApp != null && launch(context, learningApp)) return true
    }
    return openBrowser(context, platform.homeUrl)
}

internal fun openAssignmentSource(context: Context, details: LearningAssignmentDetails): Boolean =
    details.sourceUrl?.let { validatedAssignmentUrl(details.platform, it) }
        ?.let { openBrowser(context, it) } == true

private fun openBrowser(context: Context, url: String): Boolean = launch(
    context,
    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE),
)

private fun launch(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,80}")
private val KETANGPAI_KEYS = setOf("courseid", "homeworkid", "courserole", "type")
private val XUEXITONG_KEYS = setOf("courseid", "classid", "workid")
private val XUEXITONG_PATHS = setOf(
    "/mooc-ans/mooc2/work/task",
    "/mooc-ans/mooc2/work/view",
)
private val YUKETANG_PATH = Regex("/v2/web/studentQuiz_web/[0-9]+/[0-9]+/?")
