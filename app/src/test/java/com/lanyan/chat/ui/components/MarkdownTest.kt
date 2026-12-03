package com.lanyan.chat.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    // ---------- 代码块分段 ----------

    @Test
    fun `fenced code with language is split from text`() {
        val segments = parseCodeSegments(
            """
            前面说明
            ```kotlin
            val a = 1
            ```
            后面说明
            """.trimIndent(),
        )
        assertEquals(3, segments.size)
        assertTrue((segments[0] as MdSegment.Text).value.contains("前面说明"))
        val code = segments[1] as MdSegment.Code
        assertEquals("kotlin", code.language)
        assertEquals("val a = 1\n", code.value)
        assertTrue((segments[2] as MdSegment.Text).value.contains("后面说明"))
    }

    /** 流式输出时结尾的反引号还没到，此时不能把裸 ``` 直接显示给用户。 */
    @Test
    fun `unclosed fence still renders as code block`() {
        val segments = parseCodeSegments("解释一下\n```python\nprint(1)")
        assertEquals(2, segments.size)
        val code = segments[1] as MdSegment.Code
        assertEquals("python", code.language)
        assertEquals("print(1)", code.value)
    }

    @Test
    fun `markdown inside code fence is not parsed`() {
        // 代码块被切出来后，内容按原文渲染，不应再经过块级解析
        val segments = parseCodeSegments("```\n# 这不是标题\n- 这不是列表\n```")
        val code = segments.filterIsInstance<MdSegment.Code>().single()
        assertEquals("# 这不是标题\n- 这不是列表\n", code.value)
        // 整段只有一个代码块，没有任何 Text 段落被拿去解析成标题/列表
        assertTrue(segments.none { it is MdSegment.Text })
    }

    // ---------- 块级 ----------

    @Test
    fun `headings map to three levels`() {
        val blocks = parseMarkdownBlocks("# 一级\n## 二级\n### 三级\n##### 五级")
        val headings = blocks.filterIsInstance<MdBlock.Heading>()
        assertEquals(listOf(1, 2, 3, 3), headings.map { it.level })
        assertEquals("一级", headings[0].text)
    }

    @Test
    fun `bullet list keeps indentation level`() {
        val blocks = parseMarkdownBlocks(
            """
            - 第一层
              - 第二层
                - 第三层
            """.trimIndent(),
        )
        val bullets = blocks.filterIsInstance<MdBlock.Bullet>()
        assertEquals(3, bullets.size)
        assertEquals(listOf(0, 1, 2), bullets.map { it.level })
        assertEquals("第一层", bullets[0].text)
    }

    @Test
    fun `ordered list keeps numbers and supports chinese separator`() {
        val blocks = parseMarkdownBlocks("1. 苹果\n2、香蕉\n3) 橙子")
        val ordered = blocks.filterIsInstance<MdBlock.Ordered>()
        assertEquals(listOf(1, 2, 3), ordered.map { it.number })
        assertEquals("香蕉", ordered[1].text)
    }

    @Test
    fun `quote and divider are distinguished from list`() {
        val blocks = parseMarkdownBlocks("> 引用内容\n\n---\n\n- - -")
        assertEquals(1, blocks.count { it is MdBlock.Quote })
        // `---` 与 `- - -` 都应识别为分隔线，而不是无序列表
        assertEquals(2, blocks.count { it is MdBlock.Divider })
        assertEquals(0, blocks.count { it is MdBlock.Bullet })
    }

    @Test
    fun `multi line paragraph is merged`() {
        val blocks = parseMarkdownBlocks("第一行\n第二行\n\n新段落")
        val paragraphs = blocks.filterIsInstance<MdBlock.Paragraph>()
        assertEquals(2, paragraphs.size)
        assertEquals("第一行\n第二行", paragraphs[0].text)
    }

    // ---------- 表格 ----------

    @Test
    fun `table is parsed with alignments and rows`() {
        val blocks = parseMarkdownBlocks(
            """
            | 项目 | 数值 | 备注 |
            | :--- | ---: | :---: |
            | CPU | 80 | 正常 |
            | 内存 | 16 | 充足 |
            """.trimIndent(),
        )
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("项目", "数值", "备注"), table.headers)
        assertEquals(listOf(TableAlign.START, TableAlign.END, TableAlign.CENTER), table.alignments)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("CPU", "80", "正常"), table.rows[0])
    }

    @Test
    fun `table rows are padded when cells are missing`() {
        val blocks = parseMarkdownBlocks(
            """
            | A | B | C |
            | --- | --- | --- |
            | 1 | 2 |
            """.trimIndent(),
        )
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("1", "2", ""), table.rows[0])
    }

    @Test
    fun `pipe inside cell can be escaped`() {
        val blocks = parseMarkdownBlocks(
            """
            | 语法 | 含义 |
            | --- | --- |
            | a \| b | 或 |
            """.trimIndent(),
        )
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals("a | b", table.rows[0][0])
    }

    @Test
    fun `plain text with pipe is not a table`() {
        val blocks = parseMarkdownBlocks("这是一个 | 普通句子\n没有分隔行")
        assertTrue(blocks.none { it is MdBlock.Table })
        assertTrue(blocks.any { it is MdBlock.Paragraph })
    }

    // ---------- 行内 ----------

    @Test
    fun `bold italic and code are parsed`() {
        val runs = parseInline("普通 **加粗** 和 *斜体* 以及 `code`")
        assertTrue(runs.any { it.text == "加粗" && it.bold })
        assertTrue(runs.any { it.text == "斜体" && it.italic })
        assertTrue(runs.any { it.text == "code" && it.code })
    }

    @Test
    fun `strikethrough is parsed`() {
        val runs = parseInline("删除 ~~这段~~ 内容")
        assertTrue(runs.any { it.text == "这段" && it.strike })
    }

    @Test
    fun `link keeps label and url`() {
        val runs = parseInline("详见 [官方文档](https://example.com/doc)")
        val link = runs.single { it.linkUrl != null }
        assertEquals("官方文档", link.text)
        assertEquals("https://example.com/doc", link.linkUrl)
    }

    @Test
    fun `image keeps alt text and drops url`() {
        val runs = parseInline("![截图](https://example.com/a.png)")
        val alt = runs.single { it.text.contains("截图") }
        assertNull(alt.linkUrl)
    }

    @Test
    fun `inline code does not parse markdown inside`() {
        val runs = parseInline("`**不该加粗**`")
        assertEquals(1, runs.size)
        assertTrue(runs[0].code)
        assertTrue(runs[0].text.contains("**不该加粗**"))
    }

    /**
     * Python 标识符里的下划线不该被当成强调语法。
     * 模型回答代码相关问题时经常出现 `__init__`、`snake_case`，
     * 旧实现会把它们渲染成斜体/粗体，正文变得支离破碎。
     */
    @Test
    fun `underscores in identifiers stay literal`() {
        val runs = parseInline("调用 __init__ 时传入 snake_case_name")
        assertTrue(runs.none { it.bold || it.italic })
        assertTrue(runs.joinToString("") { it.text }.contains("__init__"))
    }

    @Test
    fun `asterisk used as multiplication is not italic`() {
        val runs = parseInline("3 * 4 * 5 = 60")
        assertTrue(runs.none { it.italic })
    }

    @Test
    fun `unclosed markers stay literal`() {
        val runs = parseInline("这里是 **没有闭合的加粗")
        assertTrue(runs.none { it.bold })
        assertTrue(runs.joinToString("") { it.text }.contains("**没有闭合"))
    }

    @Test
    fun `nested bold inside italic keeps both flags`() {
        val runs = parseInline("*斜体里有**加粗**部分*")
        assertTrue(runs.any { it.bold && it.italic })
    }
}
