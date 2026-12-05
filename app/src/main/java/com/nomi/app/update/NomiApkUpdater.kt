package com.nomi.app.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nomi.app.BuildConfig
import java.io.File
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class UpdateFileProvider : FileProvider()

internal class NomiApkUpdater(private val context: Context) {
    private val cacheDirectory = File(context.cacheDir, "updates")

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.fromParts("package", context.packageName, null),
    )

    fun openInstaller(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    suspend fun download(url: String, version: String): File = withContext(Dispatchers.IO) {
        check(!BuildConfig.DEBUG)
        check(cacheDirectory.isDirectory || cacheDirectory.mkdirs())
        val partial = File.createTempFile("download-", ".apk", cacheDirectory)
        try {
            var location = URI(url)
            repeat(MAX_REDIRECTS + 1) {
                ensureActive()
                val connection = connect(location)
                try {
                    val status = connection.responseCode
                    if (status in REDIRECT_CODES) {
                        val target = connection.getHeaderField("Location") ?: error("Missing redirect")
                        location = location.resolve(target)
                        return@repeat
                    }
                    if (status != HttpsURLConnection.HTTP_OK) throw IOException("Update HTTP $status")
                    val length = connection.contentLengthLong
                    if (length > MAX_APK_SIZE) throw IOException("Update exceeds size limit")
                    connection.inputStream.use { input ->
                        partial.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_APK_SIZE) throw IOException("Update exceeds size limit")
                                output.write(buffer, 0, count)
                            }
                            if (total == 0L || (length >= 0 && total != length)) {
                                throw IOException("Incomplete update")
                            }
                        }
                    }
                    verify(partial, version)
                    ensureActive()
                    val apk = File(cacheDirectory, "Nomi-update.apk")
                    if (!partial.renameTo(apk)) throw IOException("Could not save update")
                    return@withContext apk
                } finally {
                    connection.disconnect()
                }
            }
            throw IOException("Too many redirects")
        } finally {
            partial.delete()
        }
    }

    private fun connect(location: URI): HttpsURLConnection {
        if (location.scheme != "https" || location.host !in ASSET_HOSTS ||
            location.rawUserInfo != null || location.port != -1
        ) {
            throw IOException("Untrusted update host")
        }
        return (location.toURL().openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 20_000
        }
    }

    @Suppress("DEPRECATION")
    private fun verify(apk: File, version: String) {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installed = manager.getPackageInfo(context.packageName, flags)
        val candidate = manager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IOException("Invalid update APK")
        val installedSigners = installed.signers()
        if (candidate.packageName != installed.packageName ||
            candidate.versionNumber() <= installed.versionNumber() ||
            ReleaseVersion.parse(candidate.versionName) != ReleaseVersion.parse(version) ||
            installedSigners.isEmpty() || candidate.signers() != installedSigners
        ) {
            throw IOException("Update APK does not match the installed app and release")
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        signingInfo?.apkContentsSigners.orEmpty().toSet()
    } else {
        signatures.orEmpty().toSet()
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.versionNumber(): Long = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        versionCode.toLong()
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val MAX_APK_SIZE = 150L * 1024 * 1024
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        val ASSET_HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }
}
