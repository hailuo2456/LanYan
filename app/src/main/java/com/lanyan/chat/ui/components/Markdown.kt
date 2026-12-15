package com.lanyan.chat.ui.components

/**
 * Markdown 解析层。
 *
 * 这里只做纯文本到中间表示（IR）的转换，不碰 Compose 的绘制 API，
 * 因此可以像普通 Kotlin 代码一样写单元测试。渲染在 [MessageContent] 里完成。
 *
 * 支持范围：标题、段落、有序/无序列表（含缩进层级）、引用、分隔线、
 * 表格（含对齐）、围栏代码块；行内支持粗体、斜体、删除线、行内代码与链接。
 */

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val level: Int, val text: String) : MdBlock
    data class Ordered(val number: Int, val level: Int, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlign>,
        val rows: List<List<String>>,
    ) : MdBlock
    data object Divider : MdBlock
}

internal enum class TableAlign { START, CENTER, END }

/** 行内文本片段。嵌套样式（例如粗体里的斜体）通过多个标记合并到同一片段上。 */
internal data class InlineRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    val linkUrl: String? = null,
)

/** 代码块与普通文本的分段结果。 */
internal sealed interface MdSegment {
    data class Text(val value: String) : MdSegment
    data class Code(val language: String, val value: String) : MdSegment
}

private val HEADING = Regex("^(#{1,6})\\s+(.+?)(?:\\s+#+)?$")
private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
// 中文的「、」「．」后面通常不跟空格（如「2、香蕉」），而西文的「.」「)」必须跟空格，
// 否则 `3.14` 这种小数会被误判成有序列表。
private val ORDERED = Regex("^(\\s*)(\\d{1,3})(?:[.)]\\s+|\\s*[、．]\\s*)(.*)$")
private val QUOTE = Regex("^\\s*>\\s?(.*)$")
private val DIVIDER = Regex("^\\s*([-*_])(?:\\s*\\1){2,}\\s*$")
private val FENCE_LANGUAGE = Regex("[\\w+#.-]*")
/** 表格分隔行里的单个对齐标记，如 `---`、`:--:`。提到顶层避免逐格构造正则。 */
private val TABLE_ALIGN_CELL = Regex("^:?-{1,}:?$")
/** 行内样式的最大嵌套深度，超过后按普通文本处理以避免栈溢出。 */
private val MAX_INLINE_DEPTH = 8
private val MAX_LIST_LEVEL = 3

/** 把整段回复切成「普通文本」与「代码块」，代码块单独渲染以避免被 Markdown 误解析。 */
internal fun parseCodeSegments(content: String): List<MdSegment> {
    val result = mutableListOf<MdSegment>()
    val regex = Regex("```([\\w+#.-]*)[ \\t]*\\n?([\\s\\S]*?)```")
    var cursor = 0
    regex.findAll(content).forEach { match ->
        if (match.range.first > cursor) {
            result += MdSegment.Text(content.substring(cursor, match.range.first))
        }
        result += MdSegment.Code(match.groupValues[1], match.groupValues[2])
        cursor = match.range.last + 1
    }
    // 流式输出时结尾的反引号可能还没到达：把未闭合的围栏也当作代码块显示，
    // 否则用户会先看到一堆裸反引号，等闭合时才跳变成代码块。
    if (cursor < content.length) {
        val rest = content.substring(cursor)
        val openFence = rest.indexOf("```")
        if (openFence >= 0) {
            val head = rest.substring(0, openFence)
            if (head.isNotBlank()) result += MdSegment.Text(head)
            val afterFence = rest.substring(openFence + 3)
            val language = FENCE_LANGUAGE.find(afterFence)?.value.orEmpty()
            val body = afterFence.removePrefix(language).trimStart('\n')
            result += MdSegment.Code(language, body)
        } else {
            result += MdSegment.Text(rest)
        }
    }
    if (result.isEmpty()) result += MdSegment.Text(content)
    return result
}

