package com.upcpocket.app.jwxt.data

import java.util.Locale

internal data class JwxtHtmlCell(
    val isHeader: Boolean,
    val text: String,
    val rawHtml: String,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val attributes: Map<String, String> = emptyMap(),
)

internal data class JwxtHtmlRow(
    val cells: List<JwxtHtmlCell>,
) {
    val isHeaderRow: Boolean get() = cells.isNotEmpty() && cells.all { it.isHeader }
}

internal data class JwxtHtmlTable(
    val id: String?,
    val className: String?,
    val rows: List<JwxtHtmlRow>,
) {
    /**
     * 将含 colspan / rowspan 的表格展开为矩形单元格网格，保留空位以便按表头列对齐。
     */
    fun expandGrid(): List<List<JwxtHtmlCell?>> {
        val grid = mutableListOf<MutableList<JwxtHtmlCell?>>()
        rows.forEachIndexed { rowIdx, row ->
            while (grid.size <= rowIdx) grid.add(mutableListOf())
            var colIdx = 0
            row.cells.forEach { cell ->
                while (colIdx < grid[rowIdx].size && grid[rowIdx][colIdx] != null) {
                    colIdx++
                }
                val rSpan = cell.rowSpan.coerceIn(1, 32)
                val cSpan = cell.colSpan.coerceIn(1, 32)
                for (dr in 0 until rSpan) {
                    val targetRowIdx = rowIdx + dr
                    while (grid.size <= targetRowIdx) grid.add(mutableListOf())
                    val targetRow = grid[targetRowIdx]
                    while (targetRow.size < colIdx + cSpan) targetRow.add(null)
                    for (dc in 0 until cSpan) {
                        if (targetRow[colIdx + dc] == null) {
                            targetRow[colIdx + dc] = if (dr == 0 && dc == 0) cell else cell.copy(text = "", rawHtml = "")
                        }
                    }
                }
                colIdx += cSpan
            }
        }
        return grid
    }
}

/**
 * 纯 Kotlin 轻量 HTML 解析器：基于标签栈深度扫描表格、单元格、表单下拉框与 CAS 跳板检测，
 * 避免正则贪婪/嵌套表格误匹配与回溯爆炸，不引入第三方 HTML 依赖。
 */
internal object JwxtHtmlLite {

    fun isCasLoginStub(html: String): Boolean {
        if (html.isBlank()) return false
        val stripped = stripComments(html)
        val lowered = stripped.lowercase(Locale.ROOT)
        if ("cas.upc.edu.cn/cas/login" in lowered) return true
        if ("cas.upc.edu.cn" in lowered && ("location" in lowered || "href" in lowered)) return true
        // 強智原生未认证登录壳页特征（无学生业务结构，仅含 Logon.do 表单或跳转）
        val hasLogonForm = "logon.do" in lowered && "useraccount" in lowered && "userpassword" in lowered
        val hasStudentMarkers = "id=\"datalist\"" in lowered ||
            "id='datalist'" in lowered ||
            "id=\"timetable\"" in lowered ||
            "id='timetable'" in lowered ||
            "id=\"xjkptable\"" in lowered ||
            "id='xjkptable'" in lowered ||
            "id=\"kbtable\"" in lowered ||
            "id='kbtable'" in lowered ||
            "id=\"new_xsd_" in lowered ||
            "id='new_xsd_" in lowered
        return hasLogonForm && !hasStudentMarkers
    }

    fun stripCommentsAndScripts(html: String): String {
        var result = COMMENT_REGEX.replace(html, "")
        result = SCRIPT_REGEX.replace(result, "")
        result = STYLE_REGEX.replace(result, "")
        return result
    }

    fun stripComments(html: String): String = COMMENT_REGEX.replace(html, "")

