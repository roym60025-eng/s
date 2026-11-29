package com.example.utils

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class InstalledApkInfo(
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val formattedSize: String,
    val lastUpdateTimeMs: Long,
    val sourcePath: String
)

object AppShareHelper {

    private const val SHARE_DIR_NAME = "shared_apk"

    fun getInstalledApkInfo(context: Context): InstalledApkInfo {
        val pm = context.packageManager
        val pkgName = context.packageName
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkgName, 0)
        }
        val appInfo = pkgInfo.applicationInfo ?: context.applicationInfo
        val sourcePath = appInfo.publicSourceDir ?: appInfo.sourceDir
        val apkFile = File(sourcePath)
        val sizeBytes = if (apkFile.exists()) apkFile.length() else 0L
        val appName = context.getString(R.string.app_name)
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

        return InstalledApkInfo(
            appName = appName,
            versionName = versionName,
            versionCode = versionCode,
            sizeBytes = sizeBytes,
            formattedSize = Formatter.formatShortFileSize(context, sizeBytes),
            lastUpdateTimeMs = pkgInfo.lastUpdateTime,
            sourcePath = sourcePath
        )
    }

    suspend fun exportLatestInstalledApk(context: Context): Result<Pair<File, InstalledApkInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val info = getInstalledApkInfo(context)
                val sourceFile = File(info.sourcePath)
                require(sourceFile.exists() && sourceFile.canRead() && sourceFile.length() > 0L) {
                    "Installed APK file could not be read on this device."
                }

                val exportDir = File(context.cacheDir, SHARE_DIR_NAME).apply {
                    if (!exists()) mkdirs()
                }
                // Always purge old exported APKs so only the latest installed build is shared
                exportDir.listFiles()?.forEach { oldFile ->
                    if (oldFile.isFile) oldFile.delete()
                }

                val cleanName = info.appName
                    .replace(Regex("[^A-Za-z0-9]+"), "_")
                    .trim('_')
                    .ifBlank { "App" }
                val cleanVersion = info.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val destFile = File(exportDir, "${cleanName}_v${cleanVersion}_b${info.versionCode}.apk")

                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                destFile to info
            }
        }

    fun launchApkShareChooser(context: Context, apkFile: File, info: InstalledApkInfo) {
        val authority = "${context.packageName}.fileprovider"
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, apkUri)
            putExtra(Intent.EXTRA_SUBJECT, "${info.appName} v${info.versionName}.apk")
            putExtra(
                Intent.EXTRA_TEXT,
                "Install the latest ${info.appName} (v${info.versionName}, Build ${info.versionCode}) from this APK file."
            )
            clipData = ClipData.newRawUri(apkFile.name, apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(sendIntent, "Share ${info.appName} APK").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }
}
