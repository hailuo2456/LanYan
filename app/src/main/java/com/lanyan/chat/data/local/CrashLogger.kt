package com.lanyan.chat.data.local

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 记录未捕获异常，方便用户把崩溃堆栈发回来。
 *
 * 日志写到应用私有目录，设置页「关于」里可以查看并复制。
 * 应用被系统因 ANR 或 OOM 杀死时可能不会有这里的记录。
 */
object CrashLogger {
    private const val DIRECTORY = "crash"
    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val dir = File(app.filesDir, DIRECTORY).apply { mkdirs() }
                val version = runCatching {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                }.getOrNull()
                File(dir, FILE_NAME).writeText(
                    buildString {
                        append("时间: ")
                            .append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                            .append('\n')
                        append("版本: ").append(version ?: "unknown").append('\n')
                        append("设备: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                        append(" / Android ").append(Build.VERSION.RELEASE).append('\n')
                        append("线程: ").append(thread.name).append("\n\n")
                        append(Log.getStackTraceString(throwable))
                    },
                    Charsets.UTF_8,
                )
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    fun hasLog(context: Context): Boolean =
        File(File(context.applicationContext.filesDir, DIRECTORY), FILE_NAME).exists()

    fun read(context: Context): String? = runCatching {
        val file = File(File(context.applicationContext.filesDir, DIRECTORY), FILE_NAME)
        if (file.exists()) file.readText(Charsets.UTF_8) else null
    }.getOrNull()

    fun clear(context: Context) {
        runCatching {
            File(File(context.applicationContext.filesDir, DIRECTORY), FILE_NAME).delete()
        }
    }
}
