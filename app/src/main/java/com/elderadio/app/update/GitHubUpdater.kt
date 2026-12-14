package com.elderadio.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.elderadio.app.BuildConfig
import com.elderadio.app.data.SettingsRepository
import com.elderadio.app.sync.GoogleDriveClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAsset> = emptyList()
)

@Serializable
data class GitHubReleaseAsset(
    val id: Long = 0L,
    val name: String,
    val url: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L
)

data class UpdateCheckResult(
    val updateAvailable: Boolean,
    val latestVersionName: String = "",
    val apkFilePath: String = "",
    val message: String
)

object VersionComparator {
    /**
     * Parses semantic versions like "v1.2.3", "1.2", or "v2.0.1-beta" into (major, minor, patch).
     */
    fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val core = cleaned.substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        if (parts.isEmpty()) return null
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    /**
     * Converts semver into a monotonically increasing integer code: major*10000 + minor*100 + patch.
     */
    fun toVersionCode(raw: String): Int {
        val (maj, min, pat) = parseSemVer(raw) ?: return 0
        return maj * 10_000 + min * 100 + pat
    }

    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseSemVer(remoteVersion) ?: return false
        val current = parseSemVer(currentVersion) ?: return false
        if (remote.first != current.first) return remote.first > current.first
        if (remote.second != current.second) return remote.second > current.second
        return remote.third > current.third
    }
}

class GitHubUpdater(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val okHttpClient: OkHttpClient = GoogleDriveClient.defaultHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun checkAndDownloadUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getSettings()
        val repo = settings.githubRepo.trim()
        if (repo.isBlank() || !repo.contains('/')) {
            return@withContext UpdateCheckResult(false, message = "GitHub repository not configured.")
        }

        try {
            val releaseReqBuilder = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
            if (settings.githubToken.isNotBlank()) {
                releaseReqBuilder.header("Authorization", "Bearer ${settings.githubToken}")
            }

            val release = okHttpClient.newCall(releaseReqBuilder.build()).execute().use { response ->
                if (response.code == 404) {
                    return@withContext UpdateCheckResult(false, message = "No releases published yet on $repo.")
                }
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult(
                        false,
                        message = "GitHub update check failed (HTTP ${response.code})."
                    )
                }
                val body = response.body?.string().orEmpty()
                json.decodeFromString<GitHubRelease>(body)
            }

            if (release.draft || release.prerelease) {
                return@withContext UpdateCheckResult(false, message = "Latest release is a draft/prerelease.")
            }

            val remoteVersionName = release.tagName.removePrefix("v").removePrefix("V")
            if (!VersionComparator.isNewer(remoteVersionName, BuildConfig.VERSION_NAME)) {
                settingsRepository.clearPendingUpdate()
                return@withContext UpdateCheckResult(
                    updateAvailable = false,
                    latestVersionName = remoteVersionName,
                    message = "App is up to date (v${BuildConfig.VERSION_NAME})."
                )
            }

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.name.contains("release", ignoreCase = true)
            } ?: release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true)
            } ?: return@withContext UpdateCheckResult(
                updateAvailable = false,
                latestVersionName = remoteVersionName,
                message = "New release v$remoteVersionName found, but no .apk file is attached."
            )

            val safeApkName = "EldeRadio-$remoteVersionName.apk"
            val targetApk = File(updatesDir, safeApkName)
            if (!targetApk.exists() || (apkAsset.size > 0 && targetApk.length() != apkAsset.size)) {
                // Clean old cached APKs
                updatesDir.listFiles()?.forEach { it.delete() }
                downloadAsset(apkAsset, settings.githubToken, targetApk)

                // Optional SHA-256 verification if a .sha256 asset is provided
                val shaAsset = release.assets.firstOrNull {
                    it.name.equals("${apkAsset.name}.sha256", ignoreCase = true) ||
                        it.name.endsWith(".sha256", ignoreCase = true)
                }
                if (shaAsset != null) {
                    val expectedHash = downloadAssetText(shaAsset, settings.githubToken)
                        .trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                    if (expectedHash.length == 64) {
                        val actualHash = sha256(targetApk)
                        if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                            targetApk.delete()
                            return@withContext UpdateCheckResult(
                                false,
                                message = "Update download failed checksum verification."
                            )
                        }
                    }
                }
            }

            val remoteVersionCode = VersionComparator.toVersionCode(remoteVersionName)
                .coerceAtLeast(BuildConfig.VERSION_CODE + 1)

            settingsRepository.savePendingUpdate(
                versionName = remoteVersionName,
                versionCode = remoteVersionCode,
                apkPath = targetApk.absolutePath,
                releaseNotes = release.body.trim()
            )

            UpdateCheckResult(
                updateAvailable = true,
                latestVersionName = remoteVersionName,
                apkFilePath = targetApk.absolutePath,
                message = "Update v$remoteVersionName downloaded and ready to install."
            )
        } catch (e: Exception) {
            UpdateCheckResult(false, message = "Update check error: ${e.message ?: "Unknown error"}")
        }
    }

    private fun downloadAsset(asset: GitHubReleaseAsset, token: String, destination: File) {
        val tempFile = File(destination.parentFile, "${destination.name}.tmp")
        val useApiUrl = token.isNotBlank() && asset.url.isNotBlank()
        val reqBuilder = Request.Builder()
            .url(if (useApiUrl) asset.url else asset.browserDownloadUrl)
            .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
        if (useApiUrl) {
            reqBuilder.header("Authorization", "Bearer $token")
            reqBuilder.header("Accept", "application/octet-stream")
        }

        try {
            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("APK download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw IllegalStateException("Empty APK body")
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
            }
            if (destination.exists()) destination.delete()
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            throw e
        }
    }

    private fun downloadAssetText(asset: GitHubReleaseAsset, token: String): String {
        val useApiUrl = token.isNotBlank() && asset.url.isNotBlank()
        val reqBuilder = Request.Builder()
            .url(if (useApiUrl) asset.url else asset.browserDownloadUrl)
            .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
        if (useApiUrl) {
            reqBuilder.header("Authorization", "Bearer $token")
            reqBuilder.header("Accept", "application/octet-stream")
        }
        return okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) "" else response.body?.string().orEmpty()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

object ApkInstaller {
    fun canRequestPackageInstalls(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun launchInstall(context: Context, apkPath: String): Boolean {
        val file = File(apkPath)
        if (!file.exists()) return false
        if (!canRequestPackageInstalls(context)) {
            openUnknownSourcesSettings(context)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
