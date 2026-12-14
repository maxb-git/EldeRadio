package com.elderadio.app.media

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.elderadio.app.data.BookDao
import com.elderadio.app.data.BookWithChapters
import com.elderadio.app.data.CaregiverSettings
import com.elderadio.app.data.ChapterEntity
import com.elderadio.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class PlaybackState(
    val bookId: String? = null,
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val coverImagePath: String? = null,
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val chapterCount: Int = 0,
    val positionInChapterMs: Long = 0L,
    val chapterDurationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val sleepTimerActive: Boolean = false,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepDurationMinutes: Int = 10,
    val errorMessage: String? = null
)

class AudiobookPlayerController(
    private val context: Context,
    private val bookDao: BookDao,
    private val settingsRepository: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controllerMutex = Mutex()

    private var mediaController: MediaController? = null
    private var currentBook: BookWithChapters? = null
    private var currentSettings: CaregiverSettings = CaregiverSettings()

    private var sleepTimerEndElapsedMs: Long = 0L
    private var lastPauseEpochMs: Long = 0L
    private var lastPersistedElapsedMs: Long = 0L
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    init {
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                currentSettings = settings
                _state.update { it.copy(sleepDurationMinutes = settings.sleepDurationMinutes) }
            }
        }
        startTicker()
    }

    fun activePlayingBookId(): String? {
        return if (_state.value.isPlaying) _state.value.bookId else null
    }

    private suspend fun ensureController(): MediaController {
        mediaController?.let { if (it.isConnected) return it }
        return controllerMutex.withLock {
            mediaController?.let { if (it.isConnected) return it }
            val sessionToken = SessionToken(
                context,
                ComponentName(context, AudiobookPlaybackService::class.java)
            )
            val controller = MediaController.Builder(context, sessionToken).buildAsync().await()
            controller.addListener(playerListener)
            mediaController = controller
            controller
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                armSleepTimerIfInNightWindow(forceReset = false)
            } else {
                lastPauseEpochMs = System.currentTimeMillis()
                // Cancel active sleep timer when manually paused; next Play arms fresh timer
                cancelSleepTimer(restoreVolume = true)
                scope.launch { persistCurrentPosition(isFinished = false) }
            }
            refreshStateFromPlayer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                cancelSleepTimer(restoreVolume = true)
                scope.launch { persistCurrentPosition(isFinished = true) }
            }
            refreshStateFromPlayer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            refreshStateFromPlayer()
            scope.launch { persistCurrentPosition(isFinished = false) }
        }

        override fun onPlayerError(error: PlaybackException) {
            cancelSleepTimer(restoreVolume = true)
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Could not play this audio file. Please check the file or sync again."
                )
            }
        }
    }

    fun openBook(bookId: String, autoPlay: Boolean = false) {
        scope.launch {
            val loaded = bookDao.getBookWithChapters(bookId) ?: return@launch
            val chapters = loaded.sortedChapters
            if (chapters.isEmpty()) {
                _state.update { it.copy(errorMessage = "This book has no playable audio files.") }
                return@launch
            }

            // If this book is already loaded in the player, just keep its live state
            if (currentBook?.book?.id == bookId && mediaController?.mediaItemCount ?: 0 > 0) {
                if (autoPlay && mediaController?.isPlaying == false) {
                    playInternal()
                }
                refreshStateFromPlayer()
                return@launch
            }

            // Persist previous book's position before switching
            if (currentBook != null) {
                persistCurrentPosition(isFinished = false)
            }

            val controller = ensureController()
            currentBook = loaded
            cancelSleepTimer(restoreVolume = true)

            val safeChapterIdx = loaded.book.currentChapterIndex.coerceIn(0, chapters.lastIndex)
            val savedPosInChapter = loaded.book.positionInChapterMs.coerceAtLeast(0L)

            val coverUri = loaded.book.coverImagePath?.let { path ->
                val f = File(path)
                if (f.exists()) Uri.fromFile(f) else null
            }

            if (loaded.book.isMultiFile) {
                val items = chapters.map { ch ->
                    MediaItem.Builder()
                        .setMediaId("${loaded.book.id}:${ch.chapterIndex}")
                        .setUri(Uri.fromFile(File(ch.filePath)))
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(ch.title)
                                .setAlbumTitle(loaded.book.title)
                                .setArtist(loaded.book.author)
                                .setArtworkUri(coverUri)
                                .build()
                        )
                        .build()
                }
                val startPos = if (loaded.book.isFinished) 0L else savedPosInChapter
                val startIdx = if (loaded.book.isFinished) 0 else safeChapterIdx
                controller.setMediaItems(items, startIdx, startPos)
            } else {
                val firstChapter = chapters.first()
                val singleItem = MediaItem.Builder()
                    .setMediaId(loaded.book.id)
                    .setUri(Uri.fromFile(File(firstChapter.filePath)))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(loaded.book.title)
                            .setArtist(loaded.book.author)
                            .setArtworkUri(coverUri)
                            .build()
                    )
                    .build()
                val targetChapter = chapters[safeChapterIdx]
                val absoluteStartMs = if (loaded.book.isFinished) {
                    0L
                } else {
                    (targetChapter.startMs + savedPosInChapter).coerceAtLeast(0L)
                }
                controller.setMediaItem(singleItem, absoluteStartMs)
            }

            controller.volume = 1.0f
            controller.prepare()

            val currentCh = chapters[safeChapterIdx]
            _state.value = PlaybackState(
                bookId = loaded.book.id,
                bookTitle = loaded.book.title,
                bookAuthor = loaded.book.author,
                coverImagePath = loaded.book.coverImagePath,
                chapterIndex = safeChapterIdx,
                chapterTitle = currentCh.title,
                chapterCount = chapters.size,
                positionInChapterMs = savedPosInChapter,
                chapterDurationMs = currentCh.durationMs,
                isPlaying = false,
                sleepDurationMinutes = currentSettings.sleepDurationMinutes
            )

            if (autoPlay) {
                playInternal()
            }
        }
    }

    fun togglePlayPause() {
        scope.launch {
            val controller = ensureController()
            if (controller.isPlaying) {
                controller.pause()
            } else {
                playInternal()
            }
        }
    }

    private suspend fun playInternal() {
        val controller = ensureController()
        // Gentle 3-second rewind if paused for more than 1 minute so she remembers the context
        val now = System.currentTimeMillis()
        if (lastPauseEpochMs > 0L && (now - lastPauseEpochMs) > 60_000L && controller.currentPosition > 3_000L) {
            controller.seekTo((controller.currentPosition - 3_000L).coerceAtLeast(0L))
        }
        controller.volume = 1.0f
        if (controller.playbackState == Player.STATE_ENDED) {
            controller.seekTo(0, 0L)
        }
        armSleepTimerIfInNightWindow(forceReset = true)
        controller.play()
        refreshStateFromPlayer()
    }

    fun skipBackward(seconds: Int = 30) {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val deltaMs = seconds * 1000L
            val curPos = controller.currentPosition
            if (curPos >= deltaMs || !book.book.isMultiFile) {
                controller.seekTo((curPos - deltaMs).coerceAtLeast(0L))
            } else {
                // Multi-file: step into previous chapter if near start
                val prevIndex = controller.currentMediaItemIndex - 1
                if (prevIndex >= 0) {
                    val prevDuration = book.sortedChapters.getOrNull(prevIndex)?.durationMs ?: 0L
                    val overflow = deltaMs - curPos
                    val targetPos = (prevDuration - overflow).coerceAtLeast(0L)
                    controller.seekTo(prevIndex, targetPos)
                } else {
                    controller.seekTo(0L)
                }
            }
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
        }
    }

    fun skipForward(seconds: Int = 30) {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val deltaMs = seconds * 1000L
            val curPos = controller.currentPosition
            val dur = controller.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            if (curPos + deltaMs < dur || !book.book.isMultiFile) {
                controller.seekTo((curPos + deltaMs).coerceAtMost(dur))
            } else {
                val nextIndex = controller.currentMediaItemIndex + 1
                if (nextIndex < controller.mediaItemCount) {
                    val overflow = (curPos + deltaMs) - dur
                    controller.seekTo(nextIndex, overflow.coerceAtLeast(0L))
                } else {
                    controller.seekTo(dur)
                }
            }
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
        }
    }

    fun selectChapter(chapterIndex: Int, autoPlay: Boolean = true) {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val chapters = book.sortedChapters
            val safeIdx = chapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            val target = chapters.getOrNull(safeIdx) ?: return@launch

            if (book.book.isMultiFile) {
                controller.seekTo(safeIdx, 0L)
            } else {
                controller.seekTo(0, target.startMs)
            }
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
            if (autoPlay && !controller.isPlaying) {
                playInternal()
            }
        }
    }

    fun resetSleepTimer() {
        if (!currentSettings.sleepTimerEnabled) return
        val durationMs = currentSettings.sleepDurationMinutes.coerceAtLeast(1) * 60_000L
        sleepTimerEndElapsedMs = System.currentTimeMillis() + durationMs
        mediaController?.volume = 1.0f
        refreshStateFromPlayer()
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun armSleepTimerIfInNightWindow(forceReset: Boolean) {
        val settings = currentSettings
        if (!settings.sleepTimerEnabled) {
            cancelSleepTimer(restoreVolume = true)
            return
        }
        val insideNight = SleepTimerSchedule.isNowInsideWindow(
            settings.sleepWindowStartMinutes,
            settings.sleepWindowEndMinutes
        )
        if (insideNight && (forceReset || sleepTimerEndElapsedMs == 0L)) {
            val durationMs = settings.sleepDurationMinutes.coerceAtLeast(1) * 60_000L
            sleepTimerEndElapsedMs = System.currentTimeMillis() + durationMs
            mediaController?.volume = 1.0f
        }
    }

    private fun cancelSleepTimer(restoreVolume: Boolean) {
        sleepTimerEndElapsedMs = 0L
        if (restoreVolume) {
            mediaController?.volume = 1.0f
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(500L)
                val controller = mediaController
                if (controller != null && controller.isConnected && currentBook != null) {
                    if (controller.isPlaying) {
                        handleActivePlaybackTick(controller)
                    }
                    refreshStateFromPlayer()
                }
            }
        }
    }

    private suspend fun handleActivePlaybackTick(controller: MediaController) {
        val now = System.currentTimeMillis()

        // If playback crossed into the night sleep window while running, auto-arm the timer!
        if (sleepTimerEndElapsedMs == 0L) {
            armSleepTimerIfInNightWindow(forceReset = false)
        }

        // Handle active sleep timer countdown + gentle 15s fade-out
        if (sleepTimerEndElapsedMs > 0L) {
            val remainingMs = sleepTimerEndElapsedMs - now
            if (remainingMs <= 0L) {
                // Sleep timer expired: pause, rewind 10s so she doesn't miss where she drifted off, restore volume
                controller.pause()
                val rewound = (controller.currentPosition - 10_000L).coerceAtLeast(0L)
                controller.seekTo(rewound)
                cancelSleepTimer(restoreVolume = true)
                persistCurrentPosition(isFinished = false)
                return
            } else {
                controller.volume = SleepTimerSchedule.fadeVolumeForRemaining(remainingMs)
            }
        }

        // Persist position every 5 seconds
        if (now - lastPersistedElapsedMs >= 5_000L) {
            persistCurrentPosition(isFinished = false)
            lastPersistedElapsedMs = now
        }
    }

    private fun resolveCurrentChapter(
        book: BookWithChapters,
        controller: MediaController
    ): Pair<Int, Long> {
        val chapters = book.sortedChapters
        if (chapters.isEmpty()) return 0 to 0L
        return if (book.book.isMultiFile) {
            val idx = controller.currentMediaItemIndex.coerceIn(0, chapters.lastIndex)
            val pos = controller.currentPosition.coerceAtLeast(0L)
            idx to pos
        } else {
            val absPos = controller.currentPosition.coerceAtLeast(0L)
            val idx = chapters.indexOfLast { it.startMs <= absPos }.coerceAtLeast(0)
            val relPos = (absPos - chapters[idx].startMs).coerceAtLeast(0L)
            idx to relPos
        }
    }

    private fun refreshStateFromPlayer() {
        val book = currentBook ?: return
        val controller = mediaController ?: return
        val chapters = book.sortedChapters
        if (chapters.isEmpty()) return

        val (chapterIdx, posInChapter) = resolveCurrentChapter(book, controller)
        val ch: ChapterEntity = chapters[chapterIdx]
        val chapterDur = if (ch.durationMs > 0L) {
            ch.durationMs
        } else {
            controller.duration.takeIf { it > 0L } ?: 0L
        }

        val now = System.currentTimeMillis()
        val sleepActive = sleepTimerEndElapsedMs > 0L && controller.isPlaying
        val sleepRem = if (sleepActive) (sleepTimerEndElapsedMs - now).coerceAtLeast(0L) else 0L

        _state.update {
            it.copy(
                bookId = book.book.id,
                bookTitle = book.book.title,
                bookAuthor = book.book.author,
                coverImagePath = book.book.coverImagePath,
                chapterIndex = chapterIdx,
                chapterTitle = ch.title,
                chapterCount = chapters.size,
                positionInChapterMs = posInChapter,
                chapterDurationMs = chapterDur,
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                sleepTimerActive = sleepActive,
                sleepTimerRemainingMs = sleepRem,
                sleepDurationMinutes = currentSettings.sleepDurationMinutes
            )
        }
    }

    private suspend fun persistCurrentPosition(isFinished: Boolean) {
        val book = currentBook ?: return
        val controller = mediaController ?: return
        val (chapterIdx, posInChapter) = resolveCurrentChapter(book, controller)
        val now = System.currentTimeMillis()
        bookDao.updatePlaybackProgress(
            bookId = book.book.id,
            chapterIndex = chapterIdx,
            positionInChapterMs = posInChapter,
            lastPlayedAt = now,
            isFinished = isFinished
        )
        // Keep in-memory copy fresh
        currentBook = book.copy(
            book = book.book.copy(
                currentChapterIndex = chapterIdx,
                positionInChapterMs = posInChapter,
                lastPlayedAt = now,
                isFinished = isFinished
            )
        )
    }
}
