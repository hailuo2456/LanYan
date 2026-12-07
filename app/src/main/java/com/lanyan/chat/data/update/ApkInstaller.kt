package com.lanyan.chat.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * 安装已下载的 APK。
 *
 * Android 8.0+ 需要「安装未知应用」权限（按应用授权）；
 * 没有权限时引导用户去系统设置开启，回来后重试即可。
 *
 * 项目 minSdk 为 26，所以不需要再判断 Build.VERSION_CODES.O 以下的分支。
 */
class ApkInstaller(private val context: Context) {

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** 跳转到本应用的「安装未知应用」设置页。 */
    fun openInstallPermissionSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /**
     * 拉起系统安装器。
     *
     * 必须用 FileProvider 授权的 content:// URI —— Android 7.0 起直接传
     * file:// 会抛 FileUriExposedException。
     */
    fun install(apk: File): Result<Unit> = runCatching {
        require(apk.isFile) { "安装包不存在" }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }
}
