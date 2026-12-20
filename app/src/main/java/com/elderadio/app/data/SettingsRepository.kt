package com.elderadio.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.elderadio.app.BuildConfig
import com.elderadio.app.sync.PodcastSyncEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class PodcastFeedConfig(
    val id: String,
    val feedUrl: String,
    val customTitle: String = "",
    val maxEpisodes: Int = 5
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "elderadio_settings")

data class CaregiverSettings(
    val driveFolderId: String = BuildConfig.DEFAULT_DRIVE_FOLDER_ID,
    val driveApiKey: String = BuildConfig.DEFAULT_DRIVE_API_KEY,
    val githubRepo: String = BuildConfig.DEFAULT_GITHUB_REPO,
    val githubToken: String = "",
    val controlCentreUrl: String = BuildConfig.DEFAULT_CONTROL_CENTRE_URL,
    val releaseChannel: String = CHANNEL_PUBLIC,
    val privateTesterCode: String = "",
    val deviceId: String = "",
    val remoteProfileId: String = "",
    val remoteSyncCode: String = "",
    val remoteProfileName: String = "",
    val lastRemoteConfigVersion: Int = 0,
    val dailySyncHour: Int = com.elderadio.app.sync.DailySyncSchedule.DEFAULT_SYNC_HOUR,
    val dailySyncMinute: Int = com.elderadio.app.sync.DailySyncSchedule.DEFAULT_SYNC_MINUTE,
    val sleepTimerEnabled: Boolean = true,
    /** Minutes from midnight (0..1439). Default 20:00 (8:00 PM) = 1200. */
    val sleepWindowStartMinutes: Int = 20 * 60,
    /** Minutes from midnight (0..1439). Default 06:00 (6:00 AM) = 360. */
    val sleepWindowEndMinutes: Int = 6 * 60,
    val sleepDurationMinutes: Int = 10,
    val wifiOnlySync: Boolean = true,
    val deleteRemovedBooks: Boolean = true,
    val lastSyncTimestampMs: Long = 0L,
    val lastSyncSummary: String = "Not synced yet",
    val pendingUpdateVersionName: String = "",
    val pendingUpdateVersionCode: Int = 0,
    val pendingUpdateApkPath: String = "",
    val pendingUpdateReleaseNotes: String = "",
    val lastIndexedParserVersion: Int = 0,
    val podcastFeeds: List<PodcastFeedConfig> = emptyList()
) {
    val isDriveConfigured: Boolean
        get() = driveFolderId.isNotBlank() && driveApiKey.isNotBlank()

    val isPrivateTester: Boolean
        get() = releaseChannel == CHANNEL_PRIVATE && privateTesterCode.isNotBlank()

    val isRemoteCaregiverLinked: Boolean
        get() = controlCentreUrl.isNotBlank() && remoteProfileId.isNotBlank() && remoteSyncCode.isNotBlank()

    val hasPendingUpdate: Boolean
        get() = pendingUpdateVersionCode > BuildConfig.VERSION_CODE &&
            pendingUpdateApkPath.isNotBlank()

    companion object {
        const val CHANNEL_PUBLIC = "public"
        const val CHANNEL_PRIVATE = "private"
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DRIVE_FOLDER_ID = stringPreferencesKey("drive_folder_id")
        val DRIVE_API_KEY = stringPreferencesKey("drive_api_key")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
        val CONTROL_CENTRE_URL = stringPreferencesKey("control_centre_url")
        val RELEASE_CHANNEL = stringPreferencesKey("release_channel")
        val PRIVATE_TESTER_CODE = stringPreferencesKey("private_tester_code")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val REMOTE_PROFILE_ID = stringPreferencesKey("remote_profile_id")
        val REMOTE_SYNC_CODE = stringPreferencesKey("remote_sync_code")
        val REMOTE_PROFILE_NAME = stringPreferencesKey("remote_profile_name")
        val LAST_REMOTE_CONFIG_VERSION = intPreferencesKey("last_remote_config_version")
        val DAILY_SYNC_HOUR = intPreferencesKey("daily_sync_hour")
        val DAILY_SYNC_MINUTE = intPreferencesKey("daily_sync_minute")
        val SLEEP_TIMER_ENABLED = booleanPreferencesKey("sleep_timer_enabled")
        val SLEEP_WINDOW_START_MINUTES = intPreferencesKey("sleep_window_start_minutes")
        val SLEEP_WINDOW_END_MINUTES = intPreferencesKey("sleep_window_end_minutes")
        val SLEEP_DURATION_MINUTES = intPreferencesKey("sleep_duration_minutes")
        val WIFI_ONLY_SYNC = booleanPreferencesKey("wifi_only_sync")
        val DELETE_REMOVED_BOOKS = booleanPreferencesKey("delete_removed_books")
        val LAST_SYNC_TIMESTAMP_MS = longPreferencesKey("last_sync_timestamp_ms")
        val LAST_SYNC_SUMMARY = stringPreferencesKey("last_sync_summary")
        val PENDING_UPDATE_VERSION_NAME = stringPreferencesKey("pending_update_version_name")
        val PENDING_UPDATE_VERSION_CODE = intPreferencesKey("pending_update_version_code")
        val PENDING_UPDATE_APK_PATH = stringPreferencesKey("pending_update_apk_path")
        val PENDING_UPDATE_RELEASE_NOTES = stringPreferencesKey("pending_update_release_notes")
        val LAST_INDEXED_PARSER_VERSION = intPreferencesKey("last_indexed_parser_version")
        val PODCAST_FEEDS_JSON = stringPreferencesKey("podcast_feeds_json")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settingsFlow: Flow<CaregiverSettings> = context.dataStore.data.map { prefs ->
        CaregiverSettings(
            driveFolderId = prefs[Keys.DRIVE_FOLDER_ID] ?: BuildConfig.DEFAULT_DRIVE_FOLDER_ID,
            driveApiKey = prefs[Keys.DRIVE_API_KEY] ?: BuildConfig.DEFAULT_DRIVE_API_KEY,
            githubRepo = prefs[Keys.GITHUB_REPO] ?: BuildConfig.DEFAULT_GITHUB_REPO,
            githubToken = prefs[Keys.GITHUB_TOKEN] ?: "",
            controlCentreUrl = prefs[Keys.CONTROL_CENTRE_URL] ?: BuildConfig.DEFAULT_CONTROL_CENTRE_URL,
            releaseChannel = prefs[Keys.RELEASE_CHANNEL] ?: CaregiverSettings.CHANNEL_PUBLIC,
            privateTesterCode = prefs[Keys.PRIVATE_TESTER_CODE] ?: "",
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            remoteProfileId = prefs[Keys.REMOTE_PROFILE_ID] ?: "",
            remoteSyncCode = prefs[Keys.REMOTE_SYNC_CODE] ?: "",
            remoteProfileName = prefs[Keys.REMOTE_PROFILE_NAME] ?: "",
            lastRemoteConfigVersion = prefs[Keys.LAST_REMOTE_CONFIG_VERSION] ?: 0,
            dailySyncHour = prefs[Keys.DAILY_SYNC_HOUR] ?: com.elderadio.app.sync.DailySyncSchedule.DEFAULT_SYNC_HOUR,
            dailySyncMinute = prefs[Keys.DAILY_SYNC_MINUTE] ?: com.elderadio.app.sync.DailySyncSchedule.DEFAULT_SYNC_MINUTE,
            sleepTimerEnabled = prefs[Keys.SLEEP_TIMER_ENABLED] ?: true,
            sleepWindowStartMinutes = prefs[Keys.SLEEP_WINDOW_START_MINUTES] ?: (20 * 60),
            sleepWindowEndMinutes = prefs[Keys.SLEEP_WINDOW_END_MINUTES] ?: (6 * 60),
            sleepDurationMinutes = prefs[Keys.SLEEP_DURATION_MINUTES] ?: 10,
            wifiOnlySync = prefs[Keys.WIFI_ONLY_SYNC] ?: true,
            deleteRemovedBooks = prefs[Keys.DELETE_REMOVED_BOOKS] ?: true,
            lastSyncTimestampMs = prefs[Keys.LAST_SYNC_TIMESTAMP_MS] ?: 0L,
            lastSyncSummary = prefs[Keys.LAST_SYNC_SUMMARY] ?: "Not synced yet",
            pendingUpdateVersionName = prefs[Keys.PENDING_UPDATE_VERSION_NAME] ?: "",
            pendingUpdateVersionCode = prefs[Keys.PENDING_UPDATE_VERSION_CODE] ?: 0,
            pendingUpdateApkPath = prefs[Keys.PENDING_UPDATE_APK_PATH] ?: "",
            pendingUpdateReleaseNotes = prefs[Keys.PENDING_UPDATE_RELEASE_NOTES] ?: "",
            lastIndexedParserVersion = prefs[Keys.LAST_INDEXED_PARSER_VERSION] ?: 0,
            podcastFeeds = parsePodcastFeeds(prefs[Keys.PODCAST_FEEDS_JSON])
        )
    }

    suspend fun getSettings(): CaregiverSettings = settingsFlow.first()

    suspend fun getOrCreateDeviceId(): String {
        val current = getSettings().deviceId
        if (current.isNotBlank()) return current
        val generated = UUID.randomUUID().toString()
        context.dataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = generated
        }
        return generated
    }

    suspend fun updateDriveConfig(folderId: String, apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DRIVE_FOLDER_ID] = extractFolderId(folderId)
            prefs[Keys.DRIVE_API_KEY] = apiKey.trim()
        }
    }

    suspend fun updateGitHubConfig(repo: String, token: String, controlCentreUrl: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GITHUB_REPO] = repo.trim().removePrefix("https://github.com/").removeSuffix(".git").trim('/')
            prefs[Keys.GITHUB_TOKEN] = token.trim()
            prefs[Keys.CONTROL_CENTRE_URL] = normalizeControlCentreUrl(controlCentreUrl)
        }
    }

    suspend fun linkPrivateTester(controlCentreUrl: String, testerCode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CONTROL_CENTRE_URL] = normalizeControlCentreUrl(controlCentreUrl)
            prefs[Keys.PRIVATE_TESTER_CODE] = testerCode.trim()
            prefs[Keys.RELEASE_CHANNEL] = CaregiverSettings.CHANNEL_PRIVATE
        }
    }

    suspend fun unlinkPrivateTester() {
        context.dataStore.edit { prefs ->
            prefs[Keys.RELEASE_CHANNEL] = CaregiverSettings.CHANNEL_PUBLIC
            prefs.remove(Keys.PRIVATE_TESTER_CODE)
            prefs.remove(Keys.PENDING_UPDATE_VERSION_NAME)
            prefs.remove(Keys.PENDING_UPDATE_VERSION_CODE)
            prefs.remove(Keys.PENDING_UPDATE_APK_PATH)
            prefs.remove(Keys.PENDING_UPDATE_RELEASE_NOTES)
        }
    }

    suspend fun updateSleepTimerConfig(
        enabled: Boolean,
        startMinutes: Int,
        endMinutes: Int,
        durationMinutes: Int
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SLEEP_TIMER_ENABLED] = enabled
            prefs[Keys.SLEEP_WINDOW_START_MINUTES] = startMinutes.coerceIn(0, 24 * 60 - 1)
            prefs[Keys.SLEEP_WINDOW_END_MINUTES] = endMinutes.coerceIn(0, 24 * 60 - 1)
            prefs[Keys.SLEEP_DURATION_MINUTES] = durationMinutes.coerceIn(1, 180)
        }
    }

    suspend fun updateSyncPreferences(wifiOnly: Boolean, deleteRemovedBooks: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY_SYNC] = wifiOnly
            prefs[Keys.DELETE_REMOVED_BOOKS] = deleteRemovedBooks
        }
    }

    suspend fun updateDailySyncTime(hour: Int, minute: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DAILY_SYNC_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.DAILY_SYNC_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun linkRemoteProfile(
        controlCentreUrl: String,
        profileId: String,
        syncCode: String,
        displayName: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CONTROL_CENTRE_URL] = normalizeControlCentreUrl(controlCentreUrl)
            prefs[Keys.REMOTE_PROFILE_ID] = profileId.trim().lowercase()
            prefs[Keys.REMOTE_SYNC_CODE] = syncCode.trim()
            prefs[Keys.REMOTE_PROFILE_NAME] = displayName.trim()
        }
    }

    suspend fun unlinkRemoteProfile() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.REMOTE_PROFILE_ID)
            prefs.remove(Keys.REMOTE_SYNC_CODE)
            prefs.remove(Keys.REMOTE_PROFILE_NAME)
            prefs.remove(Keys.LAST_REMOTE_CONFIG_VERSION)
        }
    }

    suspend fun applyRemoteCaregiverConfig(
        displayName: String,
        configVersion: Int,
        driveFolderId: String,
        driveApiKey: String,
        wifiOnlySync: Boolean,
        deleteRemovedBooks: Boolean,
        dailySyncHour: Int,
        dailySyncMinute: Int,
        sleepTimerEnabled: Boolean,
        sleepWindowStartMinutes: Int,
        sleepWindowEndMinutes: Int,
        sleepDurationMinutes: Int,
        podcastFeeds: List<PodcastFeedConfig>
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.REMOTE_PROFILE_NAME] = displayName.trim()
            prefs[Keys.LAST_REMOTE_CONFIG_VERSION] = configVersion
            // Only overwrite Drive credentials if configured remotely (so blank remote fields don't wipe local setup)
            if (driveFolderId.isNotBlank()) {
                prefs[Keys.DRIVE_FOLDER_ID] = extractFolderId(driveFolderId)
            }
            if (driveApiKey.isNotBlank()) {
                prefs[Keys.DRIVE_API_KEY] = driveApiKey.trim()
            }
            prefs[Keys.WIFI_ONLY_SYNC] = wifiOnlySync
            prefs[Keys.DELETE_REMOVED_BOOKS] = deleteRemovedBooks
            prefs[Keys.DAILY_SYNC_HOUR] = dailySyncHour.coerceIn(0, 23)
            prefs[Keys.DAILY_SYNC_MINUTE] = dailySyncMinute.coerceIn(0, 59)
            prefs[Keys.SLEEP_TIMER_ENABLED] = sleepTimerEnabled
            prefs[Keys.SLEEP_WINDOW_START_MINUTES] = sleepWindowStartMinutes.coerceIn(0, 1439)
            prefs[Keys.SLEEP_WINDOW_END_MINUTES] = sleepWindowEndMinutes.coerceIn(0, 1439)
            prefs[Keys.SLEEP_DURATION_MINUTES] = sleepDurationMinutes.coerceIn(1, 180)
            prefs[Keys.PODCAST_FEEDS_JSON] = json.encodeToString(podcastFeeds)
        }
    }

    suspend fun recordSyncResult(timestampMs: Long, summary: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIMESTAMP_MS] = timestampMs
            prefs[Keys.LAST_SYNC_SUMMARY] = summary
        }
    }

    suspend fun savePendingUpdate(
        versionName: String,
        versionCode: Int,
        apkPath: String,
        releaseNotes: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PENDING_UPDATE_VERSION_NAME] = versionName
            prefs[Keys.PENDING_UPDATE_VERSION_CODE] = versionCode
            prefs[Keys.PENDING_UPDATE_APK_PATH] = apkPath
            prefs[Keys.PENDING_UPDATE_RELEASE_NOTES] = releaseNotes
        }
    }

    suspend fun clearPendingUpdate() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_UPDATE_VERSION_NAME)
            prefs.remove(Keys.PENDING_UPDATE_VERSION_CODE)
            prefs.remove(Keys.PENDING_UPDATE_APK_PATH)
            prefs.remove(Keys.PENDING_UPDATE_RELEASE_NOTES)
        }
    }

    suspend fun setLastIndexedParserVersion(version: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_INDEXED_PARSER_VERSION] = version
        }
    }

    suspend fun addPodcastFeed(feedUrl: String, customTitle: String = "", maxEpisodes: Int = 5) {
        val normalizedUrl = normalizeFeedUrl(feedUrl)
        if (normalizedUrl.isBlank()) return
        val id = PodcastSyncEngine.feedIdForUrl(normalizedUrl)
        context.dataStore.edit { prefs ->
            val current = parsePodcastFeeds(prefs[Keys.PODCAST_FEEDS_JSON])
            val updated = current.filterNot { it.id == id } + PodcastFeedConfig(
                id = id,
                feedUrl = normalizedUrl,
                customTitle = customTitle.trim(),
                maxEpisodes = maxEpisodes.coerceIn(1, 20)
            )
            prefs[Keys.PODCAST_FEEDS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removePodcastFeed(feedId: String) {
        context.dataStore.edit { prefs ->
            val current = parsePodcastFeeds(prefs[Keys.PODCAST_FEEDS_JSON])
            val updated = current.filterNot { it.id == feedId }
            prefs[Keys.PODCAST_FEEDS_JSON] = json.encodeToString(updated)
        }
    }

    private fun parsePodcastFeeds(raw: String?): List<PodcastFeedConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<PodcastFeedConfig>>(raw) }.getOrDefault(emptyList())
    }

    companion object {
        const val CURRENT_CHAPTER_PARSER_VERSION = 3

        fun normalizeFeedUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }

        fun extractFolderId(input: String): String {
            val trimmed = input.trim()
            val foldersMatch = Regex("""/folders/([a-zA-Z0-9_-]+)""").find(trimmed)
            if (foldersMatch != null) return foldersMatch.groupValues[1]
            val idParamMatch = Regex("""[?&]id=([a-zA-Z0-9_-]+)""").find(trimmed)
            if (idParamMatch != null) return idParamMatch.groupValues[1]
            return trimmed
        }

        fun normalizeControlCentreUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }
    }
}
