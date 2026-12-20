package com.elderadio.app

import android.app.Application
import com.elderadio.app.data.AppDatabase
import com.elderadio.app.data.SettingsRepository
import com.elderadio.app.media.AudiobookPlayerController
import com.elderadio.app.sync.BookSyncEngine
import com.elderadio.app.sync.DailySyncWorker
import com.elderadio.app.sync.PodcastSyncEngine
import com.elderadio.app.sync.RemoteCaregiverClient
import com.elderadio.app.update.GitHubUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class EldeRadioApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AppDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var playerController: AudiobookPlayerController
        private set
    lateinit var syncEngine: BookSyncEngine
        private set
    lateinit var podcastSyncEngine: PodcastSyncEngine
        private set
    lateinit var remoteCaregiverClient: RemoteCaregiverClient
        private set
    lateinit var gitHubUpdater: GitHubUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        playerController = AudiobookPlayerController(
            context = this,
            bookDao = database.bookDao(),
            settingsRepository = settingsRepository
        )
        syncEngine = BookSyncEngine(
            context = this,
            bookDao = database.bookDao(),
            settingsRepository = settingsRepository
        )
        podcastSyncEngine = PodcastSyncEngine(
            context = this,
            bookDao = database.bookDao(),
            settingsRepository = settingsRepository
        )
        remoteCaregiverClient = RemoteCaregiverClient(
            context = this,
            settingsRepository = settingsRepository
        )
        gitHubUpdater = GitHubUpdater(
            context = this,
            settingsRepository = settingsRepository
        )

        appScope.launch {
            val settings = settingsRepository.getSettings()
            if (settings.lastIndexedParserVersion < SettingsRepository.CURRENT_CHAPTER_PARSER_VERSION) {
                syncEngine.rescanLocalBooks()
            }
            DailySyncWorker.scheduleDailySync(
                context = this@EldeRadioApplication,
                wifiOnly = settings.wifiOnlySync,
                syncHour = settings.dailySyncHour,
                syncMinute = settings.dailySyncMinute,
                replaceExisting = false
            )

            // If linked to the remote Caregiver Portal, silently pull any remote changes on launch
            if (settings.isRemoteCaregiverLinked) {
                val count = database.bookDao().getAllBooks().size
                val remoteRes = remoteCaregiverClient.syncLinkedProfile(bookCount = count)
                if (remoteRes.success && remoteRes.configChanged) {
                    DailySyncWorker.enqueueImmediateSync(this@EldeRadioApplication)
                    return@launch
                }
            }

            // If it has been more than 24 hours since the last sync, kick off a background sync politely
            val dayMs = 24L * 60L * 60L * 1000L
            val hasSources = settings.isDriveConfigured || settings.podcastFeeds.isNotEmpty()
            if (hasSources && (System.currentTimeMillis() - settings.lastSyncTimestampMs) >= dayMs) {
                DailySyncWorker.enqueueImmediateSync(this@EldeRadioApplication)
            }
        }
    }
}
