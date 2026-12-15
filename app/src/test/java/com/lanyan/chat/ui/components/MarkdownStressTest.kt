package com.lanyan.chat.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 长文本解析的稳定性与性能。
 *
 * 用户反馈「长上下文对话会直接崩溃」。渲染管线有两类风险：
 * 1. 行内样式递归解析没有深度限制 → StackOverflowError
 * 2. 块级解析每行都新建正则 → 长文本下极慢，可能 ANR
 *
 * 这里用真实规模的长文本压测，把「不崩」和「够快」变成可验证的契约。
 */
class MarkdownStressTest {

    /** 生成一段接近真实模型输出的长回复。 */
    private fun longReply(paragraphs: Int): String = buildString {
        repeat(paragraphs) { index ->
            appendLine("## 第 $index 节")
            appendLine()
            appendLine("这是第 $index 段的正文，包含 **加粗**、*斜体*、`代码` 与 [链接](https://example.com/$index)。")
            appendLine()
            appendLine("- 列表项 A$index")
            appendLine("- 列表项 B$index")
            appendLine()
            appendLine("```kotlin")
            appendLine("val x$index = $index")
            appendLine("```")
            appendLine()
            appendLine("> 引用第 $index 段")
            appendLine()
        }
        appendLine("| 列一 | 列二 |")
        appendLine("| --- | --- |")
        repeat(10) { appendLine("| 值 $it | 数据 $it |") }
    }

    /** 大量嵌套强调标记是最容易压爆递归的输入。 */
    private fun deeplyNested(depth: Int): String {
        val open = "*".repeat(depth)
        val close = "*".repeat(depth)
        return open + "深层嵌套内容" + close
    }

    @Test
    fun `very long reply parses within a reasonable time`() {
        val content = longReply(800)
        assertTrue("样本应足够长，实际 ${content.length}", content.length > 100_000)

        val start = System.currentTimeMillis()
        val segments = parseCodeSegments(content)
        val blocks = segments.filterIsInstance<MdSegment.Text>().flatMap { parseMarkdownBlocks(it.value) }
        val elapsed = System.currentTimeMillis() - start

        assertTrue("应解析出内容", blocks.isNotEmpty())
        // 10 万字符在 8 秒内应当完成；实际实现远快于此，留足余量避免机器慢时误报
        assertTrue("解析耗时过长：${elapsed}ms", elapsed < 8_000)
    }

    /**
     * 深度嵌套不能栈溢出。
     *
     * 递归下降解析器遇到 5000 层 `*` 会耗尽栈空间。修复后应有深度上限，
     * 超出的部分按普通文本处理而不是崩溃。
     */
    @Test
    fun `deeply nested emphasis does not overflow the stack`() {
        val input = deeplyNested(5_000)
        val outcome = runCatching { parseInline(input) }
        assertTrue(
            "深层嵌套不应抛异常，实际：${outcome.exceptionOrNull()}",
            outcome.isSuccess,
        )
    }

    @Test
    fun `nested emphasis at moderate depth still works`() {
        val runs = parseInline("*外层里有**加粗**部分*")
        assertTrue(runs.any { it.bold && it.italic })
    }

    @Test
    fun `pathological many markers stays bounded`() {
        val input = "*a*".repeat(20_000)
        val start = System.currentTimeMillis()
        val runs = runCatching { parseInline(input) }
        val elapsed = System.currentTimeMillis() - start
        assertTrue("应能完成解析：${runs.exceptionOrNull()}", runs.isSuccess)
        assertTrue("不应耗时过长：${elapsed}ms", elapsed < 5_000)
        assertTrue(runs.getOrNull()?.isNotEmpty() == true)
    }

    @Test
    fun `long single line without newlines is handled`() {
        val input = "很长的一行内容，没有任何换行。".repeat(8_000)
        val start = System.currentTimeMillis()
        val blocks = parseMarkdownBlocks(input)
        val elapsed = System.currentTimeMillis() - start
        assertTrue("应解析为段落", blocks.isNotEmpty())
        assertTrue("不应耗时过长：${elapsed}ms", elapsed < 5_000)
    }

    @Test
    fun `huge table does not blow up`() {
        val table = buildString {
            appendLine("| A | B | C |")
            appendLine("| --- | --- | --- |")
            repeat(2_000) { appendLine("| $it | 数据 $it | 备注 $it |") }
        }
        val start = System.currentTimeMillis()
        val blocks = parseMarkdownBlocks(table)
        val elapsed = System.currentTimeMillis() - start
        val parsedTable = blocks.filterIsInstance<MdBlock.Table>().firstOrNull()
        assertTrue("应解析出表格", parsedTable != null)
        assertTrue("行数应完整：${parsedTable?.rows?.size}", parsedTable?.rows?.size == 2_000)
        assertTrue("不应耗时过长：${elapsed}ms", elapsed < 5_000)
    }

    @Test
    fun `many code fences are matched correctly`() {
        val content = buildString {
            repeat(500) {
                appendLine("文本 $it")
                appendLine("```js")
                appendLine("console.log($it)")
                appendLine("```")
            }
        }
        val segments = parseCodeSegments(content)
        val codeCount = segments.count { it is MdSegment.Code }
        assertTrue("代码块数量应为 500，实际 $codeCount", codeCount == 500)
    }
}
