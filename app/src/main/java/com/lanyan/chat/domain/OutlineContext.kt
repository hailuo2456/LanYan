package com.lanyan.chat.domain

/** 长会话大纲在系统提示词里最多保留的字符数，避免把整份大纲和转录再次塞进每次请求。 */
const val MAX_OUTLINE_CONTEXT_CHARS = 6_000

/**
 * 长会话的「按需参考」大纲上下文。
 *
 * 以前会把大纲 + 20,000 字原文转录节选一起注入每轮请求，长会话很容易把模型上下文撑爆。
 * 现在只注入精简的大纲索引和明确的使用规则；需要看完整细节时由用户打开会话大纲。
 *
 * 措辞上要明确「这是较早对话的权威记录」：早期版本写的是「不是每轮都必须参考」，
 * 模型因此几乎不读大纲，用户反馈长对话「刚说过的事就忘」。
 */
fun buildOutlineContextPrompt(outline: String): String = buildString {
    append("【本会话较早内容的完整记录（权威）】\n")
    val trimmed = outline.trim()
    append(
        if (trimmed.length > MAX_OUTLINE_CONTEXT_CHARS) {
            trimmed.take(MAX_OUTLINE_CONTEXT_CHARS) + "\n…（大纲较长，已截取；完整内容可在「会话大纲」中查看）"
        } else {
            trimmed
        },
    )
    append(
        "\n\n使用规则：\n" +
            "1. 上面是本次对话较早部分的记录，用户此前的目标、约束、结论、待办和关键事实都在里面；\n" +
            "2. 只要用户的问题涉及之前的讨论（提到「刚才/之前/上次」、某个已定的方案、代码、数据或约定），" +
            "必须先在这份记录里定位对应条目，再据此回答，不要说「我不知道之前的内容」；\n" +
            "3. 普通闲聊或与历史无关的问题不必逐条复述记录；\n" +
            "4. 记录里确实没有的细节不要编造，可以提示用户打开「会话大纲 → 原文转录」查看原文。",
    )
}