internal fun parseMarkdownBlocks(value: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val paragraph = StringBuilder()
    fun flushParagraph() {
        val text = paragraph.toString().trim()
        if (text.isNotBlank()) blocks += MdBlock.Paragraph(text)
        paragraph.clear()
    }

    val lines = value.trim().lines()
    var index = 0
    while (index < lines.size) {
        val line = lines[index].trimEnd()

        if (line.isBlank()) {
            flushParagraph()
            index++
            continue
        }

        // 表格：当前行含 |，且下一行是分隔行
        if (line.contains('|') && index + 1 < lines.size) {
            val alignments = parseTableSeparator(lines[index + 1])
            val headers = splitTableRow(line)
            if (alignments != null && headers.size == alignments.size && headers.size >= 2) {
                flushParagraph()
                val rows = mutableListOf<List<String>>()
                index += 2
                while (index < lines.size) {
                    val rowLine = lines[index]
                    if (rowLine.isBlank() || !rowLine.contains('|')) break
                    rows += normalizeRow(splitTableRow(rowLine), headers.size)
                    index++
                }
                blocks += MdBlock.Table(headers, alignments, rows)
                continue
            }
        }

        val heading = HEADING.find(line)
        if (heading != null) {
            flushParagraph()
            blocks += MdBlock.Heading(
                level = heading.groupValues[1].length.coerceAtMost(3),
                text = heading.groupValues[2],
            )
            index++
            continue
        }

        // 分隔线要排在列表之前：`- - -` 否则会被当成一条无序列表
        if (DIVIDER.matches(line)) {
            flushParagraph()
            blocks += MdBlock.Divider
            index++
            continue
        }

        val quote = QUOTE.find(line)
        if (quote != null) {
            flushParagraph()
            blocks += MdBlock.Quote(quote.groupValues[1])
            index++
            continue
        }

        val bullet = BULLET.find(line)
        if (bullet != null) {
            flushParagraph()
            blocks += MdBlock.Bullet(
                level = indentLevel(bullet.groupValues[1]),
                text = bullet.groupValues[2],
            )
            index++
            continue
        }

        val ordered = ORDERED.find(line)
        if (ordered != null) {
            flushParagraph()
            blocks += MdBlock.Ordered(
                number = ordered.groupValues[2].toInt(),
                level = indentLevel(ordered.groupValues[1]),
                text = ordered.groupValues[3],
            )
            index++
            continue
        }

        if (paragraph.isNotEmpty()) paragraph.append('\n')
        paragraph.append(line)
        index++
    }
    flushParagraph()
    return blocks
}

/** 缩进宽度换算成层级：tab 记 2 个字符宽，最多 3 层，避免手机上缩进过深。 */
private fun indentLevel(prefix: String): Int {
    var width = 0
    for (ch in prefix) {
        width += if (ch == '\t') 2 else 1
    }
    return (width / 2).coerceIn(0, MAX_LIST_LEVEL)
}

/** 解析 `| --- | :---: |` 这类表格分隔行，返回每列对齐方式；不是分隔行时返回 null。 */
private fun parseTableSeparator(line: String): List<TableAlign>? {
    if (!line.contains('-')) return null
    val cells = splitTableRow(line)
    if (cells.isEmpty()) return null
    return cells.map { cell ->
        val trimmed = cell.trim()
        if (!TABLE_ALIGN_CELL.matches(trimmed)) return null
        when {
            trimmed.startsWith(":") && trimmed.endsWith(":") -> TableAlign.CENTER
            trimmed.endsWith(":") -> TableAlign.END
            else -> TableAlign.START
        }
    }
}

private fun splitTableRow(line: String): List<String> {
    val trimmed = line.trim().removePrefix("|").removeSuffix("|")
    // 保护转义的竖线，避免被误当成分隔符
    val placeholder = '\u0001'
    return trimmed.replace("\\|", placeholder.toString())
        .split('|')
        .map { it.replace(placeholder, '|').trim() }
}

private fun normalizeRow(cells: List<String>, size: Int): List<String> = when {
    cells.size == size -> cells
    cells.size > size -> cells.take(size)
    else -> cells + List(size - cells.size) { "" }
}

/**
 * 行内解析。
 *
 * 只用 `*` 表示粗体与斜体，不处理 `_`：模型经常在正文里写 `__init__`、
 * `snake_case_name` 这类标识符，按 Markdown 规则会把它们误渲染成粗体/斜体。
 */
/**
 * 行内解析。
 *
 * 只用 `*` 表示粗体与斜体，不处理 `_`：模型经常在正文里写 `__init__`、
 * `snake_case_name` 这类标识符，按 Markdown 规则会把它们误渲染成粗体/斜体。
 *
 * [depth] 是递归深度，用于防止栈溢出。真实模型输出里嵌套强调最多两三层，
 * 但恶意或异常的输入（大量连续 `*`）会让递归下降耗尽调用栈 ——
 * 这在长上下文渲染时表现为整个应用闪退。超过上限后按普通文本处理。
 */