    fun htmlToText(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        val withoutNoise = stripCommentsAndScripts(rawHtml)
        val withBreaks = BLOCK_BREAK_REGEX.replace(withoutNoise, "\n")
        val noTags = ANY_TAG_REGEX.replace(withBreaks, "")
        val decoded = decodeEntities(noTags)
        return decoded
            .lines()
            .map { line -> INLINE_SPACE_REGEX.replace(line, " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun inlineText(rawHtml: String): String =
        INLINE_SPACE_REGEX.replace(htmlToText(rawHtml).replace('\n', ' '), " ").trim()

    fun decodeEntities(input: String): String {
        if ('&' !in input) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '&') {
                val semi = input.indexOf(';', i + 1)
                if (semi != -1 && semi - i <= 12) {
                    val entity = input.substring(i + 1, semi)
                    val decoded = decodeEntityToken(entity)
                    if (decoded != null) {
                        sb.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun decodeEntityToken(entity: String): String? = when (entity.lowercase(Locale.ROOT)) {
        "nbsp" -> " "
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos", "#39" -> "'"
        "ensp", "emsp", "thinsp" -> " "
        "mdash" -> "—"
        "ndash" -> "–"
        "middot" -> "·"
        else -> if (entity.startsWith("#")) {
            val code = if (entity.startsWith("#x", ignoreCase = true)) {
                entity.substring(2).toIntOrNull(16)
            } else {
                entity.substring(1).toIntOrNull(10)
            }
            if (code != null && code in 1..0x10FFFF && Character.isValidCodePoint(code)) {
                String(Character.toChars(code))
            } else {
                null
            }
        } else {
            null
        }
    }

    fun parseAttributes(attrsRaw: String): Map<String, String> {
        if (attrsRaw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        ATTR_REGEX.findAll(attrsRaw).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            val value = when {
                match.groupValues[2].isNotEmpty() -> match.groupValues[2]
                match.groupValues[3].isNotEmpty() -> match.groupValues[3]
                match.groupValues[4].isNotEmpty() -> match.groupValues[4]
                else -> ""
            }
            result.putIfAbsent(key, decodeEntities(value))
        }
        return result
    }

    fun findAllTables(html: String): List<JwxtHtmlTable> {
        val clean = stripCommentsAndScripts(html)
        val blocks = findTagBlocks(clean, "table")
        return blocks.map { block -> parseTableBlock(block) }
    }

    fun findTableById(html: String, targetId: String): JwxtHtmlTable? {
        val clean = stripCommentsAndScripts(html)
        val blocks = findTagBlocks(clean, "table", includeNested = true)
        for (block in blocks) {
            val openEnd = block.indexOf('>')
            if (openEnd <= 0) continue
            val attrs = parseAttributes(block.substring(0, openEnd))
            if (attrs["id"].equals(targetId, ignoreCase = true)) {
                return parseTableBlock(block)
            }
        }
        return null
    }

    fun extractSelectOptions(html: String, selectIdOrName: String): List<JwxtOption> {
        val clean = stripCommentsAndScripts(html)
        val selectBlocks = findTagBlocks(clean, "select")
        val targetBlock = selectBlocks.firstOrNull { block ->
            val openEnd = block.indexOf('>')
            if (openEnd <= 0) return@firstOrNull false
            val attrs = parseAttributes(block.substring(0, openEnd))
            attrs["id"].equals(selectIdOrName, ignoreCase = true) ||
                attrs["name"].equals(selectIdOrName, ignoreCase = true)
        } ?: return emptyList()

        val options = mutableListOf<JwxtOption>()
        OPTION_REGEX.findAll(targetBlock).forEach { match ->
            val attrsRaw = match.groupValues[1]
            val labelRaw = match.groupValues[2]
            val attrs = parseAttributes(attrsRaw)
            val value = attrs["value"] ?: inlineText(labelRaw)
            val label = inlineText(labelRaw).ifBlank { value }
            val selected = SELECTED_ATTR_REGEX.containsMatchIn(attrsRaw)
            options += JwxtOption(value = value, label = label, selected = selected)
        }
        return options
    }

    fun extractInputValues(html: String): Map<String, String> {
        val clean = stripCommentsAndScripts(html)
        val values = linkedMapOf<String, String>()
        INPUT_TAG_REGEX.findAll(clean).forEach { match ->
            val attrs = parseAttributes(match.groupValues[1])
            val name = attrs["name"]?.takeIf { it.isNotBlank() } ?: return@forEach
            val type = attrs["type"]?.lowercase(Locale.ROOT)
            if (type == "checkbox" || type == "radio") {
                if (CHECKED_ATTR_REGEX.containsMatchIn(match.groupValues[1])) {
                    values[name] = attrs["value"] ?: "on"
                }
            } else {
                values.putIfAbsent(name, attrs["value"].orEmpty())
            }
        }
        return values
    }

    fun isExplicitEmptyMessage(text: String): Boolean {
        val normalized = text.replace(Regex("\\s+"), "")
        return "未查询到数据" in normalized ||
            "暂无数据" in normalized ||
            "没有符合条件的记录" in normalized ||
            "没有查询到" in normalized
    }

    fun isExplicitEmptyTable(table: JwxtHtmlTable): Boolean {
        if (table.rows.isEmpty()) return false
        val dataRows = table.rows.filterNot { it.isHeaderRow }
        if (dataRows.isEmpty()) {
            // 有明确表头但无数据行
            return table.rows.any { it.isHeaderRow }
        }
        return dataRows.size == 1 &&
            dataRows.single().cells.any { isExplicitEmptyMessage(it.text) }
    }

    fun findElementsByClass(rawHtml: String, tagName: String, className: String): List<String> {
        val blocks = findTagBlocks(rawHtml, tagName, includeNested = true)
        return blocks.filter { block ->
            val openEnd = block.indexOf('>')
            if (openEnd <= 0) return@filter false
            val attrs = parseAttributes(block.substring(0, openEnd))
            val classes = attrs["class"].orEmpty().split(Regex("\\s+"))
            classes.any { it.equals(className, ignoreCase = true) }
        }
    }

    fun findElementsWithAttr(rawHtml: String, tagName: String, attrName: String, attrValue: String): List<String> {
        val blocks = findTagBlocks(rawHtml, tagName, includeNested = true)
        return blocks.filter { block ->
            val openEnd = block.indexOf('>')
            if (openEnd <= 0) return@filter false
            val attrs = parseAttributes(block.substring(0, openEnd))
            attrs[attrName]?.trim().equals(attrValue, ignoreCase = true)
        }
    }

    private fun parseTableBlock(tableBlock: String): JwxtHtmlTable {
        val openEnd = tableBlock.indexOf('>')
        val openAttrs = if (openEnd > 0) parseAttributes(tableBlock.substring(0, openEnd)) else emptyMap()
        val inner = if (openEnd > 0 && tableBlock.length > openEnd + 1) {
            val closeIdx = tableBlock.lastIndexOf("</", ignoreCase = true)
            if (closeIdx > openEnd) tableBlock.substring(openEnd + 1, closeIdx) else tableBlock
        } else {
            tableBlock
        }
        // 只提取本层级的 <tr>，避免将嵌套子表格的 <tr> 混入外层行
        val rowBlocks = findTopLevelRowsIgnoringNestedTables(inner)
        val rows = rowBlocks.mapNotNull { rowBlock ->
            val cells = parseRowCells(rowBlock)
            if (cells.isEmpty()) null else JwxtHtmlRow(cells)
        }
        return JwxtHtmlTable(
            id = openAttrs["id"],
            className = openAttrs["class"],
            rows = rows,
        )
    }

    private fun findTopLevelRowsIgnoringNestedTables(tableInnerHtml: String): List<String> {
        val result = mutableListOf<String>()
        var index = 0
        var tableDepth = 0
        var currentRowStart = -1
        var rowDepth = 0

        while (index < tableInnerHtml.length) {
            val lt = tableInnerHtml.indexOf('<', index)
            if (lt < 0) break
            val gt = tableInnerHtml.indexOf('>', lt + 1)
            if (gt < 0) break
            val tagContent = tableInnerHtml.substring(lt + 1, gt).trim()
            val isClosing = tagContent.startsWith("/")
            val tagName = tagContent.removePrefix("/").takeWhile { !it.isWhitespace() && it != '/' }.lowercase(Locale.ROOT)
            val isSelfClosing = tagContent.endsWith("/")

            when (tagName) {
                "table" -> if (!isSelfClosing) {
                    if (isClosing) {
                        if (tableDepth > 0) tableDepth--
                    } else {
                        tableDepth++
                    }
                }
                "tr" -> if (tableDepth == 0 && !isSelfClosing) {
                    if (!isClosing) {
                        if (rowDepth == 0) currentRowStart = lt
                        rowDepth++
                    } else if (rowDepth > 0) {
                        rowDepth--
                        if (rowDepth == 0 && currentRowStart >= 0) {
                            result += tableInnerHtml.substring(currentRowStart, gt + 1)
                            currentRowStart = -1
                        }
                    }
                }
            }
            index = gt + 1
        }
        return result
    }

    private fun parseRowCells(rowBlock: String): List<JwxtHtmlCell> {
        val cells = mutableListOf<JwxtHtmlCell>()
        val openEnd = rowBlock.indexOf('>')
        if (openEnd < 0) return cells
        val inner = rowBlock.substring(openEnd + 1)
        var index = 0
        var nestedTableDepth = 0
        var cellStart = -1
        var cellTag = ""
        var cellOpenEnd = -1

        while (index < inner.length) {
            val lt = inner.indexOf('<', index)
            if (lt < 0) break
            val gt = inner.indexOf('>', lt + 1)
            if (gt < 0) break
            val tagContent = inner.substring(lt + 1, gt).trim()
            val isClosing = tagContent.startsWith("/")
            val tagName = tagContent.removePrefix("/").takeWhile { !it.isWhitespace() && it != '/' }.lowercase(Locale.ROOT)
            val isSelfClosing = tagContent.endsWith("/")

            when {
                tagName == "table" && !isSelfClosing -> {
                    if (isClosing) {
                        if (nestedTableDepth > 0) nestedTableDepth--
                    } else {
                        nestedTableDepth++
                    }
                }
                (tagName == "td" || tagName == "th") && nestedTableDepth == 0 && !isSelfClosing -> {
                    if (!isClosing && cellStart < 0) {
                        cellStart = lt
                        cellOpenEnd = gt
                        cellTag = tagName
                    } else if (isClosing && cellStart >= 0 && tagName == cellTag) {
                        val attrs = parseAttributes(inner.substring(cellStart, cellOpenEnd + 1))
                        val rawCellHtml = inner.substring(cellOpenEnd + 1, lt)
                        cells += JwxtHtmlCell(
                            isHeader = cellTag == "th",
                            text = htmlToText(rawCellHtml),
                            rawHtml = rawCellHtml,
                            colSpan = attrs["colspan"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            rowSpan = attrs["rowspan"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            attributes = attrs,
                        )
                        cellStart = -1
                        cellTag = ""
                        cellOpenEnd = -1
                    }
                }
            }
            index = gt + 1
        }
        return cells
    }

    internal fun findTagBlocks(
        html: String,
        targetTag: String,
        includeNested: Boolean = false,
    ): List<String> {
        val result = mutableListOf<String>()
        val target = targetTag.lowercase(Locale.ROOT)
        var index = 0
        val starts = ArrayDeque<Int>()

        while (index < html.length) {
            val lt = html.indexOf('<', index)
            if (lt < 0) break
            val gt = html.indexOf('>', lt + 1)
            if (gt < 0) break
            val tagContent = html.substring(lt + 1, gt).trim()
            val isClosing = tagContent.startsWith("/")
            val tagName = tagContent.removePrefix("/").takeWhile { !it.isWhitespace() && it != '/' }.lowercase(Locale.ROOT)
            val isSelfClosing = tagContent.endsWith("/")

            if (tagName == target && !isSelfClosing) {
                if (!isClosing) {
                    starts.addLast(lt)
                } else if (starts.isNotEmpty()) {
                    val start = starts.removeLast()
                    if (includeNested || starts.isEmpty()) {
                        result += html.substring(start, gt + 1)
                    }
                }
            }
            index = gt + 1
        }
        return result
    }

    private val COMMENT_REGEX = Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL))
    private val SCRIPT_REGEX = Regex("<script\\b[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val STYLE_REGEX = Regex("<style\\b[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BLOCK_BREAK_REGEX = Regex("<(?:br\\s*/?|/p|/div|/li|/tr)>", RegexOption.IGNORE_CASE)
    private val ANY_TAG_REGEX = Regex("<[^>]+>")
    private val INLINE_SPACE_REGEX = Regex("[ \\t\\x0B\\f\\r]+")
    private val ATTR_REGEX = Regex("([A-Za-z_:][-A-Za-z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")
    private val OPTION_REGEX = Regex("<option\\b([^>]*)>(.*?)</option>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SELECTED_ATTR_REGEX = Regex("(?:^|\\s)selected(?:\\s*=|\\s|$)", RegexOption.IGNORE_CASE)
    private val CHECKED_ATTR_REGEX = Regex("(?:^|\\s)checked(?:\\s*=|\\s|$)", RegexOption.IGNORE_CASE)
    private val INPUT_TAG_REGEX = Regex("<input\\b([^>]*)>", RegexOption.IGNORE_CASE)
}
