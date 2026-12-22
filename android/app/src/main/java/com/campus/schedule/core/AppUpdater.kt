package com.campus.schedule.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkUrl: String?,
    val apkSizeBytes: Long,
    val apkSha256: String? = null,
    val publishedAt: String = "",
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

/**
 * GitHub Releases 自动检查更新与 APK 一键下载安装模块。
 * 仅请求官方 GitHub 公开接口并校验 HTTPS 可信域名、ZIP/APK 文件头与可选 SHA-256 摘要。
 */
object AppUpdater {
    const val REPO_OWNER = "Twoleggedsheep"
    const val REPO_NAME = "gxjtc-campus"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"

    private const val MAX_APK_BYTES = 100L * 1024L * 1024L // 100 MiB 安全上限
    private const val MIN_APK_BYTES = 64L * 1024L          // 64 KiB 最小合法体积

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val conn = openTrustedHttps(
                urlText = LATEST_RELEASE_API,
                accept = "application/vnd.github+json",
                userAgent = "Campus-Android/$currentVersion",
                connectTimeoutMs = 10_000,
                readTimeoutMs = 15_000,
            )
            try {
                val code = conn.responseCode
                if (code == 404) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion, "v$currentVersion")
                }
                if (code == 403 || code == 429) {
                    return@withContext UpdateCheckResult.Failed("GitHub 接口访问受限，请稍后再试或去浏览器查看")
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Failed("检查更新失败（HTTP $code）")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val release = parseLatestReleaseJson(body)
                    ?: return@withContext UpdateCheckResult.UpToDate(currentVersion, "v$currentVersion")
                if (isNewerVersion(release.versionName, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(release)
                } else {
                    UpdateCheckResult.UpToDate(currentVersion, release.tagName)
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            UpdateCheckResult.Failed("无法连接 GitHub，请检查网络后重试")
        }
    }

    internal fun parseLatestReleaseJson(jsonText: String): AppReleaseInfo? {
        val root = JSONObject(jsonText)
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
            return null
        }
        val tag = root.optString("tag_name", "").trim()
        if (tag.isBlank()) return null
        val normalizedVersion = normalizeVersion(tag)
        if (normalizedVersion.isBlank()) return null

        val title = root.optString("name", "").trim().ifBlank { tag }
        val notes = root.optString("body", "").trim()
        val htmlUrl = root.optString("html_url", "").trim()
            .takeIf { isTrustedDownloadUrl(it) } ?: RELEASES_PAGE_URL
        val publishedAt = root.optString("published_at", "").trim()

        val assets = root.optJSONArray("assets")
        var pickedName: String? = null
        var pickedUrl: String? = null
        var pickedSize = 0L
        var pickedSha: String? = null

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val item = assets.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val url = item.optString("browser_download_url", "").trim()
                if (!isTrustedDownloadUrl(url)) continue
                val size = item.optLong("size", 0L)
                val digest = parseSha256Digest(item.optString("digest", ""))
                val isExactCampus = name.equals("Campus.apk", ignoreCase = true)
                if (pickedUrl == null || isExactCampus) {
                    pickedName = name
                    pickedUrl = url
                    pickedSize = size
                    pickedSha = digest
                    if (isExactCampus) break
                }
            }
        }

        val shaFromBody = pickedSha ?: extractSha256FromNotes(notes)
        return AppReleaseInfo(
            tagName = tag,
            versionName = normalizedVersion,
            title = title,
            notes = notes,
            htmlUrl = htmlUrl,
            apkName = pickedName,
            apkUrl = pickedUrl,
            apkSizeBytes = pickedSize,
            apkSha256 = shaFromBody,
            publishedAt = publishedAt,
        )
    }

    internal fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").trim()

    /**
     * 语义化版本比较：仅当 remote 严格大于 current 时返回 true。
     * 支持 3.6.0 > 3.5.0、3.10.0 > 3.9.0；忽略稳定版与同核心号预发布版的误报。
     */
    internal fun isNewerVersion(remoteRaw: String, currentRaw: String): Boolean {
        val remote = parseSemVer(remoteRaw) ?: return false
        val current = parseSemVer(currentRaw) ?: return false
        val maxLen = maxOf(remote.parts.size, current.parts.size)
        for (i in 0 until maxLen) {
            val r = remote.parts.getOrElse(i) { 0 }
            val c = current.parts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        // 核心版本号一致时，只有「当前是预发布版、远端是正式版」才算更新
        return current.preRelease != null && remote.preRelease == null
    }

    private data class SemVer(val parts: List<Int>, val preRelease: String?)

    private fun parseSemVer(raw: String): SemVer? {
        val clean = normalizeVersion(raw).substringBefore('+').trim()
        if (clean.isBlank()) return null
        val dashIdx = clean.indexOf('-')
        val core = if (dashIdx >= 0) clean.substring(0, dashIdx) else clean
        val pre = if (dashIdx >= 0) clean.substring(dashIdx + 1).ifBlank { null } else null
        val segments = core.split('.')
        if (segments.isEmpty()) return null
        val nums = segments.map { it.toIntOrNull() ?: return null }
        return SemVer(nums, pre)
    }

    internal fun isTrustedDownloadUrl(urlText: String): Boolean {
        val uri = runCatching { URI(urlText.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "github.com" ||
            host == "api.github.com" ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    internal fun parseSha256Digest(raw: String): String? {
        val cleaned = raw.trim().removePrefix("sha256:").removePrefix("SHA256:").trim()
        return cleaned.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' } }
            ?.uppercase()
    }

    internal fun extractSha256FromNotes(notes: String): String? {
        val m = Regex("""SHA-?256[：:\s`]*([0-9a-fA-F]{64})""").find(notes) ?: return null
        return m.groupValues[1].uppercase()
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        currentVersion: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val apkUrl = release.apkUrl
            ?: return@withContext Result.failure(IllegalStateException("该版本未提供 APK 安装包"))
        if (!isTrustedDownloadUrl(apkUrl)) {
            return@withContext Result.failure(IllegalArgumentException("下载地址不受信任"))
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVer = release.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val finalFile = File(updatesDir, "Campus-$safeVer.apk")
        val partFile = File(updatesDir, "Campus-$safeVer.apk.part")

        // 如果此前已经完整下载过并校验通过，直接复用，避免重复下载
        if (finalFile.isFile && verifyDownloadedApk(finalFile, release.apkSizeBytes, release.apkSha256)) {
            onProgress(finalFile.length(), finalFile.length())
            return@withContext Result.success(finalFile)
        }

        // 清理旧缓存文件
        updatesDir.listFiles()?.forEach { f ->
            if (f != finalFile) runCatching { f.delete() }
        }

        var conn: HttpURLConnection? = null
        try {
            conn = openTrustedHttps(
                urlText = apkUrl,
                accept = "application/octet-stream",
                userAgent = "Campus-Android/$currentVersion",
                connectTimeoutMs = 15_000,
                readTimeoutMs = 30_000,
            )
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("下载失败（HTTP $code）"))
            }
            val expectedTotal = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            if (expectedTotal > MAX_APK_BYTES) {
                return@withContext Result.failure(IllegalStateException("安装包体积异常，已中止下载"))
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReported = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read < 0) break
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            throw IllegalStateException("安装包体积超出限制")
                        }
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        if (downloaded - lastReported >= 64 * 1024 || downloaded == expectedTotal) {
                            lastReported = downloaded
                            onProgress(downloaded, expectedTotal)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, expectedTotal.takeIf { it > 0L } ?: downloaded)

            if (downloaded < MIN_APK_BYTES) {
                runCatching { partFile.delete() }
                return@withContext Result.failure(IllegalStateException("下载的安装包不完整"))
            }
            if (release.apkSizeBytes > 0L && downloaded != release.apkSizeBytes) {
                runCatching { partFile.delete() }
                return@withContext Result.failure(IllegalStateException("安装包大小校验不通过"))
            }
            if (!hasApkZipHeader(partFile)) {
                runCatching { partFile.delete() }
                return@withContext Result.failure(IllegalStateException("下载内容不是有效的 APK 文件"))
            }
            val expectedSha = release.apkSha256
            if (!expectedSha.isNullOrBlank()) {
                val actualSha = digest.digest().joinToString("") { "%02X".format(it) }
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    runCatching { partFile.delete() }
                    return@withContext Result.failure(IllegalStateException("安装包 SHA-256 校验失败，已自动清理"))
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            Result.success(finalFile)
        } catch (e: CancellationException) {
            runCatching { partFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            Result.failure(IllegalStateException(e.message ?: "下载失败，请尝试用浏览器下载"))
        } finally {
            conn?.disconnect()
        }
    }

    private fun openTrustedHttps(
        urlText: String,
        accept: String,
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): HttpURLConnection {
        var current = urlText
        for (hop in 0 until 6) {
            require(isTrustedDownloadUrl(current)) { "拒绝访问非可信域名" }
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", userAgent)
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                require(!location.isNullOrBlank()) { "重定向地址缺失" }
                current = URL(URL(current), location).toString()
                continue
            }
            return conn
        }
        error("重定向次数过多")
    }

    private fun verifyDownloadedApk(file: File, expectedSize: Long, expectedSha: String?): Boolean {
        if (!file.isFile || file.length() < MIN_APK_BYTES) return false
        if (expectedSize > 0L && file.length() != expectedSize) return false
        if (!hasApkZipHeader(file)) return false
        if (!expectedSha.isNullOrBlank()) {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            val actual = md.digest().joinToString("") { "%02X".format(it) }
            if (!actual.equals(expectedSha, ignoreCase = true)) return false
        }
        return true
    }

    private fun hasApkZipHeader(file: File): Boolean = runCatching {
        val header = ByteArray(4)
        file.inputStream().use { it.read(header) == 4 } &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }.getOrDefault(false)

    fun canRequestPackageInstalls(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)

    fun buildInstallPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format("%.2f MB", mb)
            kb >= 1.0 -> String.format("%.0f KB", kb)
            else -> "$bytes B"
        }
    }
}
