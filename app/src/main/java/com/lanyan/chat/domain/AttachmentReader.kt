package com.lanyan.chat.domain

import com.lanyan.chat.data.local.decodeText
import com.lanyan.chat.data.local.looksBinary
import java.io.File

/**
 * 把消息上的附件路径展开成可注入 prompt 的文本。
 *
 * 与 Compose / Android 框架无关（只做文件读写与解码），因此可以直接单测。
 */
class AttachmentReader(
    private val maxCharsPerFile: Int = MAX_CHARS_PER_FILE,
    private val maxTotalChars: Int = MAX_TOTAL_CHARS,
) {
    /**
     * [paths] 是用换行分隔的本地路径。返回空串表示没有可注入的内容。
     *
     * 每个文件都会带上文件名与截断说明，让模型知道内容边界；
     * 超出总预算时按顺序截断，并在结尾说明「还有几个文件未展开」。
     */
    /**
     * [paths] 是用换行分隔的本地路径。
     * [budgetOverride] 用于调用方统一分配总预算（如历史消息共享一个额度）。
     *
     * 每个文件都会带上文件名与截断说明，让模型知道内容边界；
     * 超出总预算时按顺序截断，并在结尾说明「还有几个文件未展开」。
     */
    fun expand(paths: String, budgetOverride: Int? = null): String {
        if (paths.isBlank()) return ""
        val total = budgetOverride ?: maxTotalChars
        // 预算为 0 表示「不展开任何附件」（见 NONE），此时不该产生任何提示文字
        if (total <= 0 || maxCharsPerFile <= 0) return ""
        val files = paths.split('\n').filter { it.isNotBlank() }
        if (files.isEmpty()) return ""
        val builder = StringBuilder()
        var remaining = total
        var skipped = 0

        files.forEach { path ->
            if (remaining <= 0) {
                skipped++
                return@forEach
            }
            val file = File(path)
            if (!file.isFile) {
                skipped++
                return@forEach
            }
            val text = readSafely(file) ?: run {
                skipped++
                return@forEach
            }
            if (text.isBlank()) {
                skipped++
                return@forEach
            }
            val budget = minOf(maxCharsPerFile, remaining)
            val truncated = text.length > budget
            val body = if (truncated) text.take(budget) else text
            builder.append("【附件：").append(file.name)
            if (truncated) {
                builder.append("，已截断为前 ").append(budget).append(" 字符（原 ")
                    .append(text.length).append(" 字符）")
            }
            builder.append("】\n")
            builder.append(body.trim())
            builder.append("\n\n")
            remaining -= body.length
        }

        if (skipped > 0) {
            builder.append("（另有 ").append(skipped).append(" 个附件未能展开）\n")
        }
        return builder.toString().trim()
    }

    private fun readSafely(file: File): String? = runCatching {
        // 归档导入允许单文件到 64MB；附件阅读不能整文件 readBytes()，否则小堆机型会 OOM。
        // 与 AttachmentStorage 的导入上限一致，超过 3MB 的文本文件视为不能展开。
        if (file.length() > MAX_FILE_BYTES) return null
        val bytes = file.readBytes()
        if (looksBinary(bytes)) return null
        decodeText(bytes)
    }.getOrNull()

    companion object {
        /**
         * 单个文件注入上限。
         *
         * 文件读取上限是 3 MB，若这里只有 4 万字符，纯英文文件（约 300 万字符）
         * 会被截掉 97% 以上，等于白读。放宽到 12 万字符：覆盖绝大多数源码、
         * 日志和文档，同时避免单个文件就吃满模型上下文。
         */
        const val MAX_CHARS_PER_FILE = 120_000
        /** 一轮消息里所有附件的总上限。 */
        const val MAX_TOTAL_CHARS = 200_000

        /** 单文件读取上限（字节）。 */
        const val MAX_FILE_BYTES = 3 * 1024 * 1024

        val NONE = AttachmentReader(maxCharsPerFile = 0, maxTotalChars = 0)
    }
}
