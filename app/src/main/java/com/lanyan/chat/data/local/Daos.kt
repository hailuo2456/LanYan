package com.lanyan.chat.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Transaction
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

    /** 会话级思考强度；传 null 表示沿用模型配置的默认。 */
    @Query("UPDATE conversations SET reasoningEffort = :effort WHERE id = :id")
    suspend fun setReasoningEffort(id: String, effort: String?)


    /**
     * 给还没绑定模型的旧会话补上绑定。
     *
     * 早期版本只有一个模型，会话表里的 modelProfileId 是空的；多模型上线后这些会话
     * 会跟着「当前选中的模型」跑，表现为在首页切换模型、老会话也跟着换模型。
     */
    @Query("UPDATE conversations SET modelProfileId = :profileId WHERE modelProfileId IS NULL")
    suspend fun bindUnboundModel(profileId: String)
}

@Dao
interface MessageDao {
    /**
     * 全量读取（后台任务用）。
     *
     * 必须在事务里执行：结果集超出单个 CursorWindow 时 Android 会分多次填充窗口，
     * 两次填充之间如果有并发写入，行数变化会让 Cursor 按旧行数索引而崩溃。
     * 事务保证整次读取看到同一个快照；调用方仍应优先用下面的分页接口。
     */
    @Transaction
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    suspend fun getForConversation(conversationId: String): List<MessageEntity>

    /** 最近 [limit] 条消息（倒序返回，调用方再反转成时间正序）。界面窗口与上下文都用它。 */
    @Transaction
    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt DESC, id DESC LIMIT :limit",
    )
    fun observeRecentForConversation(conversationId: String, limit: Int): Flow<List<MessageEntity>>

    @Transaction
    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt DESC, id DESC LIMIT :limit",
    )
    suspend fun getRecentForConversation(conversationId: String, limit: Int): List<MessageEntity>

    /** 关键集分页：取 (createdAt, id) 之前的 [limit] 条，避免 OFFSET 在并发写入下错位。 */
    @Transaction
    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "AND (createdAt < :createdAt OR (createdAt = :createdAt AND id < :id)) " +
            "ORDER BY createdAt DESC, id DESC LIMIT :limit",
    )
    suspend fun getBefore(conversationId: String, createdAt: Long, id: String, limit: Int): List<MessageEntity>

    /** 消息总数：只读一行标量，不会撑爆 CursorWindow。 */
    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId")
    suspend fun countForConversation(conversationId: String): Int

    /**
     * 「可进入上下文」的消息条数：排除失败的消息与空消息。
     *
     * 这个口径必须和 MemoryConsolidator.countableForContext 保持一致：
     * 摘要锚点（summarizedMessageCount）记在这个口径上，口径一变，
     * 历史会话的锚点就会错位，窗口起点跟着漂。
     */
    @Query(
        "SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId " +
            "AND status != 'ERROR' AND (content <> '' OR imagePaths <> '' OR attachmentPaths <> '')"
    )
    suspend fun countContextualForConversation(conversationId: String): Int

    /**
     * 最近 [limit] 条「可进入上下文」的消息（时间倒序）。
     *
     * 用来组装锚定窗口：窗口起点固定在摘要边界，之后只增不减，
     * 每轮请求的前缀与上一轮完全一致，前缀缓存才能命中。
     */
    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "AND status != 'ERROR' AND (content <> '' OR imagePaths <> '' OR attachmentPaths <> '') " +
            "ORDER BY createdAt DESC, id DESC LIMIT :limit"
    )
    suspend fun getRecentContextualForConversation(conversationId: String, limit: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId")
    fun observeCountForConversation(conversationId: String): Flow<Int>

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
