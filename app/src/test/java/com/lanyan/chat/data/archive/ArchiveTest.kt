package com.lanyan.chat.data.archive

import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun conversation(id: String = "c1") = ConversationEntity(
        id = id,
        title = "测试对话",
        createdAt = 1000L,
        updatedAt = 2000L,
        summary = "摘要内容",
        summarizedMessageCount = 3,
        autoTitled = true,
        systemPrompt = "你是助手",
        isGroup = false,
        memberIds = "",
        modelProfileId = "profile-1",
    )

    private fun message(id: String, index: Int) = MessageEntity(
        id = id,
        conversationId = "c1",
        role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
        content = "第 $index 条",
        createdAt = index.toLong(),
        status = DeliveryStatus.COMPLETE,
    )

    // ---------- 往返一致性 ----------

    @Test
    fun `conversation round trips through archive`() {
        val source = conversation()
        val messages = (0 until 4).map { message("m$it", it) }

        val archive = ArchiveMapper.toArchive(source, messages, emptyMap(), emptyMap())
        val (restored, restoredMessages) = ArchiveMapper.toEntities(
            archive = archive,
            resolveFile = { null },
            newConversationId = "new-id",
        )

        assertEquals("new-id", restored.id)
        assertEquals("测试对话", restored.title)
        assertEquals("摘要内容", restored.summary)
        assertEquals(3, restored.summarizedMessageCount)
        assertEquals("你是助手", restored.systemPrompt)
        assertEquals(4, restoredMessages.size)
        assertEquals("第 0 条", restoredMessages[0].content)
        assertTrue(restoredMessages.all { it.conversationId == "new-id" })
    }

    /**
     * 模型配置 id 是本机设置里的东西，跨设备导入后并不存在。
     * 保留它会让对话绑到一个不存在的模型上，所以导入时清空。
     */
    @Test
    fun `import clears model profile binding`() {
        val archive = ArchiveMapper.toArchive(conversation(), emptyList(), emptyMap(), emptyMap())
        val (restored, _) = ArchiveMapper.toEntities(archive, { null })
        assertNull(restored.modelProfileId)
    }

    @Test
    fun `message ids are rebuilt so repeated imports do not collide`() {
        val archive = ArchiveMapper.toArchive(conversation(), listOf(message("m0", 0)), emptyMap(), emptyMap())
        val (_, first) = ArchiveMapper.toEntities(archive, { null }, newConversationId = "a")
        val (_, second) = ArchiveMapper.toEntities(archive, { null }, newConversationId = "b")
        assertTrue(first[0].id != second[0].id)
    }

    @Test
    fun `file paths are rewritten to archive entries and back`() {
        val image = folder.newFile("pic.jpg")
        val messageEntity = message("m0", 0).copy(imagePaths = image.absolutePath)
        val entries = mapOf(image.absolutePath to "files/pic.jpg")

        val archive = ArchiveMapper.toArchive(conversation(), listOf(messageEntity), entries, entries)
        assertEquals(listOf("files/pic.jpg"), archive.messages[0].images)

        val (_, restored) = ArchiveMapper.toEntities(
            archive = archive,
            resolveFile = { entry -> if (entry == "files/pic.jpg") "/local/pic.jpg" else null },
        )
        assertEquals("/local/pic.jpg", restored[0].imagePaths)
    }

    @Test
    fun `unknown enum values fall back safely`() {
        val archive = ArchiveMapper.toArchive(conversation(), listOf(message("m0", 0)), emptyMap(), emptyMap())
        val broken = archive.copy(
            messages = archive.messages.map { it.copy(role = "SUPERUSER", status = "???") },
        )
        val (_, restored) = ArchiveMapper.toEntities(broken, { null })
        assertEquals(MessageRole.USER, restored[0].role)
        assertEquals(DeliveryStatus.COMPLETE, restored[0].status)
    }

    // ---------- ZIP 打包与解包 ----------

    @Test
    fun `zip write and unpack preserve content`() {
        val attachment = folder.newFile("note.txt")
        attachment.writeText("附件正文")
        val msg = message("m0", 0).copy(attachmentPaths = attachment.absolutePath)

        val refs = ArchiveMapper.collectFiles(conversation(), listOf(msg))
        val entries = refs.associate { it.absolutePath to it.archiveEntry }
        val archive = ArchiveMapper.toArchive(conversation(), listOf(msg), entries, entries)
        val manifest = ArchiveManifest(
            exportedAt = 1L,
            appVersion = "1.0",
            conversationCount = 1,
            messageCount = 1,
            fileCount = 1,
        )

        val zip = File(folder.root, "out.zip")
        ArchivePackage.write(zip, manifest, archive, refs)
        assertTrue(zip.length() > 0)

        val unpacked = ArchivePackage.unpack(zip, File(folder.root, "unpacked"))
        assertEquals(1, unpacked.conversation.messages.size)
        assertEquals("测试对话", unpacked.conversation.title)
        val restoredFile = unpacked.files[entries.getValue(attachment.absolutePath)]
        assertTrue(restoredFile != null && restoredFile.readText() == "附件正文")
    }

    /** 两个不同目录的同名附件不能产生重复 ZIP 条目（会让整次导出失败）。 */
    @Test
    fun `collectFiles unique entries for same basename`() {
        val a = folder.newFolder("a").resolve("note.txt").apply { writeText("A") }
        val b = folder.newFolder("b").resolve("note.txt").apply { writeText("B") }
        val msg = message("m0", 0).copy(attachmentPaths = "${a.absolutePath}\n${b.absolutePath}")

        val refs = ArchiveMapper.collectFiles(conversation(), listOf(msg))

        assertEquals("应收集两个文件", 2, refs.size)
        assertEquals("归档条目名必须唯一", 2, refs.map { it.archiveEntry }.toSet().size)
    }

    /** 思考过程与大纲相关字段必须随归档往返保留。 */
    @Test
    fun `reasoning and outline fields round trip`() {
        val source = conversation().copy(
            transcript = "完整转录",
            outlinePrompt = "大纲上下文",
        )
        val messages = listOf(
            message("m0", 0).copy(reasoning = "思考过程", reasoningMillis = 1234),
        )

        val archive = ArchiveMapper.toArchive(source, messages, emptyMap(), emptyMap())
        val (restored, restoredMessages) = ArchiveMapper.toEntities(archive, { null })

        assertEquals("完整转录", restored.transcript)
        assertEquals("大纲上下文", restored.outlinePrompt)
        assertEquals("思考过程", restoredMessages[0].reasoning)
        assertEquals(1234L, restoredMessages[0].reasoningMillis)
    }

    // ---------- 安全：路径穿越 ----------

    /**
     * ZIP 条目名可以是 `../evil.txt`。若不校验，解包时会写到目标目录之外，
     * 覆盖应用私有目录甚至其他位置的文件。这是导入功能必须防住的一类攻击。
     */
    @Test
    fun `path traversal entry is rejected`() {
        val zip = File(folder.root, "evil.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("conversation.json"))
            out.write(validConversationJson().toByteArray())
            out.closeEntry()
            out.putNextEntry(ZipEntry("files/../../../evil.txt"))
            out.write("恶意内容".toByteArray())
            out.closeEntry()
        }
        val target = File(folder.root, "safe")
        val error = runCatching { ArchivePackage.unpack(zip, target) }.exceptionOrNull()
        assertTrue("应拒绝路径穿越，实际：$error", error != null)
        assertTrue("不应在目标外创建文件", !File(folder.root.parentFile, "evil.txt").exists())
    }

    @Test
    fun `absolute path entry is rejected`() {
        val zip = File(folder.root, "abs.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("conversation.json"))
            out.write(validConversationJson().toByteArray())
            out.closeEntry()
            out.putNextEntry(ZipEntry("files/C:/windows/system32/x.txt"))
            out.write("x".toByteArray())
            out.closeEntry()
        }
        val error = runCatching {
            ArchivePackage.unpack(zip, File(folder.root, "safe2"))
        }.exceptionOrNull()
        assertTrue("应拒绝绝对路径，实际：$error", error != null)
    }

    @Test
    fun `missing conversation json fails with a clear message`() {
        val zip = File(folder.root, "empty.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("readme.txt"))
            out.write("not an archive".toByteArray())
            out.closeEntry()
        }
        val error = runCatching {
            ArchivePackage.unpack(zip, File(folder.root, "safe3"))
        }.exceptionOrNull()
        assertTrue(error != null && error.message!!.contains("找不到聊天数据"))
    }

    private fun validConversationJson(): String = """
        {"id":"c1","title":"T","createdAt":1,"updatedAt":2,"messages":[]}
    """.trimIndent()
}
