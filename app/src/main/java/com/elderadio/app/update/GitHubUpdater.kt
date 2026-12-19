package com.elderadio.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.elderadio.app.BuildConfig
import com.elderadio.app.data.CaregiverSettings
import com.elderadio.app.data.SettingsRepository
import com.elderadio.app.sync.GoogleDriveClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

@Serializable
private data class ControlCentreUpdateResponse(
    val channel: String = "public",
    val revoked: Boolean = false,
    val tagName: String = "",
    val versionName: String = "",
    val releaseNotes: String = "",
    val apkUrl: String = "",
    val apkName: String = "",
    val apkSize: Long = 0L,
    val sha256Url: String = "",
    val error: String? = null
)

@Serializable
private data class TesterVerifyRequest(
    val code: String,
    val deviceId: String,
    val deviceName: String,
    val appVersion: String
)

@Serializable
private data class TesterVerifyResponse(
    val ok: Boolean = false,
    val channel: String = "",
    val privateVersion: String = "",
    val publicVersion: String = "",
    val error: String? = null
)

data class UpdateCheckResult(
    val updateAvailable: Boolean,
    val latestVersionName: String = "",
    val apkFilePath: String = "",
    val message: String
)

data class TesterLinkResult(
    val success: Boolean,
    val message: String
)

data class ParsedVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    /** 99 for stable releases; 1..98 for prereleases like -beta.1 */
    val prereleaseSlot: Int
) : Comparable<ParsedVersion> {
    val isPrerelease: Boolean get() = prereleaseSlot < 99

    override fun compareTo(other: ParsedVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return prereleaseSlot.compareTo(other.prereleaseSlot)
    }

    fun toVersionCode(): Int = major * 1_000_000 + minor * 10_000 + patch * 100 + prereleaseSlot
}

