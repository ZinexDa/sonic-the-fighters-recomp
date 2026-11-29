package com.stfxbla.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class UpdateCheckResult(
    val currentVersion: String,
    val latestVersion: String,
    val updateAvailable: Boolean,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val assetName: String,
    val downloadUrl: String,
    val assetSizeBytes: Long,
    val errorMessage: String? = null,
)

/**
 * GitHub Releases update checker, APK downloader, and FileProvider installer.
 * Supports an optional custom/mock URL override for local pre-release verification.
 */
object UpdateChecker {

    const val GITHUB_REPO = "ZinexDA/sonic-the-fighters-recomp"
    private const val USER_AGENT = "SonicTheFighters-Launcher/1.0"
    private const val CHECK_TIMEOUT_MS = 5000
    private const val DOWNLOAD_TIMEOUT_MS = 30000
    private const val MAX_REDIRECTS = 8

    fun defaultReleasesUrl(): String =
        "https://api.github.com/repos/$GITHUB_REPO/releases/latest"

    fun getCurrentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    }.getOrDefault("1.0")

    fun parseSemver(raw: String): Triple<Int, Int, Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        val parts = cleaned.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun isNewerVersion(latest: String, current: String): Boolean {
        val (lMaj, lMin, lPat) = parseSemver(latest)
        val (cMaj, cMin, cPat) = parseSemver(current)
        if (lMaj != cMaj) return lMaj > cMaj
        if (lMin != cMin) return lMin > cMin
        return lPat > cPat
    }

    suspend fun checkForUpdates(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = getCurrentVersion(context)
        val endpoint = defaultReleasesUrl()

        runCatching {
            val conn = openConnectionFollowingRedirects(
                rawUrl = endpoint,
                timeoutMs = CHECK_TIMEOUT_MS,
                acceptHeader = "application/vnd.github+json",
            )
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext UpdateCheckResult(
                        currentVersion = currentVersion,
                        latestVersion = currentVersion,
                        updateAvailable = false,
                        releaseName = "",
                        releaseNotes = "",
                        htmlUrl = "",
                        assetName = "",
                        downloadUrl = "",
                        assetSizeBytes = 0L,
                        errorMessage = null,
                    )
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult(
                        currentVersion = currentVersion,
                        latestVersion = currentVersion,
                        updateAvailable = false,
                        releaseName = "",
                        releaseNotes = "",
                        htmlUrl = "",
                        assetName = "",
                        downloadUrl = "",
                        assetSizeBytes = 0L,
                        errorMessage = "HTTP $code from update server",
                    )
                }
                val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "").ifBlank { json.optString("name", currentVersion) }
                val latestVersion = tag.trim().removePrefix("v").removePrefix("V")
                val releaseName = json.optString("name", tag)
                val releaseNotes = json.optString("body", "")
                val htmlUrl = json.optString("html_url", "")

                var matchedName = ""
                var matchedUrl = ""
                var matchedSize = 0L
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        val url = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) ||
                            url.contains(".apk", ignoreCase = true)
                        ) {
                            matchedName = name.ifBlank { "SonicTheFighters-update.apk" }
                            matchedUrl = url
                            matchedSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                UpdateCheckResult(
                    currentVersion = currentVersion,
                    latestVersion = latestVersion.ifBlank { currentVersion },
                    updateAvailable = isNewerVersion(latestVersion, currentVersion),
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    htmlUrl = htmlUrl,
                    assetName = matchedName,
                    downloadUrl = matchedUrl,
                    assetSizeBytes = matchedSize,
                )
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            UpdateCheckResult(
                currentVersion = currentVersion,
                latestVersion = currentVersion,
                updateAvailable = false,
                releaseName = "",
                releaseNotes = "",
                htmlUrl = "",
                assetName = "",
                downloadUrl = "",
                assetSizeBytes = 0L,
                errorMessage = err.message ?: "Unable to reach update server",
            )
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        downloadUrl: String,
        fileName: String,
        onProgress: (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "update.apk" }
        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.part")
        if (tempFile.exists()) tempFile.delete()

        val conn = openConnectionFollowingRedirects(
            rawUrl = downloadUrl,
            timeoutMs = DOWNLOAD_TIMEOUT_MS,
            acceptHeader = "application/octet-stream",
        )
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download failed with HTTP $code")
            }
            val totalBytes = conn.contentLengthLong
            var downloaded = 0L
            var lastPercent = -1

            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastPercent) {
                                lastPercent = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (tempFile.length() < 4L) {
                tempFile.delete()
                throw IllegalStateException("Downloaded APK file is empty.")
            }

            val magic = ByteArray(4)
            tempFile.inputStream().use { it.read(magic) }
            val isZipMagic = magic[0] == 0x50.toByte() &&
                magic[1] == 0x4B.toByte() &&
                magic[2] == 0x03.toByte() &&
                magic[3] == 0x04.toByte()
            if (!isZipMagic) {
                tempFile.delete()
                throw IllegalStateException("Downloaded file is not a valid APK/ZIP package.")
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(100)
            targetFile
        } finally {
            conn.disconnect()
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openInstallUnknownAppsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        if (!canRequestPackageInstalls(context)) {
            openInstallUnknownAppsSettings(context)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    private fun openConnectionFollowingRedirects(
        rawUrl: String,
        timeoutMs: Int,
        acceptHeader: String,
    ): HttpURLConnection {
        var currentUrl = rawUrl
        for (hop in 0 until MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", acceptHeader)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect ($code) missing Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many HTTP redirects while contacting update server")
    }
}
