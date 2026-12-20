package com.elderadio.app.sync

import android.content.Context
import android.os.Build
import com.elderadio.app.BuildConfig
import com.elderadio.app.data.PodcastFeedConfig
import com.elderadio.app.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class ListenerSyncRequest(
    val profileId: String,
    val syncCode: String,
    val deviceName: String,
    val appVersion: String,
    val bookCount: Int,
    val lastSyncSummary: String
)

@Serializable
private data class ListenerSyncResponse(
    val ok: Boolean = false,
    val profileId: String = "",
    val displayName: String = "",
    val configVersion: Int = 0,
    val driveFolderId: String = "",
    val driveApiKey: String = "",
    val wifiOnlySync: Boolean = true,
    val deleteRemovedBooks: Boolean = true,
    val dailySyncHour: Int = DailySyncSchedule.DEFAULT_SYNC_HOUR,
    val dailySyncMinute: Int = DailySyncSchedule.DEFAULT_SYNC_MINUTE,
    val sleepTimerEnabled: Boolean = true,
    val sleepWindowStartMinutes: Int = 20 * 60,
    val sleepWindowEndMinutes: Int = 6 * 60,
    val sleepDurationMinutes: Int = 10,
    val releaseChannel: String = "public",
    val podcastFeeds: List<PodcastFeedConfig> = emptyList(),
    val error: String? = null
)

data class RemoteProfileSyncResult(
    val success: Boolean,
    val configChanged: Boolean = false,
    val message: String
)

class RemoteCaregiverClient(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val okHttpClient: OkHttpClient = GoogleDriveClient.defaultHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * One-time pairing of a listener phone with a Caregiver Portal profile.
     */
    suspend fun pairWithProfile(
        rawPortalUrl: String,
        rawProfileId: String,
        rawSyncCode: String,
        bookCount: Int
    ): RemoteProfileSyncResult = withContext(Dispatchers.IO) {
        val baseUrl = SettingsRepository.normalizeControlCentreUrl(rawPortalUrl)
        val profileId = rawProfileId.trim().lowercase()
        val syncCode = rawSyncCode.trim()
        if (baseUrl.isBlank()) {
            return@withContext RemoteProfileSyncResult(false, message = "Enter your Vercel Portal URL first.")
        }
        if (profileId.isBlank() || syncCode.length < 16) {
            return@withContext RemoteProfileSyncResult(false, message = "Enter both the Profile ID and Sync Key from the Caregiver Portal.")
        }

        val result = fetchAndApply(baseUrl, profileId, syncCode, bookCount, saveLinkOnSuccess = true)
        result
    }

    /**
     * Pulls the latest caregiver settings & podcast list from the Vercel Caregiver Portal
     * and posts a heartbeat with the phone's current status.
     */
    suspend fun syncLinkedProfile(bookCount: Int): RemoteProfileSyncResult = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getSettings()
        if (!settings.isRemoteCaregiverLinked) {
            return@withContext RemoteProfileSyncResult(false, message = "Not linked to a Caregiver Portal profile.")
        }
        fetchAndApply(
            baseUrl = SettingsRepository.normalizeControlCentreUrl(settings.controlCentreUrl),
            profileId = settings.remoteProfileId,
            syncCode = settings.remoteSyncCode,
            bookCount = bookCount,
            saveLinkOnSuccess = false
        )
    }

    private suspend fun fetchAndApply(
        baseUrl: String,
        profileId: String,
        syncCode: String,
        bookCount: Int,
        saveLinkOnSuccess: Boolean
    ): RemoteProfileSyncResult {
        return try {
            val currentSettings = settingsRepository.getSettings()
            val payload = json.encodeToString(
                ListenerSyncRequest(
                    profileId = profileId,
                    syncCode = syncCode,
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    appVersion = BuildConfig.VERSION_NAME,
                    bookCount = bookCount,
                    lastSyncSummary = currentSettings.lastSyncSummary
                )
            )
            val request = Request.Builder()
                .url("$baseUrl/api/listener/sync")
                .header("User-Agent", "EldeRadio/${BuildConfig.VERSION_NAME}")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<ListenerSyncResponse>(body) }.getOrNull()
                if (!response.isSuccessful || parsed?.ok != true) {
                    val err = parsed?.error ?: "Caregiver Portal returned HTTP ${response.code}."
                    return RemoteProfileSyncResult(false, message = err)
                }

                if (saveLinkOnSuccess) {
                    settingsRepository.linkRemoteProfile(
                        controlCentreUrl = baseUrl,
                        profileId = parsed.profileId.ifBlank { profileId },
                        syncCode = syncCode,
                        displayName = parsed.displayName.ifBlank { profileId }
                    )
                }

                val scheduleChanged = currentSettings.dailySyncHour != parsed.dailySyncHour ||
                    currentSettings.dailySyncMinute != parsed.dailySyncMinute ||
                    currentSettings.wifiOnlySync != parsed.wifiOnlySync
                val configChanged = parsed.configVersion != currentSettings.lastRemoteConfigVersion || saveLinkOnSuccess

                settingsRepository.applyRemoteCaregiverConfig(
                    displayName = parsed.displayName.ifBlank { profileId },
                    configVersion = parsed.configVersion,
                    driveFolderId = parsed.driveFolderId,
                    driveApiKey = parsed.driveApiKey,
                    wifiOnlySync = parsed.wifiOnlySync,
                    deleteRemovedBooks = parsed.deleteRemovedBooks,
                    dailySyncHour = parsed.dailySyncHour,
                    dailySyncMinute = parsed.dailySyncMinute,
                    sleepTimerEnabled = parsed.sleepTimerEnabled,
                    sleepWindowStartMinutes = parsed.sleepWindowStartMinutes,
                    sleepWindowEndMinutes = parsed.sleepWindowEndMinutes,
                    sleepDurationMinutes = parsed.sleepDurationMinutes,
                    podcastFeeds = parsed.podcastFeeds
                )

                if (scheduleChanged || saveLinkOnSuccess) {
                    DailySyncWorker.scheduleDailySync(
                        context = context,
                        wifiOnly = parsed.wifiOnlySync,
                        syncHour = parsed.dailySyncHour,
                        syncMinute = parsed.dailySyncMinute,
                        replaceExisting = true
                    )
                }

                RemoteProfileSyncResult(
                    success = true,
                    configChanged = configChanged,
                    message = "Synced remote settings for \"${parsed.displayName.ifBlank { profileId }}\" (${parsed.podcastFeeds.size} podcast(s))."
                )
            }
        } catch (e: Exception) {
            RemoteProfileSyncResult(false, message = "Could not reach Caregiver Portal: ${e.message ?: "Network error"}")
        }
    }
}