object VersionComparator {
    /**
     * Parses versions like "v1.2.0", "1.3.0-beta.1", "v2.0.1-rc.2" into a comparable tuple.
     * Stable releases sort higher than prereleases of the same major.minor.patch (e.g. 1.3.0 > 1.3.0-beta.2).
     */
    fun parseVersion(raw: String): ParsedVersion? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isBlank()) return null
        val core = cleaned.substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0

        val slot = if (cleaned.contains('-')) {
            val suffix = cleaned.substringAfter('-').substringBefore('+')
            val num = Regex("(\\d+)$").find(suffix)?.groupValues?.get(1)?.toIntOrNull() ?: 1
            num.coerceIn(1, 98)
        } else {
            99
        }
        return ParsedVersion(major, minor, patch, slot)
    }

    fun toVersionCode(raw: String): Int = parseVersion(raw)?.toVersionCode() ?: 0

    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseVersion(remoteVersion) ?: return false
        val current = parseVersion(currentVersion) ?: return false
        return remote > current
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

    /**
     * Verifies the long unguessable Admin/Tester code with the Vercel Control Centre
     * and links this phone as a Private Tester if valid.
     */
    suspend fun verifyAndLinkPrivateTester(
        rawControlCentreUrl: String,
        rawCode: String
    ): TesterLinkResult = withContext(Dispatchers.IO) {
        val baseUrl = SettingsRepository.normalizeControlCentreUrl(rawControlCentreUrl)
        val code = rawCode.trim()
        if (baseUrl.isBlank()) {
            return@withContext TesterLinkResult(false, "Please enter your Vercel Control Centre URL first.")
        }
        if (code.length < 16) {
            return@withContext TesterLinkResult(false, "Private tester code must be at least 16 characters.")
        }

        try {
            val deviceId = settingsRepository.getOrCreateDeviceId()
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
            val payload = json.encodeToString(
                TesterVerifyRequest(
                    code = code,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    appVersion = BuildConfig.VERSION_NAME
                )
            )
            val request = Request.Builder()
                .url("$baseUrl/api/tester/verify")
                .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<TesterVerifyResponse>(bodyText) }.getOrNull()
                if (!response.isSuccessful || parsed?.ok != true) {
                    val err = parsed?.error ?: "Verification failed (HTTP ${response.code})."
                    return@withContext TesterLinkResult(false, err)
                }

                settingsRepository.linkPrivateTester(baseUrl, code)
                val targetLabel = parsed.privateVersion.ifBlank { "latest private build" }
                TesterLinkResult(
                    success = true,
                    message = "Linked as Private Tester! Active private release: $targetLabel."
                )
            }
        } catch (e: Exception) {
            TesterLinkResult(false, "Could not reach Control Centre: ${e.message ?: "Network error"}")
        }
    }

    suspend fun checkAndDownloadUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getSettings()
        return@withContext if (settings.controlCentreUrl.isNotBlank()) {
            checkViaControlCentre(settings)
        } else {
            checkDirectlyViaGitHub(settings)
        }
    }

    private suspend fun checkViaControlCentre(settings: CaregiverSettings): UpdateCheckResult {
        val baseUrl = SettingsRepository.normalizeControlCentreUrl(settings.controlCentreUrl)
        val channel = if (settings.isPrivateTester) {
            CaregiverSettings.CHANNEL_PRIVATE
        } else {
            CaregiverSettings.CHANNEL_PUBLIC
        }

        return try {
            val deviceId = settingsRepository.getOrCreateDeviceId()
            val reqBuilder = Request.Builder()
                .url("$baseUrl/api/update-check?channel=$channel")
                .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
                .get()
            if (channel == CaregiverSettings.CHANNEL_PRIVATE) {
                reqBuilder.header("X-Tester-Code", settings.privateTesterCode)
                reqBuilder.header("X-Device-Id", deviceId)
            }

            val payload = okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<ControlCentreUpdateResponse>(body) }.getOrNull()
                if (!response.isSuccessful || parsed == null) {
                    return UpdateCheckResult(
                        false,
                        message = parsed?.error ?: "Control Centre check failed (HTTP ${response.code})."
                    )
                }
                parsed
            }

            if (payload.revoked && settings.isPrivateTester) {
                settingsRepository.unlinkPrivateTester()
            }

            val remoteVersionName = payload.versionName.ifBlank {
                payload.tagName.removePrefix("v").removePrefix("V")
            }
            if (remoteVersionName.isBlank() || payload.apkUrl.isBlank()) {
                return UpdateCheckResult(
                    false,
                    message = "No release assigned to the ${payload.channel} channel yet."
                )
            }

            if (!VersionComparator.isNewer(remoteVersionName, BuildConfig.VERSION_NAME)) {
                settingsRepository.clearPendingUpdate()
                return UpdateCheckResult(
                    updateAvailable = false,
                    latestVersionName = remoteVersionName,
                    message = "Up to date on ${payload.channel} channel (v${BuildConfig.VERSION_NAME}; channel has v$remoteVersionName)."
                )
            }

            downloadVerifyAndRecord(
                remoteVersionName = remoteVersionName,
                apkDownloadUrl = payload.apkUrl,
                apkSize = payload.apkSize,
                sha256Url = payload.sha256Url,
                releaseNotes = payload.releaseNotes,
                token = "",
                useApiOctetStream = false,
                channelLabel = payload.channel
            )
        } catch (e: Exception) {
            UpdateCheckResult(false, message = "Control Centre error: ${e.message ?: "Unknown error"}")
        }
    }

    private suspend fun checkDirectlyViaGitHub(settings: CaregiverSettings): UpdateCheckResult {
        val repo = settings.githubRepo.trim()
        if (repo.isBlank() || !repo.contains('/')) {
            return UpdateCheckResult(false, message = "GitHub repository not configured.")
        }

        return try {
            val releaseReqBuilder = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
            if (settings.githubToken.isNotBlank()) {
                releaseReqBuilder.header("Authorization", "Bearer ${settings.githubToken}")
            }

            val release = okHttpClient.newCall(releaseReqBuilder.build()).execute().use { response ->
                if (response.code == 404) {
                    return UpdateCheckResult(false, message = "No releases published yet on $repo.")
                }
                if (!response.isSuccessful) {
                    return UpdateCheckResult(
                        false,
                        message = "GitHub update check failed (HTTP ${response.code})."
                    )
                }
                val body = response.body?.string().orEmpty()
                json.decodeFromString<GitHubRelease>(body)
            }

            if (release.draft || release.prerelease) {
                return UpdateCheckResult(false, message = "Latest release is a draft/prerelease.")
            }

            val remoteVersionName = release.tagName.removePrefix("v").removePrefix("V")
            if (!VersionComparator.isNewer(remoteVersionName, BuildConfig.VERSION_NAME)) {
                settingsRepository.clearPendingUpdate()
                return UpdateCheckResult(
                    updateAvailable = false,
                    latestVersionName = remoteVersionName,
                    message = "App is up to date (v${BuildConfig.VERSION_NAME})."
                )
            }

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.name.contains("release", ignoreCase = true)
            } ?: release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true)
            } ?: return UpdateCheckResult(
                updateAvailable = false,
                latestVersionName = remoteVersionName,
                message = "New release v$remoteVersionName found, but no .apk file is attached."
            )

            val shaAsset = release.assets.firstOrNull {
                it.name.equals("${apkAsset.name}.sha256", ignoreCase = true) ||
                    it.name.endsWith(".sha256", ignoreCase = true)
            }

            val useApi = settings.githubToken.isNotBlank() && apkAsset.url.isNotBlank()
            downloadVerifyAndRecord(
                remoteVersionName = remoteVersionName,
                apkDownloadUrl = if (useApi) apkAsset.url else apkAsset.browserDownloadUrl,
                apkSize = apkAsset.size,
                sha256Url = shaAsset?.let { if (useApi) it.url else it.browserDownloadUrl }.orEmpty(),
                releaseNotes = release.body.trim(),
                token = settings.githubToken,
                useApiOctetStream = useApi,
                channelLabel = "public"
            )
        } catch (e: Exception) {
            UpdateCheckResult(false, message = "Update check error: ${e.message ?: "Unknown error"}")
        }
    }

    private suspend fun downloadVerifyAndRecord(
        remoteVersionName: String,
        apkDownloadUrl: String,
        apkSize: Long,
        sha256Url: String,
        releaseNotes: String,
        token: String,
        useApiOctetStream: Boolean,
        channelLabel: String
    ): UpdateCheckResult {
        val safeApkName = "EldeRadio-$remoteVersionName.apk"
        val targetApk = File(updatesDir, safeApkName)
        if (!targetApk.exists() || (apkSize > 0L && targetApk.length() != apkSize)) {
            updatesDir.listFiles()?.forEach { it.delete() }
            downloadUrlToFile(apkDownloadUrl, token, useApiOctetStream, targetApk)

            if (sha256Url.isNotBlank()) {
                val expectedHash = downloadUrlText(sha256Url, token, useApiOctetStream)
                    .trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                if (expectedHash.length == 64) {
                    val actualHash = sha256(targetApk)
                    if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                        targetApk.delete()
                        return UpdateCheckResult(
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
            releaseNotes = releaseNotes
        )

        return UpdateCheckResult(
            updateAvailable = true,
            latestVersionName = remoteVersionName,
            apkFilePath = targetApk.absolutePath,
            message = "Update v$remoteVersionName ($channelLabel channel) downloaded and ready to install."
        )
    }

    private fun downloadUrlToFile(
        url: String,
        token: String,
        useApiOctetStream: Boolean,
        destination: File
    ) {
        val tempFile = File(destination.parentFile, "${destination.name}.tmp")
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
        if (useApiOctetStream && token.isNotBlank()) {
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

    private fun downloadUrlText(url: String, token: String, useApiOctetStream: Boolean): String {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
        if (useApiOctetStream && token.isNotBlank()) {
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
