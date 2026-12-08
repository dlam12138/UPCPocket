package com.upcpocket.app.campusassistant

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Presentation only: the original response remains the source for storage and copying.
internal sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class ListItem(val marker: String, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Code(val language: String, val text: String) : MarkdownBlock
    data class Table(val rows: List<List<String>>) : MarkdownBlock
}

internal fun parseAssistantMarkdown(text: String): List<MarkdownBlock> {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val result = mutableListOf<MarkdownBlock>()
    var i = 0
    val heading = Regex("^(#{1,6})\\s+(.+)$")
    val list = Regex("^\\s*([-+*]|\\d+[.)])\\s+(.+)$")
    val divider = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?\\s*$")
    fun cells(line: String) = line.trim().trim('|').split('|').map { it.trim() }
    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank()) { i++; continue }
        if (line.trimStart().startsWith("```")) {
            val language = line.trim().removePrefix("```").trim()
            val content = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) content += lines[i++]
            if (i < lines.size) i++
            result += MarkdownBlock.Code(language, content.joinToString("\n"))
            continue
        }
        if (i + 1 < lines.size && '|' in line && divider.matches(lines[i + 1])) {
            val rows = mutableListOf(cells(line)); i += 2
            while (i < lines.size && '|' in lines[i] && lines[i].isNotBlank()) rows += cells(lines[i++])
            result += MarkdownBlock.Table(rows); continue
        }
        val h = heading.matchEntire(line)
        val l = list.matchEntire(line)
        when {
            h != null -> result += MarkdownBlock.Heading(h.groupValues[1].length, h.groupValues[2])
            l != null -> result += MarkdownBlock.ListItem(l.groupValues[1], l.groupValues[2])
            line.trimStart().startsWith(">") -> result += MarkdownBlock.Quote(line.trimStart().removePrefix(">").trimStart())
            else -> result += MarkdownBlock.Paragraph(line)
        }
        i++
    }
    return result
}

internal fun assistantInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    fun render(source: String, depth: Int) {
        var i = 0
        while (i < source.length) {
            val marker = when {
                source.startsWith("**", i) -> "**"
                source.startsWith("__", i) -> "__"
                source[i] == '`' -> "`"
                source[i] == '*' -> "*"
                source[i] == '_' -> "_"
                else -> null
            }
            val next = marker?.let { i + it.length }
            val canOpen = marker != null && next != null && next < source.length &&
                !source[next].isWhitespace() &&
                !(marker.startsWith("_") && i > 0 && source[i - 1].isLetterOrDigit())
            if (!canOpen || depth >= 8) { append(source[i++]); continue }
            marker!!
            var end = source.indexOf(marker, i + marker.length)
            while (end >= 0 && (source[end - 1].isWhitespace() ||
                    (marker.startsWith("_") && end + marker.length < source.length &&
                        source[end + marker.length].isLetterOrDigit()))) {
                end = source.indexOf(marker, end + marker.length)
            }
            // Only an unfinished bold run gets a temporary closing delimiter; ordinary
            // underscores and multiplication signs must remain visible in streamed text.
            if (end < 0 && marker !in listOf("**", "__")) {
                append(marker); i += marker.length; continue
            }
            val stop = if (end < 0) source.length else end
            if (stop == i + marker.length) { append(marker); i += marker.length; continue }
            val style = when (marker) {
                "**", "__" -> SpanStyle(fontWeight = FontWeight.Bold)
                "`" -> SpanStyle(fontFamily = FontFamily.Monospace)
                else -> SpanStyle(fontStyle = FontStyle.Italic)
            }
            pushStyle(style)
            val inner = source.substring(i + marker.length, stop)
            if (marker == "`") append(inner) else render(inner, depth + 1)
            pop()
            i = if (end < 0) source.length else end + marker.length
        }
    }
    render(text, 0)
}

@Composable
internal fun AssistantMarkdown(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseAssistantMarkdown(text) }
    val clipboard = LocalClipboardManager.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Paragraph -> Text(assistantInlineMarkdown(block.text), style = MaterialTheme.typography.bodyLarge)
                is MarkdownBlock.Heading -> Text(assistantInlineMarkdown(block.text), style = when (block.level) {
                    1 -> MaterialTheme.typography.headlineSmall
                    2 -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.titleMedium
                }, fontWeight = FontWeight.Bold)
                is MarkdownBlock.ListItem -> Row(Modifier.fillMaxWidth()) {
                    Text(if (block.marker in listOf("-", "+", "*")) "•" else block.marker, modifier = Modifier.padding(end = 8.dp))
                    Text(assistantInlineMarkdown(block.text), style = MaterialTheme.typography.bodyLarge)
                }
                is MarkdownBlock.Quote -> Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.width(3.dp).heightIn(min = 24.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    Text(assistantInlineMarkdown(block.text), Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is MarkdownBlock.Code -> Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(block.language.ifEmpty { "代码" }, style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(block.text)) }) { Text("复制代码") }
                    }
                    Text(block.text, Modifier.horizontalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
                is MarkdownBlock.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp)) {
                    block.rows.forEachIndexed { index, row ->
                        Row {
                            row.forEach { cell -> Text(assistantInlineMarkdown(cell), Modifier.widthIn(min = 90.dp, max = 220.dp).padding(4.dp), fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal) }
                        }
                    }
                }
            }
        }
    }
}
