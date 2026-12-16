package com.lanyan.chat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, MessageOverflowEntity::class, MemoryEntity::class],
    version = 10,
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
    }
}
