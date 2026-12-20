package com.elderadio.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elderadio.app.data.BookWithChapters
import com.elderadio.app.data.CaregiverSettings
import com.elderadio.app.media.PlaybackState
import com.elderadio.app.sync.DailySyncWorker
import com.elderadio.app.sync.SyncProgress
import com.elderadio.app.ui.CaregiverScreen
import com.elderadio.app.ui.ChapterListScreen
import com.elderadio.app.ui.EldeRadioTheme
import com.elderadio.app.ui.LibraryScreen
import com.elderadio.app.ui.PlayerScreen
import com.elderadio.app.update.ApkInstaller
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppScreen {
    LIBRARY,
    PLAYER,
    CHAPTERS,
    CAREGIVER
}

class EldeRadioViewModel(private val app: EldeRadioApplication) : ViewModel() {

    val books: StateFlow<List<BookWithChapters>> = app.database.bookDao()
        .observeBooksWithChapters()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<CaregiverSettings> = app.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CaregiverSettings())

    val playbackState: StateFlow<PlaybackState> = app.playerController.state
    val syncProgress: StateFlow<SyncProgress> = app.syncEngine.progress

    private val _updateStatusMessage = MutableStateFlow("")
    val updateStatusMessage: StateFlow<String> = _updateStatusMessage.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _testerStatusMessage = MutableStateFlow("")
    val testerStatusMessage: StateFlow<String> = _testerStatusMessage.asStateFlow()

    private val _isLinkingTester = MutableStateFlow(false)
    val isLinkingTester: StateFlow<Boolean> = _isLinkingTester.asStateFlow()

    fun openBook(bookId: String, autoPlay: Boolean) {
        app.playerController.openBook(bookId, autoPlay)
    }

    fun toggleBookPlayPause(bookId: String) {
        app.playerController.togglePlayPauseForBook(bookId)
    }

    fun togglePlayPause() = app.playerController.togglePlayPause()
    fun skipBackward() = app.playerController.skipBackward(30)
    fun skipForward() = app.playerController.skipForward(30)
    fun jumpToOverallPosition(targetMs: Long) = app.playerController.jumpToOverallPosition(targetMs)
    fun jumpToPositionInCurrentChapter(targetMs: Long) = app.playerController.jumpToPositionInCurrentChapter(targetMs)
    fun restartCurrentChapter() = app.playerController.restartCurrentChapter()
    fun selectChapter(index: Int) = app.playerController.selectChapter(index, autoPlay = true)
    fun undoLastJump() = app.playerController.undoLastJump()
    fun dismissUndoSpot() = app.playerController.dismissUndoSpot()
    fun resetSleepTimer() = app.playerController.resetSleepTimer()
    fun clearPlaybackError() = app.playerController.clearError()

    fun syncNow() {
        // Run inside WorkManager Foreground dataSync service so downloads keep going if screen locks!
        DailySyncWorker.enqueueImmediateSync(app)
    }

    fun rescanChapters() {
        viewModelScope.launch {
            app.syncEngine.rescanLocalBooks()
        }
    }

    fun checkUpdateNow() {
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            val result = app.gitHubUpdater.checkAndDownloadUpdate()
            _updateStatusMessage.value = result.message
            _isCheckingUpdate.value = false
        }
    }

    fun saveDriveConfig(folderId: String, apiKey: String) {
        viewModelScope.launch {
            app.settingsRepository.updateDriveConfig(folderId, apiKey)
        }
    }

    fun saveSyncPrefs(wifiOnly: Boolean, deleteRemoved: Boolean) {
        viewModelScope.launch {
            app.settingsRepository.updateSyncPreferences(wifiOnly, deleteRemoved)
            DailySyncWorker.scheduleDailySync(app, wifiOnly)
        }
    }

    fun addPodcastFeed(feedUrl: String, customTitle: String, maxEpisodes: Int) {
        viewModelScope.launch {
            app.settingsRepository.addPodcastFeed(feedUrl, customTitle, maxEpisodes)
            DailySyncWorker.enqueueImmediateSync(app)
        }
    }

    fun removePodcastFeed(feedId: String) {
        viewModelScope.launch {
            app.settingsRepository.removePodcastFeed(feedId)
            app.podcastSyncEngine.syncAllFeeds(activePlayingBookId = app.playerController.activePlayingBookId())
        }
    }

    fun saveSleepTimer(enabled: Boolean, startMin: Int, endMin: Int, durationMin: Int) {
        viewModelScope.launch {
            app.settingsRepository.updateSleepTimerConfig(enabled, startMin, endMin, durationMin)
        }
    }

    fun saveGitHubConfig(repo: String, token: String, controlCentreUrl: String) {
        viewModelScope.launch {
            app.settingsRepository.updateGitHubConfig(repo, token, controlCentreUrl)
        }
    }

    fun linkPrivateTester(controlCentreUrl: String, code: String) {
        viewModelScope.launch {
            _isLinkingTester.value = true
            _testerStatusMessage.value = ""
            val result = app.gitHubUpdater.verifyAndLinkPrivateTester(controlCentreUrl, code)
            _testerStatusMessage.value = result.message
            _isLinkingTester.value = false
            if (result.success) {
                checkUpdateNow()
            }
        }
    }

    fun unlinkPrivateTester() {
        viewModelScope.launch {
            app.settingsRepository.unlinkPrivateTester()
            _testerStatusMessage.value = "Unlinked from Private Testing. Returned to Public channel."
        }
    }

    fun installPendingUpdate() {
        val path = settings.value.pendingUpdateApkPath
        if (path.isNotBlank()) {
            ApkInstaller.launchInstall(app, path)
        }
    }

    class Factory(private val app: EldeRadioApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EldeRadioViewModel(app) as T
        }
    }
}

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Playback works regardless; notification shows if granted. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Ensure crisp white status bar icons over our dark navy header and dark nav icons over warm ivory
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val app = application as EldeRadioApplication
        setContent {
            EldeRadioTheme {
                val vm: EldeRadioViewModel = viewModel(factory = EldeRadioViewModel.Factory(app))
                EldeRadioApp(vm = vm)
            }
        }
    }
}

