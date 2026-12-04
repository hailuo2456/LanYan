package com.lanyan.chat.data.archive

import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * ZIP 归档读写。
 *
 * 导入侧不信任归档内容：ZIP 可以带 `../../` 之类的路径穿越条目，
 * 也可能是压缩炸弹，所以这里强制校验条目名、跳过目录、限制总量。
 */
object ArchivePackage {

    const val ENTRY_MANIFEST = "manifest.json"
    const val ENTRY_CONVERSATION = "conversation.json"
    /** 归档内文件统一放这个前缀下，导入时只接受该前缀。 */
    const val FILE_PREFIX = "files/"
    private const val MAX_ENTRY_BYTES = 64L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 256L * 1024L * 1024L
    private const val MAX_ENTRIES = 2000

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun write(
        destination: File,
        manifest: ArchiveManifest,
        conversation: ArchiveConversation,
        files: List<ArchiveFileRef>,
    ) {
        destination.parentFile?.mkdirs()
        ZipOutputStream(destination.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY_MANIFEST))
            zip.write(json.encodeToString(ArchiveManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(ENTRY_CONVERSATION))
            zip.write(json.encodeToString(ArchiveConversation.serializer(), conversation).toByteArray())
            zip.closeEntry()

            files.forEach { ref ->
                val source = File(ref.absolutePath)
                if (!source.isFile) return@forEach
                zip.putNextEntry(ZipEntry(ref.archiveEntry))
                source.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** 解包结果：解压到临时目录后的各个入口路径。 */
    data class Unpacked(
        val manifest: ArchiveManifest?,
        val conversation: ArchiveConversation,
        val files: Map<String, File>,
    )

    /**
     * 把归档解到 [targetDir]。
     *
     * 只接受 manifest / conversation / files 前缀下的条目；
     * 单个条目与总量都有上限，超过直接失败，避免压缩炸弹把手机撑爆。
     */
    fun unpack(archive: File, targetDir: File): Unpacked {
        targetDir.mkdirs()
        var manifest: ArchiveManifest? = null
        var conversation: ArchiveConversation? = null
        val files = mutableMapOf<String, File>()
        var totalBytes = 0L
        var entryCount = 0

        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "归档条目过多，已中止" }
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val name = entry.name.replace('\\', '/')
                when {
                    name == ENTRY_MANIFEST || name == ENTRY_CONVERSATION -> {
                        val text = readCapped(zip, MAX_ENTRY_BYTES).toString(Charsets.UTF_8)
                        totalBytes += text.length
                        require(totalBytes <= MAX_TOTAL_BYTES) { "归档体积异常，已中止" }
                        if (name == ENTRY_MANIFEST) {
                            manifest = runCatching {
                                json.decodeFromString(ArchiveManifest.serializer(), text)
                            }.getOrNull()
                        } else {
                            conversation = runCatching {
                                json.decodeFromString(ArchiveConversation.serializer(), text)
                            }.getOrNull()
                        }
                    }

                    name.startsWith(FILE_PREFIX) -> {
                        val relative = name.removePrefix(FILE_PREFIX)
                        // 关键校验：禁止路径穿越与绝对路径
                        require(relative.isNotBlank()) { "归档条目名非法：$name" }
                        require(!relative.contains("..")) { "归档包含非法路径：$name" }
                        require(!relative.startsWith("/") && !Regex("^[A-Za-z]:").containsMatchIn(relative)) {
                            "归档包含绝对路径：$name"
                        }
                        val file = File(targetDir, relative)
                        val canonicalTarget = targetDir.canonicalFile
                        require(file.canonicalFile.path.startsWith(canonicalTarget.path + File.separator)) {
                            "归档条目越出目标目录：$name"
                        }
                        file.parentFile?.mkdirs()
                        val bytes = readCapped(zip, MAX_ENTRY_BYTES)
                        totalBytes += bytes.size
                        require(totalBytes <= MAX_TOTAL_BYTES) { "归档体积异常，已中止" }
                        file.writeBytes(bytes)
                        files[FILE_PREFIX + relative] = file
                    }

                    else -> Unit // 忽略未知条目
                }
                zip.closeEntry()
            }
        }

        val parsed = conversation ?: error("压缩包里找不到聊天数据，可能不是澜言的导出文件")
        require(manifest == null || manifest.format == ArchiveManifest.FORMAT_NAME) {
            "文件格式不受支持"
        }
        require(manifest == null || manifest.version <= ArchiveManifest.FORMAT_VERSION) {
            "该归档由更新版本的澜言导出（v${manifest?.version}），请先升级应用"
        }
        return Unpacked(manifest, parsed, files)
    }

    private fun readCapped(input: InputStream, limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= limit) { "归档内单个文件过大，已中止" }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
