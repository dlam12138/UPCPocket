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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

internal data class MarkdownRange(val start: Int, val end: Int)
internal data class PreparedMarkdownBlock(val block: MarkdownBlock, val range: MarkdownRange, val inline: List<AnnotatedString>, val originalCode: String? = null)
internal data class PreparedAssistantMarkdown(val source: String, val blocks: List<PreparedMarkdownBlock>)

internal fun parseAssistantMarkdown(text: String): List<MarkdownBlock> = parseAssistantBlocks(text).map { it.first }

private fun parseAssistantBlocks(text: String): List<Pair<MarkdownBlock, MarkdownRange>> {
    val separators = Regex("\\r\\n|\\r|\\n").findAll(text).toList()
    val starts = listOf(0) + separators.map { it.range.last + 1 }
    val ends = separators.map { it.range.first } + text.length
    val lines = starts.indices.map { text.substring(starts[it], ends[it]) }
    val result = mutableListOf<Pair<MarkdownBlock, MarkdownRange>>()
    fun add(block: MarkdownBlock, start: Int, endExclusive: Int) {
        result += block to MarkdownRange(starts[start], ends[(endExclusive - 1).coerceAtLeast(start)])
    }
    var i = 0
    val heading = Regex("^(#{1,6})\\s+(.+)$")
    val list = Regex("^\\s*([-+*]|\\d+[.)])\\s+(.+)$")
    val divider = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?\\s*$")
    fun cells(line: String) = line.trim().trim('|').split('|').map { it.trim() }
    while (i < lines.size) {
        val start = i
        val line = lines[i]
        if (line.isBlank()) { i++; continue }
        if (line.trimStart().startsWith("```")) {
            val language = line.trim().removePrefix("```").trim()
            val content = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) content += lines[i++]
            if (i < lines.size) i++
            add(MarkdownBlock.Code(language, content.joinToString("\n")), start, i)
            continue
        }
        if (i + 1 < lines.size && '|' in line && divider.matches(lines[i + 1])) {
            val rows = mutableListOf(cells(line)); i += 2
            while (i < lines.size && '|' in lines[i] && lines[i].isNotBlank()) rows += cells(lines[i++])
            add(MarkdownBlock.Table(rows), start, i); continue
        }
        val h = heading.matchEntire(line)
        val l = list.matchEntire(line)
        when {
            h != null -> add(MarkdownBlock.Heading(h.groupValues[1].length, h.groupValues[2]), start, i + 1)
            l != null -> add(MarkdownBlock.ListItem(l.groupValues[1], l.groupValues[2]), start, i + 1)
            line.trimStart().startsWith(">") -> add(MarkdownBlock.Quote(line.trimStart().removePrefix(">").trimStart()), start, i + 1)
            else -> add(MarkdownBlock.Paragraph(line), start, i + 1)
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

internal fun prepareAssistantMarkdown(text: String): PreparedAssistantMarkdown = PreparedAssistantMarkdown(text,
    parseAssistantBlocks(text).map { (block, range) ->
        val strings = when (block) {
            is MarkdownBlock.Paragraph -> listOf(block.text)
            is MarkdownBlock.Heading -> listOf(block.text)
            is MarkdownBlock.ListItem -> listOf(block.text)
            is MarkdownBlock.Quote -> listOf(block.text)
            is MarkdownBlock.Code -> emptyList()
            is MarkdownBlock.Table -> block.rows.flatten()
        }
        val originalCode = if (block is MarkdownBlock.Code) assistantOriginalCode(text, range) else null
        PreparedMarkdownBlock(block, range, strings.map(::assistantInlineMarkdown), originalCode)
    })

internal fun assistantOriginalCode(source: String, range: MarkdownRange): String {
    val original = source.substring(range.start, range.end)
    val firstBreak = Regex("\\r\\n|\\r|\\n").find(original) ?: return ""
    val body = original.substring(firstBreak.range.last + 1)
    val closing = Regex("(?m)^[ \t]*```[^\\r\\n]*$").findAll(body).lastOrNull()
    return if (closing == null) body else body.substring(0, closing.range.first)
}

@Composable
internal fun AssistantMarkdown(text: String, modifier: Modifier = Modifier, reveal: Boolean = false,
    following: Boolean = true, flushRevision: Long = 0, initialVisible: Int? = null,
    onProgress: (Int) -> Unit = {}, onRevealFinished: () -> Unit = {}) {
    val prepared by produceState<PreparedAssistantMarkdown?>(initialValue = null, key1 = text) {
        value = withContext(Dispatchers.Default) { prepareAssistantMarkdown(text) }
    }
    val blocks = prepared?.takeIf { it.source == text }?.blocks.orEmpty()
    LaunchedEffect(prepared, reveal) {
        if (reveal && prepared?.source == text && prepared?.blocks?.lastOrNull()?.block !is MarkdownBlock.Paragraph) onRevealFinished()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEachIndexed { blockIndex, preparedBlock ->
            AssistantMarkdownBlock(preparedBlock, reveal && blockIndex == blocks.lastIndex, following,
                flushRevision, initialVisible, onProgress = onProgress, onRevealFinished = onRevealFinished)
        }
    }
}

@Composable
internal fun AssistantMarkdownBlock(preparedBlock: PreparedMarkdownBlock, reveal: Boolean = false,
    following: Boolean = true, flushRevision: Long = 0, initialVisible: Int? = null, viewportHeightPx: Int = 0,
    onProgress: (Int) -> Unit = {}, onRevealFinished: () -> Unit = {}) {
    val clipboard = LocalClipboardManager.current
            val block = preparedBlock.block
            when (block) {
                is MarkdownBlock.Paragraph -> if (reveal) {
                    AssistantAnimatedInline(preparedBlock.inline[0], MaterialTheme.typography.bodyLarge,
                        reveal = true, following = following, flushRevision = flushRevision, initialVisible = initialVisible, viewportHeightPx = viewportHeightPx,
                        onProgress = onProgress, onRevealFinished = onRevealFinished)
                } else Text(preparedBlock.inline[0], style = MaterialTheme.typography.bodyLarge)
                is MarkdownBlock.Heading -> Text(preparedBlock.inline[0], style = when (block.level) {
                    1 -> MaterialTheme.typography.headlineSmall
                    2 -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.titleMedium
                }, fontWeight = FontWeight.Bold)
                is MarkdownBlock.ListItem -> Row(Modifier.fillMaxWidth()) {
                    Text(if (block.marker in listOf("-", "+", "*")) "•" else block.marker, modifier = Modifier.padding(end = 8.dp))
                    Text(preparedBlock.inline[0], style = MaterialTheme.typography.bodyLarge)
                }
                is MarkdownBlock.Quote -> Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.width(3.dp).heightIn(min = 24.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    Text(preparedBlock.inline[0], Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is MarkdownBlock.Code -> Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(block.language.ifEmpty { "代码" }, style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(preparedBlock.originalCode ?: block.text)) }) { Text("复制代码") }
                    }
                    Text(block.text, Modifier.horizontalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
                is MarkdownBlock.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp)) {
                    var cellIndex = 0
                    block.rows.forEachIndexed { index, row ->
                        Row {
                            row.forEach { _ -> Text(preparedBlock.inline[cellIndex++], Modifier.widthIn(min = 90.dp, max = 220.dp).padding(4.dp), fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal) }
                        }
                    }
                }
            }
}
