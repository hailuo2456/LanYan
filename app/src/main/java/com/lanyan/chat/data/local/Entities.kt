package com.lanyan.chat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MemoryCategory
import com.lanyan.chat.data.model.MessageRole
import java.util.UUID

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val summary: String = "",
    val summarizedMessageCount: Int = 0,
    /** 会话过长时生成的原文转录（完整对话文本），供用户查阅细节。 */
    @ColumnInfo(defaultValue = "''") val transcript: String = "",
    /** 注入系统提示词的上下文提示词（大纲 + 原文转录的说明）。 */
    @ColumnInfo(defaultValue = "''") val outlinePrompt: String = "",
    /**
     * 历史提示词是否由用户手动改过。
     *
     * 自动生成时 MemoryEngine 会从 summary 重新拼注入文本，outlinePrompt 只当
     * 「走不走大纲模式」的开关 —— 用户在对话设置里改它是不生效的。
     * 一旦用户亲手改过，就必须原样注入他写的内容。
     * 自动重新生成大纲时这个标记会被清掉，用户改的内容随之被覆盖。
     */
    @ColumnInfo(defaultValue = "0") val outlinePromptCustom: Boolean = false,
    @ColumnInfo(defaultValue = "0") val autoTitled: Boolean = false,
    val aiAvatarPath: String? = null,
    val userAvatarPath: String? = null,
    val systemPrompt: String? = null,
    @ColumnInfo(defaultValue = "0") val isGroup: Boolean = false,
    @ColumnInfo(defaultValue = "''") val memberIds: String = "",
    val modelProfileId: String? = null,
    /**
     * 会话级思考强度。
     *
     * null 表示沿用模型配置的默认；其余存 [com.lanyan.chat.data.model.ReasoningEffort] 的枚举名。
     * 对话开始之后也能改，改完下一轮就生效。
     */
    val reasoningEffort: String? = null,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("conversationId"),
        Index(value = ["conversationId", "createdAt"]),
        // 关键集分页（ORDER BY createdAt DESC, id DESC + 游标条件）需要这个复合索引，
        // 否则长会话翻页会退化成全表扫描。
        Index(value = ["conversationId", "createdAt", "id"]),
    ],
)
data class MessageEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val status: DeliveryStatus = DeliveryStatus.COMPLETE,
    val errorText: String? = null,
    val usedMemoryIds: String = "",
    val usedSummary: Boolean = false,
    @ColumnInfo(defaultValue = "''") val imagePaths: String = "",
    /** 附件本地路径，换行分隔；文本类附件的内容在发送时注入 prompt。 */
    @ColumnInfo(defaultValue = "''") val attachmentPaths: String = "",
    /** 推理模型的思考过程（reasoning_content），仅用于展示，不进入上下文。 */
    @ColumnInfo(defaultValue = "''") val reasoning: String = "",
    /** 思考耗时（毫秒）。0 表示没有思考或未记录。 */
    @ColumnInfo(defaultValue = "0") val reasoningMillis: Long = 0,
    /** 本轮请求的输入 token 数。0 表示服务端没返回用量。 */
    @ColumnInfo(defaultValue = "0") val promptTokens: Int = 0,
    /** 本轮请求的输出 token 数。 */
    @ColumnInfo(defaultValue = "0") val completionTokens: Int = 0,
    /** 输入里命中硬盘缓存的 token 数（DeepSeek 缓存命中价约为未命中价的 1/50）。 */
    @ColumnInfo(defaultValue = "0") val cacheHitTokens: Int = 0,
    val senderConversationId: String? = null,
    val senderName: String? = null,
)

/**
 * 超长消息正文的临时溢出存储。
 *
 * 数据库 v9→v10 迁移时，把内容超过 [LongMessageText.MAX_INLINE_CHARS] 的消息正文
 * 挪到这里，messages.content 只保留短预览，避免 CursorWindow 读取崩溃。
 * 启动后由后台任务把它转成附件文件，再从这里删除。
 */
@Entity(tableName = "message_overflow")
data class MessageOverflowEntity(
    @PrimaryKey val messageId: String,
    val content: String,
)

@Entity(
    tableName = "memories",
    indices = [Index("updatedAt"), Index("sourceConversationId")],
)
data class MemoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val category: MemoryCategory,
    val content: String,
    val importance: Int = 3,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long? = null,
    val useCount: Int = 0,
    val sourceConversationId: String? = null,
    val enabled: Boolean = true,
)
