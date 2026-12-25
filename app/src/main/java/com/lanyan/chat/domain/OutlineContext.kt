package com.lanyan.chat.domain

/** 长会话大纲在系统提示词里最多保留的字符数，避免把整份大纲和转录再次塞进每次请求。 */
const val MAX_OUTLINE_CONTEXT_CHARS = 6_000

/**
 * 长会话的「按需参考」大纲上下文。
 *
 * 以前会把大纲 + 20,000 字原文转录节选一起注入每轮请求，长会话很容易把模型上下文撑爆。
 * 现在只注入精简的大纲索引和明确的使用规则；需要看完整细节时由用户打开会话大纲。
 */
fun buildOutlineContextPrompt(outline: String): String = buildString {
    append("【本会话上下文大纲（按需参考）】\n")
    val trimmed = outline.trim()
    append(
        if (trimmed.length > MAX_OUTLINE_CONTEXT_CHARS) {
            trimmed.take(MAX_OUTLINE_CONTEXT_CHARS) + "\n…（大纲较长，已截取；完整内容可在「会话大纲」中查看）"
        } else {
            trimmed
        },
    )
    append(
        "\n\n使用规则：以上是较早对话的大纲索引，不是每轮都必须逐条参考的正文。" +
            "只有当用户的问题需要回忆较早内容，或最近的对话不足以回答时，才参考它；普通问答不要主动复述大纲。" +
            "大纲找不到的细节不要编造，可以提示用户打开「会话大纲 → 原文转录」查看原文。",
    )
}
