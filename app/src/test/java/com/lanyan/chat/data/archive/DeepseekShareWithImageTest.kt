package com.lanyan.chat.data.archive

import com.lanyan.chat.data.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用真实「带图片」的分享响应做端到端校验
 * （share_id=1m9wb3g4pxfnszcjh4）。
 *
 * 这份数据的特征是：16 条消息、含 SEARCH/TIP 片段、含 2 条纯 FILE 消息
 * （用户只发了图片没写字），共 3 张图片。
 */
class DeepseekShareWithImageTest {

    @Test
    fun `all messages including image-only ones are imported`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_WITH_IMAGE)
        // 原始 HTML 里是 16 条，去掉 SYSTEM 后应全部保留
        assertEquals(16, chat.messages.size)
    }

    /**
     * 纯图片消息（没有文字，只有 FILE 片段）必须保留。
     * 早先的实现遇到 text 为空就丢弃整条消息，图片会全丢。
     */
    @Test
    fun `image only messages are kept`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_WITH_IMAGE)
        val withFiles = chat.messages.filter { it.files.isNotEmpty() }
        assertEquals("应解析出 2 条带文件的消息", 2, withFiles.size)

        val totalImages = withFiles.sumOf { message -> message.files.count { it.isImage } }
        assertEquals("共 3 张图片", 3, totalImages)
    }

    @Test
    fun `file metadata is parsed correctly`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_WITH_IMAGE)
        val firstFile = chat.messages.first { it.files.isNotEmpty() }.files.first()

        assertTrue("应标记为图片", firstFile.isImage)
        assertTrue("文件名不应为空", firstFile.fileName.isNotBlank())
        assertTrue("应拿到 signed_path", firstFile.signedPath.contains("file_id="))
        assertTrue("signed_path 应含 state 签名", firstFile.signedPath.contains("state="))
        assertTrue("应记录文件大小", firstFile.sizeBytes > 0)
    }

    /** 一条消息可以带多张图片（原分享里第二条 FILE 消息有 2 张）。 */
    @Test
    fun `multiple images per message are preserved`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_WITH_IMAGE)
        val multi = chat.messages.firstOrNull { it.files.size == 2 }
        assertTrue("应存在带 2 张图片的消息", multi != null)
    }

    /** SEARCH / TIP 片段不影响正文提取，用户与助手角色仍需交替。 */
    @Test
    fun `roles alternate correctly with mixed fragment types`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_WITH_IMAGE)
        chat.messages.forEachIndexed { index, message ->
            val expected = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT
            assertEquals("第 $index 条角色不对", expected, message.role)
        }
    }

    /** 文本内容仍正确，且没有被图片解析逻辑破坏。 */
    @Test
    fun `text content survives file parsing`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_WITH_IMAGE)
        assertEquals("莉奈娅", chat.messages[0].text)
        assertTrue(
            "助手回复应有实质内容",
            chat.messages[1].text.length > 50,
        )
    }
}
