package com.lanyan.chat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.lanyan.chat.ui.theme.LocalAppStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BODY_SIZE = 17.sp
private val BODY_LINE_HEIGHT = 30.sp
private const val TAG_URL = "url"

@Composable
fun MessageContent(content: String, modifier: Modifier = Modifier) {
    // 解析放在 runCatching 里：即使遇到异常输入（极端嵌套、畸形标记），
    // 也退化成纯文本显示，而不是让整个会话界面闪退。
    val segments = remember(content) {
        runCatching { parseCodeSegments(content) }
            .getOrElse { listOf(MdSegment.Text(content)) }
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        segments.forEach { segment ->
            when (segment) {
                is MdSegment.Text -> if (segment.value.isNotBlank()) {
                    MarkdownBlocks(segment.value)
                }
                is MdSegment.Code -> CodeBlock(segment.language, segment.value)
            }
        }
    }
}

@Composable
private fun CodeBlock(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    val appStyle = LocalAppStyle.current
    Surface(
        color = Color(0xFF171B26),
        shape = RoundedCornerShape(appStyle.radiusMedium),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = language.ifBlank { "代码" },
                    color = Color(0xFF9DA7BA),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { clipboard.setText(AnnotatedString(code.trim())) }) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = Color(0xFF9DA7BA),
                        modifier = Modifier.height(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("复制", color = Color(0xFF9DA7BA), fontSize = 12.sp)
                }
            }
            SelectionContainer {
                Text(
                    text = code.trim(),
                    color = Color(0xFFF1F4FA),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun MarkdownBlocks(value: String) {
    val blocks = remember(value) {
        runCatching { parseMarkdownBlocks(value) }
            .getOrElse { listOf(MdBlock.Paragraph(value)) }
    }
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Heading -> MarkdownText(
                        text = inlineOf(block.text),
                        fontSize = when (block.level) {
                            1 -> 24.sp
                            2 -> 21.sp
                            else -> 19.sp
                        },
                        lineHeight = when (block.level) {
                            1 -> 32.sp
                            2 -> 29.sp
                            else -> 27.sp
                        },
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = if (block.level == 1) 6.dp else 3.dp),
                    )

                    is MdBlock.Paragraph -> MarkdownText(
                        text = inlineOf(block.text),
                        fontSize = BODY_SIZE,
                        lineHeight = BODY_LINE_HEIGHT,
                        fontWeight = FontWeight.Medium,
                    )

                    is MdBlock.Bullet -> ListRow(
                        marker = "•",
                        level = block.level,
                        text = inlineOf(block.text),
                    )

                    is MdBlock.Ordered -> ListRow(
                        marker = "${block.number}.",
                        level = block.level,
                        text = inlineOf(block.text),
                    )

                    is MdBlock.Quote -> Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(Modifier.width(10.dp))
                        MarkdownText(
                            text = inlineOf(block.text),
                            fontSize = 16.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.Medium,
                            italic = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    is MdBlock.Table -> MarkdownTable(block)

                    MdBlock.Divider -> HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * 带链接处理的文本。用 `onTextLayout` 拿到排版结果，点击时把坐标换算成字符偏移，
 * 再反查该位置上的链接标注 —— 这样链接才真的能点开，而不是只有下划线样式。
 */
@Composable
private fun MarkdownText(
    text: AnnotatedString,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    italic: Boolean = false,
) {
    val uriHandler = LocalUriHandler.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val clickable = text.getStringAnnotations(TAG_URL, 0, text.length).isNotEmpty()

    Text(
        text = text,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        fontStyle = if (italic) FontStyle.Italic else null,
        color = MaterialTheme.colorScheme.onSurface,
        onTextLayout = { layout = it },
        modifier = if (clickable) {
            modifier.pointerInput(text) {
                detectTapGestures { position ->
                    layout?.let { result ->
                        val offset = result.getOffsetForPosition(position)
                        text.getStringAnnotations(TAG_URL, offset, offset)
                            .firstOrNull()
                            ?.let { annotation -> runCatching { uriHandler.openUri(annotation.item) } }
                    }
                }
            }
        } else {
            modifier
        },
    )
}

@Composable
private fun ListRow(marker: String, level: Int, text: AnnotatedString) {
    Row(modifier = Modifier.fillMaxWidth().padding(start = (level * 16).dp)) {
        Text(
            text = marker,
            fontSize = BODY_SIZE,
            lineHeight = BODY_LINE_HEIGHT,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        MarkdownText(
            text = text,
            fontSize = BODY_SIZE,
            lineHeight = BODY_LINE_HEIGHT,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 表格：按内容长度分配列宽，长文本自动换行，整表铺满可用宽度。
 *
 * 早先用等宽分列 + 横向滚动，手机上三列各占 1/3，内容一长就换行凌乱、
 * 右侧还会被裁掉，必须横向滑动才能看完 —— 实测很难用。
 * 改为按「该列最长内容」加权分配宽度并压缩差距，短列不浪费空间、
 * 长列拿到更多宽度且换行整齐。
 */
@Composable
private fun MarkdownTable(block: MdBlock.Table) {
    val border = MaterialTheme.colorScheme.outlineVariant
    val weights = remember(block) { columnWeights(block) }
    val appStyle = LocalAppStyle.current
    Surface(
        shape = RoundedCornerShape(appStyle.radiusSmall),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(1.dp)) {
            Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
                block.headers.forEachIndexed { index, header ->
                    TableCell(
                        text = inlineOf(header),
                        align = block.alignments.getOrElse(index) { TableAlign.START },
                        weight = FontWeight.SemiBold,
                        columnWeight = weights.getOrElse(index) { 1f },
                    )
                }
            }
            block.rows.forEach { row ->
                HorizontalDivider(color = border)
                Row {
                    row.forEachIndexed { index, cell ->
                        TableCell(
                            text = inlineOf(cell),
                            align = block.alignments.getOrElse(index) { TableAlign.START },
                            weight = FontWeight.Normal,
                            columnWeight = weights.getOrElse(index) { 1f },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 计算每列相对权重：取该列最长单元格的字符数，开方压缩差距后限制在 1..6。
 *
 * 直接按比例分，一列 60 字对一列 4 字会把短列压到看不清；
 * 开方后约 7.7 : 2，长短列都能正常显示。
 */
internal fun columnWeights(block: MdBlock.Table): List<Float> {
    val columnCount = block.headers.size
    if (columnCount == 0) return emptyList()
    return (0 until columnCount).map { index ->
        val headerLength = block.headers.getOrNull(index)?.length ?: 0
        val cellLength = block.rows.maxOfOrNull { it.getOrNull(index)?.length ?: 0 } ?: 0
        val longest = maxOf(headerLength, cellLength).coerceAtLeast(2)
        kotlin.math.sqrt(longest.toDouble()).toFloat().coerceIn(1f, 6f)
    }
}

@Composable
private fun RowScope.TableCell(
    text: AnnotatedString,
    align: TableAlign,
    weight: FontWeight,
    columnWeight: Float,
) {
    MarkdownText(
        text = text,
        fontSize = 15.sp,
        lineHeight = 24.sp,
        fontWeight = weight,
        modifier = Modifier
            .weight(columnWeight)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    )
}

/** 把 [InlineRun] 列表烘成带样式的 AnnotatedString，同时写入链接标注。 */
@Composable
private fun inlineOf(text: String): AnnotatedString {
    val runs = remember(text) {
        runCatching { parseInline(text) }.getOrElse { listOf(InlineRun(text)) }
    }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    return remember(runs, linkColor, codeBg) {
        buildAnnotatedString {
            runs.forEach { run ->
                val style = SpanStyle(
                    fontWeight = if (run.bold) FontWeight.Bold else null,
                    fontStyle = if (run.italic) FontStyle.Italic else null,
                    fontFamily = if (run.code) FontFamily.Monospace else null,
                    background = if (run.code) codeBg else Color.Unspecified,
                    textDecoration = when {
                        run.strike -> TextDecoration.LineThrough
                        run.linkUrl != null -> TextDecoration.Underline
                        else -> null
                    },
                    color = if (run.linkUrl != null) linkColor else Color.Unspecified,
                )
                if (run.linkUrl != null) {
                    pushStringAnnotation(TAG_URL, run.linkUrl)
                    pushStyle(style)
                    append(run.text)
                    pop()
                    pop()
                } else {
                    pushStyle(style)
                    append(run.text)
                    pop()
                }
            }
        }
    }
}