@Composable
private fun EldeRadioApp(vm: EldeRadioViewModel) {
    val books by vm.books.collectAsState()
    val settings by vm.settings.collectAsState()
    val playbackState by vm.playbackState.collectAsState()
    val syncProgress by vm.syncProgress.collectAsState()
    val updateStatus by vm.updateStatusMessage.collectAsState()
    val isCheckingUpdate by vm.isCheckingUpdate.collectAsState()
    val testerStatus by vm.testerStatusMessage.collectAsState()
    val isLinkingTester by vm.isLinkingTester.collectAsState()

    var currentScreen by remember { mutableStateOf(AppScreen.LIBRARY) }

    val activeBookWithChapters = remember(books, playbackState.bookId) {
        books.firstOrNull { it.book.id == playbackState.bookId }
    }

    BackHandler(enabled = currentScreen != AppScreen.LIBRARY) {
        currentScreen = when (currentScreen) {
            AppScreen.CHAPTERS -> AppScreen.PLAYER
            AppScreen.PLAYER -> AppScreen.LIBRARY
            AppScreen.CAREGIVER -> AppScreen.LIBRARY
            AppScreen.LIBRARY -> AppScreen.LIBRARY
        }
    }

    when (currentScreen) {
        AppScreen.LIBRARY -> {
            LibraryScreen(
                books = books,
                playbackState = playbackState,
                settings = settings,
                syncProgress = syncProgress,
                onOpenBook = { bookId ->
                    vm.openBook(bookId, autoPlay = false)
                    currentScreen = AppScreen.PLAYER
                },
                onToggleBookPlayPause = { bookId ->
                    vm.toggleBookPlayPause(bookId)
                },
                onSyncNow = { vm.syncNow() },
                onInstallUpdate = { vm.installPendingUpdate() },
                onOpenCaregiverSettings = { currentScreen = AppScreen.CAREGIVER }
            )
        }

        AppScreen.PLAYER -> {
            PlayerScreen(
                playbackState = playbackState,
                chapters = activeBookWithChapters?.sortedChapters.orEmpty(),
                onBackToLibrary = { currentScreen = AppScreen.LIBRARY },
                onTogglePlayPause = { vm.togglePlayPause() },
                onSkipBackward = { vm.skipBackward() },
                onSkipForward = { vm.skipForward() },
                onJumpToOverallPosition = { targetMs -> vm.jumpToOverallPosition(targetMs) },
                onJumpToPositionInCurrentChapter = { targetMs -> vm.jumpToPositionInCurrentChapter(targetMs) },
                onRestartChapter = { vm.restartCurrentChapter() },
                onSelectChapter = { idx -> vm.selectChapter(idx) },
                onUndoLastJump = { vm.undoLastJump() },
                onDismissUndo = { vm.dismissUndoSpot() },
                onOpenFullChapters = { currentScreen = AppScreen.CHAPTERS },
                onResetSleepTimer = { vm.resetSleepTimer() },
                onDismissError = { vm.clearPlaybackError() }
            )
        }

        AppScreen.CHAPTERS -> {
            ChapterListScreen(
                bookTitle = playbackState.bookTitle,
                isPodcast = playbackState.isPodcast,
                chapters = activeBookWithChapters?.sortedChapters.orEmpty(),
                currentChapterIndex = playbackState.chapterIndex,
                onSelectChapter = { idx ->
                    vm.selectChapter(idx)
                    currentScreen = AppScreen.PLAYER
                },
                onBack = { currentScreen = AppScreen.PLAYER }
            )
        }

        AppScreen.CAREGIVER -> {
            CaregiverScreen(
                settings = settings,
                syncProgress = syncProgress,
                updateStatusMessage = updateStatus,
                isCheckingUpdate = isCheckingUpdate,
                testerStatusMessage = testerStatus,
                isLinkingTester = isLinkingTester,
                onSaveDriveConfig = { f, k -> vm.saveDriveConfig(f, k) },
                onSaveSyncPrefs = { w, d -> vm.saveSyncPrefs(w, d) },
                onAddPodcastFeed = { u, t, n -> vm.addPodcastFeed(u, t, n) },
                onRemovePodcastFeed = { id -> vm.removePodcastFeed(id) },
                onSaveSleepTimer = { e, s, end, dur -> vm.saveSleepTimer(e, s, end, dur) },
                onSaveGitHubConfig = { r, t, c -> vm.saveGitHubConfig(r, t, c) },
                onLinkPrivateTester = { url, code -> vm.linkPrivateTester(url, code) },
                onUnlinkPrivateTester = { vm.unlinkPrivateTester() },
                onTriggerSyncNow = { vm.syncNow() },
                onRescanChapters = { vm.rescanChapters() },
                onCheckUpdateNow = { vm.checkUpdateNow() },
                onInstallUpdate = { vm.installPendingUpdate() },
                onBack = { currentScreen = AppScreen.LIBRARY }
            )
        }
    }
}
