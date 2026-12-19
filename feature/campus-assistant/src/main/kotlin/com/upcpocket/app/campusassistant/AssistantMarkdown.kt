package com.upcpocket.app.campusassistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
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
    SelectionContainer(modifier.excludesKeyboardTapDismiss()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            blocks.forEachIndexed { blockIndex, preparedBlock ->
                AssistantMarkdownContent(preparedBlock, reveal && blockIndex == blocks.lastIndex, following,
                    flushRevision, initialVisible, 0, onProgress, onRevealFinished)
            }
        }
    }
}

@Composable
internal fun AssistantMarkdownBlock(
    preparedBlock: PreparedMarkdownBlock,
    reveal: Boolean = false,
    following: Boolean = true,
    flushRevision: Long = 0,
    initialVisible: Int? = null,
    viewportHeightPx: Int = 0,
    onProgress: (Int) -> Unit = {},
    onRevealFinished: () -> Unit = {},
) {
    // Each lazy item keeps its own selection so recycling off-screen rows cannot invalidate it.
    SelectionContainer(Modifier.excludesKeyboardTapDismiss()) {
        AssistantMarkdownContent(preparedBlock, reveal, following, flushRevision, initialVisible,
            viewportHeightPx, onProgress, onRevealFinished)
    }
}

@Composable
private fun AssistantMarkdownContent(
    preparedBlock: PreparedMarkdownBlock,
    reveal: Boolean,
    following: Boolean,
    flushRevision: Long,
    initialVisible: Int?,
    viewportHeightPx: Int,
    onProgress: (Int) -> Unit,
    onRevealFinished: () -> Unit,
) {
    val typography = MaterialTheme.typography
    when (val block = preparedBlock.block) {
        is MarkdownBlock.Paragraph -> if (reveal) {
            AssistantAnimatedInline(
                preparedBlock.inline[0], typography.bodyLarge, reveal = true, following = following,
                flushRevision = flushRevision, initialVisible = initialVisible, viewportHeightPx = viewportHeightPx,
                onProgress = onProgress, onRevealFinished = onRevealFinished,
            )
        } else Text(preparedBlock.inline[0], style = typography.bodyLarge)
        is MarkdownBlock.Heading -> Text(preparedBlock.inline[0], style = when (block.level) {
            1 -> typography.headlineSmall
            2 -> typography.titleLarge
            else -> typography.titleMedium
        }, fontWeight = FontWeight.Bold)
        is MarkdownBlock.ListItem -> Row {
            Text(if (block.marker in listOf("-", "+", "*")) "•" else block.marker, Modifier.padding(end = 8.dp))
            if (reveal) {
                AssistantAnimatedInline(
                    preparedBlock.inline[0], typography.bodyLarge, reveal = true, following = following,
                    flushRevision = flushRevision, initialVisible = initialVisible, viewportHeightPx = viewportHeightPx,
                    onProgress = onProgress, onRevealFinished = onRevealFinished,
                )
            } else {
                Text(preparedBlock.inline[0], style = typography.bodyLarge)
            }
        }
        is MarkdownBlock.Quote -> if (reveal) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp)) {
                AssistantAnimatedInline(
                    preparedBlock.inline[0], typography.bodyLarge, reveal = true, following = following,
                    flushRevision = flushRevision, initialVisible = initialVisible, viewportHeightPx = viewportHeightPx,
                    onProgress = onProgress, onRevealFinished = onRevealFinished,
                )
            }
        } else MarkdownQuote(preparedBlock.inline[0])
        is MarkdownBlock.Code -> MarkdownCode(block, preparedBlock.originalCode ?: block.text)
        is MarkdownBlock.Table -> MarkdownTable(block.rows, preparedBlock.inline)
    }
}

@Composable
private fun MarkdownQuote(text: AnnotatedString) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Text(
        text,
        Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainerLow)
            .drawBehind {
                val width = 2.dp.toPx()
                val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
                drawRect(colors.outlineVariant, Offset(start, 0f), Size(width, size.height))
            }.padding(horizontal = 12.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun MarkdownCode(block: MarkdownBlock.Code, originalCode: String) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, colors.outlineVariant, shape)
        .background(colors.surfaceContainerLow)) {
        DisableSelection {
            Row(
                Modifier.fillMaxWidth().background(colors.surfaceContainer).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(block.language.ifEmpty { "代码" }, Modifier.weight(1f), maxLines = 1,
                    style = typography.labelMedium, color = colors.onSurfaceVariant)
                AssistantCopyAction(originalCode, description = "复制代码")
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Text(
            block.text,
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
            fontFamily = FontFamily.Monospace,
            style = typography.bodyMedium,
        )
    }
}

@Composable
private fun MarkdownTable(rows: List<List<String>>, cells: List<AnnotatedString>) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.clip(shape).border(1.dp, colors.outlineVariant, shape)
        .horizontalScroll(rememberScrollState()).background(colors.surfaceContainerLow)) {
        var cellIndex = 0
        rows.forEachIndexed { index, row ->
            val header = index == 0
            val rowStyle = if (header) {
                Modifier.background(colors.surfaceContainer)
            } else {
                Modifier.drawBehind {
                    drawLine(colors.outlineVariant, Offset.Zero, Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
                }
            }
            Row(rowStyle) {
                repeat(row.size) {
                    Text(
                        cells[cellIndex++],
                        Modifier.width(126.dp).padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
