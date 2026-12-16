package com.lanyan.chat.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Update
    suspend fun update(conversation: ConversationEntity)

    @Delete
    suspend fun delete(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, autoTitled = 1 WHERE id = :id")
    suspend fun rename(id: String, title: String)

    @Query("UPDATE conversations SET summary = '', summarizedMessageCount = 0, transcript = '', outlinePrompt = '' WHERE id = :id")
    suspend fun clearSummary(id: String)

    @Query("SELECT id FROM conversations WHERE summary != '' OR transcript != ''")
    suspend fun idsWithOutlinedContent(): List<String>

    @Query("UPDATE conversations SET transcript = '' WHERE id = :id")
    suspend fun clearStoredTranscript(id: String)

    @Query("UPDATE conversations SET aiAvatarPath = :path WHERE id = :id")
    suspend fun setAiAvatar(id: String, path: String?)

    @Query("UPDATE conversations SET userAvatarPath = :path WHERE id = :id")
    suspend fun setUserAvatar(id: String, path: String?)

    @Query("UPDATE conversations SET systemPrompt = :prompt WHERE id = :id")
    suspend fun setPrompt(id: String, prompt: String?)

    @Query("UPDATE conversations SET modelProfileId = :profileId WHERE id = :id")
    suspend fun setModelProfile(id: String, profileId: String?)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeForConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    suspend fun getForConversation(conversationId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Update
    suspend fun update(message: MessageEntity)

    @Delete
    suspend fun delete(message: MessageEntity)

    /** 一次删除某条消息之后的所有消息（排序口径与 observeForConversation 一致）。 */
    @Query(
        "DELETE FROM messages WHERE conversationId = :conversationId " +
            "AND (createdAt > :createdAt OR (createdAt = :createdAt AND id > :id))",
    )
    suspend fun deleteAfter(conversationId: String, createdAt: Long, id: String)

    // ---- 超长消息正文溢出表 ----

    @Query("SELECT messageId FROM message_overflow")
    suspend fun overflowMessageIds(): List<String>

    @Query("SELECT length(content) FROM message_overflow WHERE messageId = :id")
    suspend fun overflowLength(id: String): Int?

    @Query("SELECT substr(content, :start, :count) FROM message_overflow WHERE messageId = :id")
    suspend fun overflowSlice(id: String, start: Int, count: Int): String?

    @Query("SELECT content FROM messages WHERE id = :id")
    suspend fun contentOf(id: String): String?

    @Query("SELECT attachmentPaths FROM messages WHERE id = :id")
    suspend fun attachmentPathsOf(id: String): String?

    /** 只有消息正文仍是迁移后的预览时才更新，避免覆盖用户在此期间做的编辑。 */
    @Query(
        "UPDATE messages SET content = :content, attachmentPaths = :attachmentPaths " +
            "WHERE id = :id AND content = :expectedContent",
    )
    suspend fun replaceMessageTextIfUnchanged(
        id: String,
        expectedContent: String,
        content: String,
        attachmentPaths: String,
    ): Int

    @Query("DELETE FROM message_overflow WHERE messageId = :id")
    suspend fun deleteOverflow(id: String)

    @Query(
        "DELETE FROM message_overflow WHERE messageId IN " +
            "(SELECT id FROM messages WHERE conversationId = :conversationId)",
    )
    suspend fun deleteOverflowForConversation(conversationId: String)

    @Query(
        "DELETE FROM message_overflow WHERE messageId IN (" +
            "SELECT id FROM messages WHERE conversationId = :conversationId " +
            "AND (createdAt > :createdAt OR (createdAt = :createdAt AND id > :id)))",
    )
    suspend fun deleteOverflowAfter(conversationId: String, createdAt: Long, id: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: String)

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun countAll(): Int

    @Query("SELECT * FROM messages WHERE role = 'USER' ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecentUserMessages(limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC LIMIT :limit")
    suspend fun getFirstForConversation(conversationId: String, limit: Int): List<MessageEntity>
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE enabled = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabled(): List<MemoryEntity>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun getAll(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun get(id: String): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: MemoryEntity)

    @Update
    suspend fun update(memory: MemoryEntity)

    @Delete
    suspend fun delete(memory: MemoryEntity)

    @Query("DELETE FROM memories")
    suspend fun clear()

    @Query("DELETE FROM memories WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}
