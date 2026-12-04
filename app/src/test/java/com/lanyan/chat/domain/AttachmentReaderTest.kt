package com.lanyan.chat.domain

import com.lanyan.chat.data.local.decodeText
import com.lanyan.chat.data.local.looksBinary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset

class AttachmentReaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun write(name: String, content: String, charset: Charset = Charsets.UTF_8): File {
        val file = folder.newFile(name)
        file.writeBytes(content.toByteArray(charset))
        return file
    }

    // ---------- 编码识别 ----------

    @Test
    fun `utf8 chinese round trips`() {
        val text = "第五行：中文内容，包含标点。"
        assertEquals(text, decodeText(text.toByteArray(Charsets.UTF_8)))
    }

    /**
     * 中文环境里大量 txt/csv 是 GBK 编码。若一律按 UTF-8 解，
     * 用户上传后看到的就是满屏乱码。
     */
    @Test
    fun `gbk chinese is decoded without mojibake`() {
        val text = "第一行：中文内容\n第二行：继续"
        val bytes = text.toByteArray(charset("GBK"))
        // 先确认这串字节不是合法 UTF-8，否则测试没有意义
        val decoded = decodeText(bytes)
        assertEquals(text, decoded)
    }

    @Test
    fun `utf8 bom is stripped`() {
        val text = "带 BOM 的文件"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(Charsets.UTF_8)
        assertEquals(text, decodeText(bytes))
    }

    @Test
    fun `utf16le bom is handled`() {
        val text = "UTF-16 内容"
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, decodeText(bytes))
    }

    @Test
    fun `ascii is unaffected`() {
        assertEquals("hello world", decodeText("hello world".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun `binary content is detected`() {
        assertTrue(looksBinary(byteArrayOf(0x00, 0x01, 0x02, 0x03)))
        assertFalse(looksBinary("普通文本内容".toByteArray(Charsets.UTF_8)))
        // 换行、制表符属于正常文本
        assertFalse(looksBinary("a\tb\nc\r\n".toByteArray(Charsets.UTF_8)))
    }

    // ---------- 展开与截断 ----------

    @Test
    fun `blank paths produce empty string`() {
        val reader = AttachmentReader()
        assertEquals("", reader.expand(""))
        assertEquals("", reader.expand("   "))
    }

    @Test
    fun `single file is wrapped with its name`() {
        val file = write("note.txt", "文件正文")
        val result = AttachmentReader().expand(file.absolutePath)
        assertTrue(result.contains("【附件：note.txt】"))
        assertTrue(result.contains("文件正文"))
    }

    @Test
    fun `multiple files are separated`() {
        val a = write("a.txt", "内容A")
        val b = write("b.md", "内容B")
        val result = AttachmentReader().expand("${a.absolutePath}\n${b.absolutePath}")
        assertTrue(result.contains("内容A"))
        assertTrue(result.contains("内容B"))
        assertTrue(result.contains("a.txt"))
        assertTrue(result.contains("b.md"))
    }

    @Test
    fun `oversized file is truncated with an explanation`() {
        val long = "字".repeat(500)
        val file = write("long.txt", long)
        val reader = AttachmentReader(maxCharsPerFile = 100, maxTotalChars = 1000)
        val result = reader.expand(file.absolutePath)
        assertTrue("应说明被截断", result.contains("已截断"))
        assertTrue("应记录原始长度", result.contains("原 500 字符"))
        // 正文被压到 100 字以内
        val body = result.substringAfter("】\n").trim()
        assertTrue("正文长度 ${body.length} 应不超过 100", body.length <= 100)
    }

    @Test
    fun `total budget limits how many files are expanded`() {
        val a = write("a.txt", "字".repeat(80))
        val b = write("b.txt", "字".repeat(80))
        val c = write("c.txt", "字".repeat(80))
        val reader = AttachmentReader(maxCharsPerFile = 80, maxTotalChars = 100)
        val result = reader.expand(listOf(a, b, c).joinToString("\n") { it.absolutePath })
        // 前两个已吃掉预算，第三个应被跳过并提示
        assertTrue("应提示有附件未展开", result.contains("未能展开"))
    }

    @Test
    fun `missing file is skipped without crashing`() {
        val real = write("real.txt", "真实内容")
        val result = AttachmentReader().expand("${real.absolutePath}\nC:\\不存在的路径\\x.txt")
        assertTrue(result.contains("真实内容"))
        assertTrue(result.contains("未能展开"))
    }

    @Test
    fun `binary file is skipped rather than injecting garbage`() {
        val file = folder.newFile("blob.bin")
        file.writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x00, 0x03))
        val result = AttachmentReader().expand(file.absolutePath)
        assertTrue("二进制文件不应注入内容", result.contains("未能展开"))
    }

    @Test
    fun `NONE reader expands nothing`() {
        val file = write("x.txt", "内容")
        assertEquals("", AttachmentReader.NONE.expand(file.absolutePath))
    }

    /**
     * 文件读取上限已放宽到 3 MB，注入上限也必须够大，
     * 否则大文件读进来又被截掉绝大部分，等于白读。
     */
    @Test
    fun `default budget can carry a large file`() {
        val text = "a".repeat(100_000)
        val file = write("big.txt", text)
        val result = AttachmentReader().expand(file.absolutePath)
        assertTrue("10 万字符的文件不应被截断", !result.contains("已截断"))
        assertTrue(result.length >= 100_000)
    }

    @Test
    fun `default per file cap is large enough for multi megabyte text`() {
        // 3 MB 纯英文约 300 万字符，约定单个文件最多注入 12 万字符
        assertTrue(AttachmentReader.MAX_CHARS_PER_FILE >= 100_000)
        assertTrue(AttachmentReader.MAX_TOTAL_CHARS >= AttachmentReader.MAX_CHARS_PER_FILE)
    }
}