internal fun parseInline(text: String, depth: Int = 0): List<InlineRun> {
    if (depth > MAX_INLINE_DEPTH) return listOf(InlineRun(text))
    val runs = mutableListOf<InlineRun>()
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isNotEmpty()) {
            runs += InlineRun(buffer.toString())
            buffer.clear()
        }
    }

    var index = 0
    while (index < text.length) {
        // 行内代码优先，里面的内容不再做 Markdown 解析
        if (text[index] == '`') {
            val close = text.indexOf('`', index + 1)
            if (close > index + 1) {
                flush()
                runs += InlineRun(text.substring(index + 1, close), code = true)
                index = close + 1
                continue
            }
        }

        // 图片 ![alt](url) 与链接 [label](url)：图片只保留替代文字
        val isImage = text.startsWith("![", index)
        val linkBracket = when {
            isImage -> index + 1
            text[index] == '[' -> index
            else -> -1
        }
        if (linkBracket >= 0) {
            val link = readLink(text, linkBracket)
            if (link != null) {
                flush()
                if (isImage) {
                    runs += InlineRun("［${link.label.ifBlank { "图片" }}］", italic = true)
                } else {
                    runs += InlineRun(link.label.ifBlank { link.url }, linkUrl = link.url)
                }
                index = link.end
                continue
            }
        }

        // 粗体
        if (text.startsWith("**", index)) {
            val close = text.indexOf("**", index + 2)
            if (close > index + 2) {
                flush()
                runs += parseInline(text.substring(index + 2, close), depth + 1).map { it.copy(bold = true) }
                index = close + 2
                continue
            }
        }

        // 删除线
        if (text.startsWith("~~", index)) {
            val close = text.indexOf("~~", index + 2)
            if (close > index + 2) {
                flush()
                runs += parseInline(text.substring(index + 2, close), depth + 1).map { it.copy(strike = true) }
                index = close + 2
                continue
            }
        }

        // 斜体：紧跟空白时不算，避免把乘号、项目符号当格式
        if (text[index] == '*') {
            val close = findItalicClose(text, index)
            if (close > 0) {
                val inner = text.substring(index + 1, close)
                if (inner.isNotBlank()) {
                    flush()
                    runs += parseInline(inner, depth + 1).map { it.copy(italic = true) }
                    index = close + 1
                    continue
                }
            }
        }

        buffer.append(text[index])
        index++
    }
    flush()
    return runs
}

private data class ParsedLink(val label: String, val url: String, val end: Int)

/**
 * 找单个 `*` 的收尾位置，返回其下标（找不到返回 -1）。
 *
 * 跳过 `**`：否则 `*斜体里有**加粗**部分*` 会在第一个 `**` 处提前收尾，
 * 导致整段斜体错位。同时要求收尾 `*` 前面不是空白，避免把乘号也算进来。
 */
private fun findItalicClose(text: String, open: Int): Int {
    if (open + 1 >= text.length || text[open + 1].isWhitespace()) return -1
    var cursor = open + 1
    while (cursor < text.length) {
        if (text[cursor] == '*') {
            // 双星属于粗体标记，整段跳过
            if (text.getOrNull(cursor + 1) == '*') {
                cursor += 2
                continue
            }
            if (!text[cursor - 1].isWhitespace()) return cursor
            return -1
        }
        cursor++
    }
    return -1
}

private fun readLink(text: String, start: Int): ParsedLink? {
    if (text.getOrNull(start) != '[') return null
    var depth = 0
    var cursor = start
    while (cursor < text.length) {
        when (text[cursor]) {
            '[' -> depth++
            ']' -> {
                depth--
                if (depth == 0) break
            }
        }
        cursor++
    }
    if (cursor >= text.length || text[cursor] != ']') return null
    val label = text.substring(start + 1, cursor)
    if (text.getOrNull(cursor + 1) != '(') return null
    val close = text.indexOf(')', cursor + 2)
    if (close < 0) return null
    // 目标里可能带 "标题"，只取前面的地址
    val url = text.substring(cursor + 2, close).trim().substringBefore(' ').trim()
    if (url.isEmpty()) return null
    return ParsedLink(label, url, close + 1)
}
