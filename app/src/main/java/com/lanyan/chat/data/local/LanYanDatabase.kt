package com.lanyan.chat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, MessageOverflowEntity::class, MemoryEntity::class],
    version = 14,
    exportSchema = true,
)
abstract class LanYanDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN autoTitled INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN aiAvatarPath TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN systemPrompt TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN imagePaths TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN userAvatarPath TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN isGroup INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN memberIds TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE conversations ADD COLUMN modelProfileId TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN senderConversationId TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN senderName TEXT")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentPaths TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN reasoning TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN reasoningMillis INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN transcript TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE conversations ADD COLUMN outlinePrompt TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 修复 v1.10.0 可能写入的超长转录。
         *
         * 当时 transcript 没有长度上限，长对话的单行文本可能超过 SQLite
         * CursorWindow 的限制；由于会话列表查询是 SELECT *，应用会一启动就闪退。
         * 这里把存量数据裁剪到安全长度，读取超长行的代码路径就不会再触发。
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE conversations SET transcript = '（较早内容已省略）' || substr(transcript, -59980) " +
                        "WHERE length(transcript) > 60000",
                )
                db.execSQL(
                    "UPDATE conversations SET outlinePrompt = substr(outlinePrompt, 1, 25000) " +
                        "WHERE length(outlinePrompt) > 25000",
                )
            }
        }

        /**
         * 把超长的消息正文挪到 message_overflow，messages 里只保留短预览。
         *
         * 单条消息正文超过 20 万字符时，整行可能超过 SQLite CursorWindow 限制，
         * `SELECT * FROM messages` 会直接抛 IllegalStateException（真机崩溃日志已确认）。
         * 真正的附件文件由应用启动后的后台任务从 message_overflow 分块读取并生成。
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `message_overflow` " +
                        "(`messageId` TEXT NOT NULL, `content` TEXT NOT NULL, PRIMARY KEY(`messageId`))",
                )
                db.execSQL(
                    "INSERT INTO message_overflow(messageId, content) SELECT id, content FROM messages " +
                        "WHERE length(content) > ${LongMessageText.MAX_INLINE_CHARS}",
                )
                db.execSQL(
                    "UPDATE messages SET content = substr(content, 1, 500) || '${LongMessageText.NOTE_TRANSFERRING}' " +
                        "WHERE length(content) > ${LongMessageText.MAX_INLINE_CHARS}",
                )
            }
        }

        /**
         * 进一步压小单行体积，并补上关键集分页需要的复合索引。
         *
         * 真机崩溃根因：结果集超出单个 CursorWindow 时 Android 会分多次填充窗口，
         * 两次填充之间若发生写入（流式保存、删除、编辑），行数变化会让 Cursor
         * 仍按旧行数索引而抛 IllegalStateException。v10 只把 >20 万字符的正文挪走，
         * 单行仍可能高达几十万字符，几十条长消息一起查出来就会崩。
         *
         * 这里做三件事：
         * 1. 正文上限从 20 万降到 4 万字符，超出的挪进 message_overflow（启动后转成附件文件，内容不丢）；
         * 2. 思考过程、会话摘要/大纲、注入提示词、数据库里的兜底转录全部截断到安全长度；
         * 3. 建立 (conversationId, createdAt, id) 索引，让分页读取走索引而不是全表扫描。
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_conversationId_createdAt_id` " +
                        "ON `messages` (`conversationId`, `createdAt`, `id`)",
                )
                db.execSQL(
                    "INSERT INTO message_overflow(messageId, content) " +
                        "SELECT id, content FROM messages WHERE length(content) > ${LongMessageText.MAX_INLINE_CHARS} " +
                        "AND id NOT IN (SELECT messageId FROM message_overflow)",
                )
                db.execSQL(
                    "UPDATE messages SET content = substr(content, 1, 500) || '${LongMessageText.NOTE_TRANSFERRING}' " +
                        "WHERE length(content) > ${LongMessageText.MAX_INLINE_CHARS}",
                )
                db.execSQL(
                    "UPDATE messages SET reasoning = substr(reasoning, 1, ${LongMessageText.MAX_REASONING_CHARS}) " +
                        "WHERE length(reasoning) > ${LongMessageText.MAX_REASONING_CHARS}",
                )
                db.execSQL(
                    "UPDATE conversations SET summary = substr(summary, 1, ${LongMessageText.MAX_SUMMARY_CHARS}) " +
                        "WHERE length(summary) > ${LongMessageText.MAX_SUMMARY_CHARS}",
                )
                db.execSQL(
                    "UPDATE conversations SET transcript = substr(transcript, 1, ${LongMessageText.MAX_TRANSCRIPT_DB_CHARS}) " +
                        "WHERE length(transcript) > ${LongMessageText.MAX_TRANSCRIPT_DB_CHARS}",
                )
                db.execSQL(
                    "UPDATE conversations SET outlinePrompt = substr(outlinePrompt, 1, ${LongMessageText.MAX_OUTLINE_PROMPT_CHARS}) " +
                        "WHERE length(outlinePrompt) > ${LongMessageText.MAX_OUTLINE_PROMPT_CHARS}",
                )
            }
        }

        /**
         * 记录每轮请求的 token 用量。
         *
         * DeepSeek 的硬盘缓存命中价与未命中价差约 50 倍，光看「这次花了多少」分不清
         * 是缓存没命中还是请求变长了；把命中/未命中的 token 数存下来才能定位。
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN promptTokens INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN completionTokens INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN cacheHitTokens INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 会话级思考强度。
         *
         * 顶栏可以在「当前对话」上单独改思考强度，不必把整个模型槽的默认值改掉，
         * 也就不会把同模型的其他对话一起改掉。
         */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN reasoningEffort TEXT")
            }
        }

        /**
         * 历史提示词可以由用户手动修改。
         *
         * 以前 outlinePrompt 只是「是否走大纲模式」的开关，注入文本每次都从 summary 重新拼，
         * 用户在对话设置里改了也不生效。加一个标记区分「自动生成」和「用户改过」。
         */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE conversations ADD COLUMN outlinePromptCustom INTEGER NOT NULL DEFAULT 0",
                )
            }
        }
    }
}
