package com.lanyan.chat.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

/**
 * 安装已下载的 APK。
 *
 * Android 8.0+ 需要「安装未知应用」权限（按应用授权）；
 * 没有权限时引导用户去系统设置开启，回来后重试即可。
 *
 * 项目 minSdk 为 26，所以不需要再判断 Build.VERSION_CODES.O 以下的分支。
 *
 * 安全校验：拉起系统安装器前先确认包名是本应用、且签名证书与本机已安装版本一致。
 * 这样即使下载源被替换、或应用私有目录里的 APK 被其他进程改写，也不会诱导用户
 * 装上另一个应用；Android 安装器自身对同包名升级的签名检查作为第二道防线。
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
        verifyApk(apk)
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

    private fun verifyApk(apk: File) {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, signatureFlags())
            ?: error("安装包无法解析，可能下载不完整")
        require(archive.packageName == context.packageName) { "安装包不是澜言，已拒绝安装" }
        val installed = runCatching {
            pm.getPackageInfo(context.packageName, signatureFlags())
        }.getOrNull() ?: error("无法读取本机应用签名")
        val wanted = certificateDigests(installed)
        val offered = certificateDigests(archive)
        require(wanted.isEmpty() || offered.any { it in wanted }) {
            "安装包签名与本机版本不一致，已拒绝安装"
        }
    }

    @Suppress("DEPRECATION")
    private fun signatureFlags(): Int {
        val legacy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return legacy
    }

    private fun certificateDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo
            when {
                signing == null -> emptyList()
                signing.hasMultipleSigners() -> signing.apkContentsSigners?.toList().orEmpty()
                else -> signing.signingCertificateHistory?.toList().orEmpty()
            }
        } else {
            @Suppress("DEPRECATION")
            val legacy = info.signatures?.toList().orEmpty()
            legacy
        }
        return signatures.map { signature ->
            Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()),
                Base64.NO_WRAP,
            )
        }.toSet()
    }
}
