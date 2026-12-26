package com.lanyan.chat.data.local

/**
 * 单行文本的长度上限。
 *
 * 消息正文、思考过程、会话大纲都直接存在表里；单行过大时 SQLite CursorWindow
 * 无法读取，会导致整个列表查询崩溃（真机日志：Couldn't read row ... from CursorWindow）。
 * 之前正文上限是 20 万字符，一行就能吃掉大半个窗口（窗口约 2MB，中文按 3 字节算），
 * 一旦几十条长消息一起查出来必然崩。现在把上限压到 4 万字符，并把超长正文改成附件文件保存。
 */
object LongMessageText {
    /** 可以直接存进数据库的最大字符数。 */
    const val MAX_INLINE_CHARS = 40_000

    /** 输入/编辑允许的最大字符数，超过直接拒绝，避免界面与内存负担。 */
    const val MAX_INPUT_CHARS = 1_000_000

    /**
     * 思考过程（reasoning）只用于展示，不进入上下文，上限可以更小。
     * 超出部分在写入时截断，避免一行思考文本把 CursorWindow 撑爆。
     */
    const val MAX_REASONING_CHARS = 12_000

    /** 会话摘要/大纲存在 conversations.summary 里的上限。 */
    const val MAX_SUMMARY_CHARS = 8_000

    /** 注入系统提示词的大纲上下文存在 conversations.outlinePrompt 里的上限。 */
    const val MAX_OUTLINE_PROMPT_CHARS = 9_000

    /** 只有转录文件写失败时才退回数据库，这时截断到这个长度。 */
    const val MAX_TRANSCRIPT_DB_CHARS = 4_000

    /** 会话级系统提示词的数据库上限，避免超长提示词撑大会话列表查询。 */
    const val MAX_SYSTEM_PROMPT_CHARS = 20_000

    /** 会话标题长度上限。 */
    const val MAX_TITLE_CHARS = 200

    const val NOTE_TRANSFERRING = "…（内容过长，正在转为附件）"
    const val NOTE_SAVED = "…（内容过长，完整内容已保存为附件）"
    const val NOTE_REASONING_TRUNCATED = "\n…（思考过程过长，仅保留前 12000 字符）"
    const val NOTE_SUMMARY_TRUNCATED = "\n\n> 注：摘要过长，已截断。"

    /** 自动生成的长文本附件文件名前缀，用于编辑时识别并清理旧附件。 */
    const val AUTO_ATTACHMENT_PREFIX = "长文本_自动_"

    /** 生成数据库里保存的短预览。 */
    fun preview(text: String): String = text.take(500).trimEnd() + NOTE_SAVED

    fun isAutoAttachment(path: String): Boolean =
        java.io.File(path).name.startsWith(AUTO_ATTACHMENT_PREFIX)

    /** 截断思考过程，超出时补一句说明。 */
    fun clampReasoning(text: String): String =
        if (text.length <= MAX_REASONING_CHARS) text else text.take(MAX_REASONING_CHARS) + NOTE_REASONING_TRUNCATED

    /** 截断摘要/大纲，超出时补一句说明。 */
    fun clampSummary(text: String): String =
        if (text.length <= MAX_SUMMARY_CHARS) text else text.take(MAX_SUMMARY_CHARS) + NOTE_SUMMARY_TRUNCATED
}
