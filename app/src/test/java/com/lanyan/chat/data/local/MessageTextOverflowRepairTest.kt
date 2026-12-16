package com.lanyan.chat.data.local

import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.domain.FakeMessageDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageTextOverflowRepairTest {

    @Test
    fun `overflow is converted to attachment and preview saved`() = runTest {
        val dao = FakeMessageDao()
        val id = "message-1"
        val full = "长".repeat(120_000)
        val preview = full.take(500)
        dao.rows += message(id, content = preview + LongMessageText.NOTE_TRANSFERRING)
        dao.overflowRows[id] = full

        val writes = mutableListOf<Pair<String, String>>()
        val repair = MessageTextOverflowRepair(
            messageDao = dao,
            writeAttachment = { fileName, text ->
                writes += fileName to text
                "/fake/$fileName"
            },
        )

        repair.convertPending()

        assertEquals(1, writes.size)
        assertEquals(full, writes.first().second)
        assertTrue(writes.first().first.startsWith(LongMessageText.AUTO_ATTACHMENT_PREFIX))
        val stored = dao.rows.first()
        assertEquals(preview + LongMessageText.NOTE_SAVED, stored.content)
        assertTrue(stored.attachmentPaths.contains("/fake/"))
        assertFalse("转换完成后应删除溢出内容", dao.overflowRows.containsKey(id))
    }

    @Test
    fun `edited message is never overwritten by stale overflow`() = runTest {
        val dao = FakeMessageDao()
        val id = "message-2"
        val full = "旧内容".repeat(60_000)
        dao.rows += message(id, content = "用户已经改过了")
        dao.overflowRows[id] = full

        var wrote = false
        val repair = MessageTextOverflowRepair(
            messageDao = dao,
            writeAttachment = { fileName, _ ->
                wrote = true
                "/fake/$fileName"
            },
        )

        repair.convertPending()

        assertFalse("不应覆盖用户编辑后的内容", wrote)
        assertEquals("用户已经改过了", dao.rows.first().content)
        assertFalse(dao.overflowRows.containsKey(id))
    }

    @Test
    fun `deleted message overflow is dropped`() = runTest {
        val dao = FakeMessageDao()
        dao.overflowRows["gone"] = "内容".repeat(100_000)

        var wrote = false
        val repair = MessageTextOverflowRepair(
            messageDao = dao,
            writeAttachment = { _, _ ->
                wrote = true
                "/fake/x"
            },
        )

        repair.convertPending()

        assertFalse(wrote)
        assertTrue(dao.overflowRows.isEmpty())
    }

    private fun message(id: String, content: String) = com.lanyan.chat.data.local.MessageEntity(
        id = id,
        conversationId = "c1",
        role = MessageRole.USER,
        content = content,
        status = DeliveryStatus.COMPLETE,
    )
}
