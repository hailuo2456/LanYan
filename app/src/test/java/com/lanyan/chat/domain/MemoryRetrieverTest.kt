package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.model.MemoryCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRetrieverTest {
    @Test
    fun `relevant preference ranks before unrelated memory`() {
        val preference = memory("1", "用户喜欢简洁直接的回答", MemoryCategory.PREFERENCE, 3)
        val location = memory("2", "用户居住在上海", MemoryCategory.PROFILE, 5)
        val result = MemoryRetriever.retrieve(
            query = "以后回答能否更简洁？",
            memories = listOf(location, preference),
            now = 1_000_000L,
        )
        assertEquals("1", result.first().id)
    }

    @Test
    fun `disabled memories are never retrieved`() {
        val disabled = memory("1", "用户喜欢红茶").copy(enabled = false)
        val enabled = memory("2", "用户从事产品设计")
        val result = MemoryRetriever.retrieve("红茶", listOf(disabled, enabled))
        assertTrue(result.none { it.id == "1" })
    }

    @Test
    fun `unrelated memories are not injected at all`() {
        val result = MemoryRetriever.retrieve(
            "今天天气不错，随便聊聊",
            listOf(memory("1", "用户喜欢红茶")),
        )

        assertTrue("没有关键词重叠就不该注入，也不该记使用次数", result.isEmpty())
    }

    @Test
    fun `similar memories can be detected for updates`() {
        val similarity = MemoryRetriever.similarity("用户喜欢简洁的回答", "用户喜欢简洁直接的回答")
        assertTrue(similarity > 0.5)
    }

    @Test
    fun `retrieval respects limit`() {
        val memories = (1..10).map { memory(it.toString(), "用户喜欢第 $it 种设计") }
        assertEquals(5, MemoryRetriever.retrieve("设计", memories).size)
    }

    @Test
    fun `tokenization is capped for huge queries`() {
        // 20,000 个唯一词；如果不设上限，分词会创建海量中间字符串
        val huge = (0 until 20_000).joinToString(" ") { "word$it" }
        val tokens = MemoryRetriever.tokens(huge)
        assertTrue("分词数量应受限，实际 ${tokens.size}", tokens.size < 2_000)
    }

    private fun memory(
        id: String,
        content: String,
        category: MemoryCategory = MemoryCategory.FACT,
        importance: Int = 3,
    ) = MemoryEntity(
        id = id,
        category = category,
        content = content,
        importance = importance,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
