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
    val isMultiFile: Boolean = false,
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val chapterCount: Int = 0,
    val positionInChapterMs: Long = 0L,
    val chapterDurationMs: Long = 0L,
    val overallPositionMs: Long = 0L,
    val totalBookDurationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val sleepTimerActive: Boolean = false,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepDurationMinutes: Int = 10,
    val previousSpotBeforeJump: SavedSpot? = null,
    val errorMessage: String? = null
) {
    val isPodcast: Boolean
        get() = bookId?.startsWith("rss_") == true
}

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
    private var previousSpotBeforeJump: SavedSpot? = null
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

            // If this book is already loaded and chapters haven't changed, keep live state
            if (currentBook?.book?.id == bookId &&
                currentBook?.chapters?.size == chapters.size &&
                (mediaController?.mediaItemCount ?: 0) > 0
            ) {
                currentBook = loaded
                if (autoPlay && mediaController?.isPlaying == false) {
                    playInternal()
                }
                refreshStateFromPlayer()
                return@launch
            }

            if (currentBook != null && currentBook?.book?.id != bookId) {
                persistCurrentPosition(isFinished = false)
                previousSpotBeforeJump = null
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
            val totalDur = BookProgressLocator.effectiveTotalDurationMs(chapters, loaded.book.totalDurationMs)
            val overallPos = BookProgressLocator.computeOverallPositionMs(
                chapters = chapters,
                isMultiFile = loaded.book.isMultiFile,
                chapterIndex = safeChapterIdx,
                positionInChapterMs = savedPosInChapter
            )

            _state.value = PlaybackState(
                bookId = loaded.book.id,
                bookTitle = loaded.book.title,
                bookAuthor = loaded.book.author,
                coverImagePath = loaded.book.coverImagePath,
                isMultiFile = loaded.book.isMultiFile,
                chapterIndex = safeChapterIdx,
                chapterTitle = currentCh.title,
                chapterCount = chapters.size,
                positionInChapterMs = savedPosInChapter,
                chapterDurationMs = currentCh.durationMs,
                overallPositionMs = overallPos,
                totalBookDurationMs = totalDur,
                isPlaying = false,
                sleepDurationMinutes = currentSettings.sleepDurationMinutes,
                previousSpotBeforeJump = previousSpotBeforeJump?.takeIf { it.bookId == loaded.book.id }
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

    /**
     * Plays or pauses a specific book directly from the library dashboard.
     * Because EldeRadio uses a single player instance, starting a different book
     * automatically saves and pauses whatever book was previously playing.
     */
    fun togglePlayPauseForBook(bookId: String) {
        scope.launch {
            if (currentBook?.book?.id == bookId && (mediaController?.mediaItemCount ?: 0) > 0) {
                val controller = ensureController()
                if (controller.isPlaying) {
                    controller.pause()
                } else {
                    playInternal()
                }
            } else {
                openBook(bookId, autoPlay = true)
            }
        }
    }

    private suspend fun playInternal() {
        val controller = ensureController()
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

    /**
     * Jumps to any absolute timestamp within the entire book (0..totalBookDurationMs),
     * saving the previous spot so she can return to it with one tap if needed.
     */
    fun jumpToOverallPosition(targetOverallMs: Long) {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val chapters = book.sortedChapters
            if (chapters.isEmpty()) return@launch

            recordSpotBeforeJump(book, controller)

            val totalDur = resolveEffectiveTotalDuration(book, controller)
            val target = BookProgressLocator.resolveOverallPosition(
                chapters = chapters,
                isMultiFile = book.book.isMultiFile,
                storedBookDurationMs = totalDur,
                targetOverallMs = targetOverallMs
            )

            if (book.book.isMultiFile) {
                controller.seekTo(target.chapterIndex, target.positionInChapterMs)
            } else {
                controller.seekTo(0, target.overallPositionMs)
            }
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
        }
    }

    /**
     * Jumps to a specific timestamp within the currently active chapter/episode (0..chapterDurationMs),
     * saving the previous spot so she can return to it with one tap.
     */
    fun jumpToPositionInCurrentChapter(targetPosInChapterMs: Long) {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val chapters = book.sortedChapters
            if (chapters.isEmpty()) return@launch

            recordSpotBeforeJump(book, controller)
            val (chapterIdx, _) = resolveCurrentChapter(book, controller)
            val ch = chapters[chapterIdx]
            val maxDur = ch.durationMs.takeIf { it > 0L }
                ?: controller.duration.takeIf { it > 0L }
                ?: Long.MAX_VALUE
            val clamped = targetPosInChapterMs.coerceIn(0L, maxDur)

            if (book.book.isMultiFile) {
                controller.seekTo(chapterIdx, clamped)
            } else {
                controller.seekTo(0, ch.startMs + clamped)
            }
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
        }
    }

    fun restartCurrentChapter() {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val chapters = book.sortedChapters
            if (chapters.isEmpty()) return@launch

            recordSpotBeforeJump(book, controller)
            val (chapterIdx, _) = resolveCurrentChapter(book, controller)
            val target = chapters[chapterIdx]
            if (book.book.isMultiFile) {
                controller.seekTo(chapterIdx, 0L)
            } else {
                controller.seekTo(0, target.startMs)
            }
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
        }
    }

    fun nextChapter(autoPlay: Boolean = false) {
        val currentIdx = _state.value.chapterIndex
        val count = _state.value.chapterCount
        if (currentIdx + 1 < count) {
            selectChapter(currentIdx + 1, autoPlay = autoPlay)
        }
    }

    fun selectChapter(chapterIndex: Int, autoPlay: Boolean = true) {
        scope.launch {
            val controller = ensureController()
            val book = currentBook ?: return@launch
            val chapters = book.sortedChapters
            val safeIdx = chapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            val target = chapters.getOrNull(safeIdx) ?: return@launch

            recordSpotBeforeJump(book, controller)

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

    /**
     * Restores the exact spot she was listening to before her last progress or chapter jump.
     */
    fun undoLastJump() {
        scope.launch {
            val saved = previousSpotBeforeJump ?: return@launch
            val controller = ensureController()
            val book = currentBook ?: return@launch
            if (book.book.id != saved.bookId) {
                previousSpotBeforeJump = null
                refreshStateFromPlayer()
                return@launch
            }

            if (book.book.isMultiFile) {
                controller.seekTo(saved.chapterIndex, saved.positionInChapterMs)
            } else {
                controller.seekTo(0, saved.overallPositionMs)
            }
            previousSpotBeforeJump = null
            refreshStateFromPlayer()
            persistCurrentPosition(isFinished = false)
        }
    }

    fun dismissUndoSpot() {
        previousSpotBeforeJump = null
        refreshStateFromPlayer()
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

    private fun recordSpotBeforeJump(book: BookWithChapters, controller: MediaController) {
        val chapters = book.sortedChapters
        if (chapters.isEmpty()) return
        val (chIdx, posInCh) = resolveCurrentChapter(book, controller)
        val overall = BookProgressLocator.computeOverallPositionMs(
            chapters = chapters,
            isMultiFile = book.book.isMultiFile,
            chapterIndex = chIdx,
            positionInChapterMs = posInCh
        )
        previousSpotBeforeJump = SavedSpot(
            bookId = book.book.id,
            chapterIndex = chIdx,
            chapterTitle = chapters[chIdx].title,
            positionInChapterMs = posInCh,
            overallPositionMs = overall
        )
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

        if (sleepTimerEndElapsedMs == 0L) {
            armSleepTimerIfInNightWindow(forceReset = false)
        }

        if (sleepTimerEndElapsedMs > 0L) {
            val remainingMs = sleepTimerEndElapsedMs - now
            if (remainingMs <= 0L) {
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

    private fun resolveEffectiveTotalDuration(
        book: BookWithChapters,
        controller: MediaController
    ): Long {
        val fromBook = BookProgressLocator.effectiveTotalDurationMs(book.sortedChapters, book.book.totalDurationMs)
        if (fromBook > 0L) return fromBook
        return if (!book.book.isMultiFile) {
            controller.duration.takeIf { it > 0L } ?: 0L
        } else {
            0L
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

        val totalBookDur = resolveEffectiveTotalDuration(book, controller)
        val overallPos = BookProgressLocator.computeOverallPositionMs(
            chapters = chapters,
            isMultiFile = book.book.isMultiFile,
            chapterIndex = chapterIdx,
            positionInChapterMs = posInChapter
        )

        val now = System.currentTimeMillis()
        val sleepActive = sleepTimerEndElapsedMs > 0L && controller.isPlaying
        val sleepRem = if (sleepActive) (sleepTimerEndElapsedMs - now).coerceAtLeast(0L) else 0L

        _state.update {
            it.copy(
                bookId = book.book.id,
                bookTitle = book.book.title,
                bookAuthor = book.book.author,
                coverImagePath = book.book.coverImagePath,
                isMultiFile = book.book.isMultiFile,
                chapterIndex = chapterIdx,
                chapterTitle = ch.title,
                chapterCount = chapters.size,
                positionInChapterMs = posInChapter,
                chapterDurationMs = chapterDur,
                overallPositionMs = overallPos,
                totalBookDurationMs = totalBookDur,
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                sleepTimerActive = sleepActive,
                sleepTimerRemainingMs = sleepRem,
                sleepDurationMinutes = currentSettings.sleepDurationMinutes,
                previousSpotBeforeJump = previousSpotBeforeJump?.takeIf { s -> s.bookId == book.book.id }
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
