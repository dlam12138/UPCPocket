@file:Suppress("UNUSED_PARAMETER")
package com.upcpocket.app.timetable

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.upcpocket.app.platform.diagnostics.DiagnosticOperation

internal data class CookieHeaderValue(val name: String, val value: String)

internal fun parseCookieHeaderValues(header: String?): List<CookieHeaderValue> =
    header.orEmpty()
        .split(';')
        .map(String::trim)
        .filter { it.isNotEmpty() }
        .mapNotNull { part ->
            val index = part.indexOf('=')
            val name = if (index > 0) part.substring(0, index).trim() else ""
            if (name.isEmpty()) {
                null
            } else {
                CookieHeaderValue(
                    name = name,
                    value = part.substring(index + 1).trim(),
                )
            }
        }

internal fun mergeCookieHeadersByTarget(headers: List<String?>): String? {
    if (headers.all { it.isNullOrBlank() }) return null
    val rootValues = parseCookieHeaderValues(headers.lastOrNull())
        .groupBy({ it.name }, { it.value })
    val merged = LinkedHashMap<String, String>()
    headers.forEachIndexed { index, header ->
        val pairs = parseCookieHeaderValues(header)
        pairs.forEach pairLoop@{ pair ->
            if (merged.containsKey(pair.name)) return@pairLoop
            val rootForName = rootValues[pair.name].orEmpty()
            val specific = if (index < headers.lastIndex) {
                pairs.asSequence()
                    .filter { it.name == pair.name && it.value !in rootForName }
                    .map { it.value }
                    .firstOrNull()
            } else {
                null
            }
            merged[pair.name] = specific ?: pair.value
        }
    }
    return merged.entries
        .joinToString("; ") { "${it.key}=${it.value}" }
        .ifBlank { null }
}

/** 闭源占位，既不创建 WebView 也不读取学校 Cookie。 */
@Composable
fun TimetableLoginDialog(
    url: String,
    hint: String?,
    onCookies: (String, DiagnosticOperation, (Boolean) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("接口已闭源") },
        text = { Text("该接口已闭源，公开版不提供在线同步。已有课表可继续离线查看。") },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
}
