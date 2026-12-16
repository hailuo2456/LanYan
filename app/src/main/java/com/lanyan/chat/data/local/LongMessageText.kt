package com.lanyan.chat.data.local

/**
 * 单条消息正文的长度限制。
 *
 * 消息正文直接存在 messages 表里；单行过大时 SQLite CursorWindow 无法读取，
 * 会导致整个消息列表查询崩溃（真机日志：Couldn't read row ... from CursorWindow）。
 * 因此超过阈值的正文改成文件附件保存，数据库里只留短预览。
 */
object LongMessageText {
    /** 可以直接存进数据库的最大字符数。 */
    const val MAX_INLINE_CHARS = 200_000

    /** 输入/编辑允许的最大字符数，超过直接拒绝，避免界面与内存负担。 */
    const val MAX_INPUT_CHARS = 1_000_000

    const val NOTE_TRANSFERRING = "…（内容过长，正在转为附件）"
    const val NOTE_SAVED = "…（内容过长，完整内容已保存为附件）"

    /** 自动生成的长文本附件文件名前缀，用于编辑时识别并清理旧附件。 */
    const val AUTO_ATTACHMENT_PREFIX = "长文本_自动_"

    /** 生成数据库里保存的短预览。 */
    fun preview(text: String): String = text.take(500).trimEnd() + NOTE_SAVED

    fun isAutoAttachment(path: String): Boolean =
        java.io.File(path).name.startsWith(AUTO_ATTACHMENT_PREFIX)
}
