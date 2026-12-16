package com.lanyan.chat.ui.components

/**
 * 把超长文本切成若干块用于 LazyColumn 渲染。
 * 单个 Text 布局几万字符会明显卡顿甚至崩溃，分块后滚动更稳。
 */
internal fun splitForDisplay(text: String, chunkSize: Int = 3000): List<String> {
    if (text.length <= chunkSize) return listOf(text)
    val result = ArrayList<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + chunkSize, text.length)
        if (end < text.length) {
            val newline = text.lastIndexOf('\n', end - 1)
            if (newline > start + chunkSize / 2) end = newline
        }
        result += text.substring(start, end)
        start = end
        if (start < text.length && text[start] == '\n') start++
    }
    return result
}
