package com.elderadio.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elderadio.app.data.BookWithChapters
import com.elderadio.app.data.CaregiverSettings
import com.elderadio.app.media.PlaybackState
import com.elderadio.app.media.SleepTimerSchedule
import com.elderadio.app.sync.SyncProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    books: List<BookWithChapters>,
    playbackState: PlaybackState,
    settings: CaregiverSettings,
    syncProgress: SyncProgress,
    onOpenBook: (String) -> Unit,
    onToggleBookPlayPause: (String) -> Unit,
    onSyncNow: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenCaregiverSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var holdProgress by remember { mutableFloatStateOf(0f) }

    val showUpdateBanner = remember(settings) {
        val isNight = settings.sleepTimerEnabled && SleepTimerSchedule.isNowInsideWindow(
            settings.sleepWindowStartMinutes,
            settings.sleepWindowEndMinutes
        )
        !isNight && settings.hasPendingUpdate && File(settings.pendingUpdateApkPath).exists()
    }

    val continueBook = remember(books, playbackState.bookId) {
        books.firstOrNull { it.book.id == playbackState.bookId }
            ?: books.firstOrNull { it.book.lastPlayedAt > 0L }
    }
    val otherBooks = remember(books, continueBook) {
        if (continueBook == null) books else books.filter { it.book.id != continueBook.book.id }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EldeColors.Background)
    ) {
        // Deep Navy Header — 5-second press-and-hold opens hidden Caregiver Settings
        Surface(
            color = EldeColors.Navy,
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var holdJob: Job? = scope.launch {
                            val totalMs = 5000L
                            val stepMs = 50L
                            var elapsed = 0L
                            while (elapsed < totalMs) {
                                delay(stepMs)
                                elapsed += stepMs
                                holdProgress = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                            }
                            holdProgress = 0f
                            onOpenCaregiverSettings()
                        }
                        waitForUpOrCancellation()
                        holdJob?.cancel()
                        holdJob = null
                        holdProgress = 0f
                    }
                }
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = "My Books",
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (holdProgress > 0.05f) {
                    LinearProgressIndicator(
                        progress = { holdProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = EldeColors.SleepGold,
                        trackColor = EldeColors.Navy
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Optional Update Banner (shown calmly during daytime only)
            if (showUpdateBanner) {
                item(key = "update_banner") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EldeColors.UpdateBg),
                        border = BorderStroke(2.dp, EldeColors.UpdateButton),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "New App Update Ready (v${settings.pendingUpdateVersionName})",
                                color = EldeColors.UpdateText,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            BigSolidButton(
                                text = "Tap to Update",
                                icon = Icons.Rounded.SystemUpdate,
                                containerColor = EldeColors.UpdateButton,
                                height = 70.dp,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onInstallUpdate
                            )
                        }
                    }
                }
            }

            // Active sync progress banner
            if (syncProgress.isSyncing) {
                item(key = "sync_progress") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EldeColors.NavyLight),
                        border = BorderStroke(1.5.dp, EldeColors.Navy),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    color = EldeColors.Navy,
                                    strokeWidth = 4.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = syncProgress.statusMessage.ifBlank { "Checking for new books..." },
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EldeColors.Navy
                                    )
                                    if (syncProgress.filesTotal > 0) {
                                        Text(
                                            text = "File ${syncProgress.filesCompleted + 1} of ${syncProgress.filesTotal} • Continues even if screen turns off",
                                            fontSize = 14.sp,
                                            color = EldeColors.TextSecondary
                                        )
                                    }
                                }
                            }
                            if (syncProgress.currentFilePercent in 0..100) {
                                LinearProgressIndicator(
                                    progress = { syncProgress.currentFilePercent / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp)),
                                    color = EldeColors.PlayGreen,
                                    trackColor = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Empty State
            if (books.isEmpty()) {
                item(key = "empty_state") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
                        border = BorderStroke(2.dp, EldeColors.CardBorder),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "No audiobooks yet",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = EldeColors.TextPrimary
                            )
                            Text(
                                text = if (settings.isDriveConfigured) {
                                    "Tap the button below to download audiobooks from Google Drive."
                                } else {
                                    "Caregiver setup needed: press and hold \"My Books\" at the top for 5 seconds to enter your Google Drive folder and API key."
                                },
                                fontSize = 18.sp,
                                lineHeight = 25.sp,
                                color = EldeColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // Pinned "Continue Listening" card
            if (continueBook != null) {
                item(key = "continue_header") {
                    Text(
                        text = if (playbackState.bookId == continueBook.book.id && playbackState.isPlaying) {
                            "Now Playing"
                        } else {
                            "Continue Listening"
                        },
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = EldeColors.Navy
                    )
                }
                item(key = "continue_book_${continueBook.book.id}") {
                    ContinueBookCard(
                        item = continueBook,
                        playbackState = playbackState,
                        onOpen = { onOpenBook(continueBook.book.id) },
                        onTogglePlayPause = { onToggleBookPlayPause(continueBook.book.id) }
                    )
                }
            }

            // Other books list
            if (otherBooks.isNotEmpty()) {
                item(key = "all_books_header") {
                    Text(
                        text = if (continueBook != null) "Other Books" else "Your Books",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = EldeColors.Navy,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(otherBooks, key = { it.book.id }) { item ->
                    BookListCard(
                        item = item,
                        isPlaying = playbackState.bookId == item.book.id && playbackState.isPlaying,
                        onOpen = { onOpenBook(item.book.id) },
                        onTogglePlayPause = { onToggleBookPlayPause(item.book.id) }
                    )
                }
            }

            // Bottom manual refresh button
            item(key = "check_new_books") {
                Spacer(Modifier.height(8.dp))
                BigOutlinedButton(
                    text = if (syncProgress.isSyncing) "Checking..." else "Check for New Books",
                    icon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { if (!syncProgress.isSyncing) onSyncNow() }
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ContinueBookCard(
    item: BookWithChapters,
    playbackState: PlaybackState,
    onOpen: () -> Unit,
    onTogglePlayPause: () -> Unit
) {
    val safeOpen = rememberDebouncedClick(onClick = onOpen)
    val isThisBookLoaded = playbackState.bookId == item.book.id
    val isThisBookPlaying = isThisBookLoaded && playbackState.isPlaying
    val isPodcast = item.book.isPodcast
    val sortedChapters = item.sortedChapters
    val chapterCount = sortedChapters.size
    val activeChapterIdx = (if (isThisBookLoaded) playbackState.chapterIndex else item.book.currentChapterIndex)
        .coerceIn(0, (chapterCount - 1).coerceAtLeast(0))
    val activeChapter = sortedChapters.getOrNull(activeChapterIdx)

    val progressFraction = if (isPodcast) {
        val epPos = if (isThisBookLoaded) playbackState.positionInChapterMs else item.book.positionInChapterMs
        val epDur = if (isThisBookLoaded && playbackState.chapterDurationMs > 0L) {
            playbackState.chapterDurationMs
        } else {
            activeChapter?.durationMs ?: 0L
        }
        if (epDur > 0L) (epPos.toFloat() / epDur.toFloat()).coerceIn(0f, 1f) else 0f
    } else if (isThisBookLoaded && playbackState.totalBookDurationMs > 0L) {
        (playbackState.overallPositionMs.toFloat() / playbackState.totalBookDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        item.progressFraction()
    }
    val percent = (progressFraction * 100f).roundToInt()
    val chapterNum = (activeChapterIdx + 1).coerceIn(1, chapterCount.coerceAtLeast(1))

    Card(
        colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
        border = BorderStroke(3.dp, if (isThisBookPlaying) EldeColors.PlayGreen else EldeColors.Navy),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Tapping the book's cover, title, or progress area opens the focused book screen
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = safeOpen)
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BookCoverArt(
                        coverImagePath = item.book.coverImagePath,
                        title = item.book.title,
                        size = 92.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.book.title,
                            fontSize = 23.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = EldeColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.book.author.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.book.author,
                                fontSize = 17.sp,
                                color = EldeColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when {
                                isPodcast -> {
                                    val epName = activeChapter?.title.orEmpty().ifBlank { "Episode $chapterNum" }
                                    if (percent > 0) "$epName • $percent%" else epName
                                }
                                chapterCount > 1 -> "Chapter $chapterNum of $chapterCount • $percent%"
                                else -> "$percent% listened"
                            },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EldeColors.Navy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isThisBookPlaying && playbackState.sleepTimerActive) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Sleep timer: ${SleepTimerSchedule.formatDuration(playbackState.sleepTimerRemainingMs)} left",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = EldeColors.PauseAmber
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = EldeColors.PlayGreen,
                    trackColor = EldeColors.NavyLight
                )
            }

            // Dedicated PLAY / PAUSE button toggles playback right on the dashboard without navigating away
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
            ) {
                BigSolidButton(
                    text = if (isThisBookPlaying) "PAUSE" else "PLAY",
                    icon = if (isThisBookPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    containerColor = if (isThisBookPlaying) EldeColors.PauseAmber else EldeColors.PlayGreen,
                    height = 78.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onTogglePlayPause
                )
            }
        }
    }
}

@Composable
private fun BookListCard(
    item: BookWithChapters,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onTogglePlayPause: () -> Unit
) {
    val safeOpen = rememberDebouncedClick(onClick = onOpen)
    val isPodcast = item.book.isPodcast
    val sortedChapters = item.sortedChapters
    val chapterCount = sortedChapters.size
    val activeChapterIdx = item.book.currentChapterIndex.coerceIn(0, (chapterCount - 1).coerceAtLeast(0))
    val activeChapter = sortedChapters.getOrNull(activeChapterIdx)
    val chapterNum = (activeChapterIdx + 1).coerceIn(1, chapterCount.coerceAtLeast(1))
    val cardProgress = if (isPodcast) {
        val epDur = activeChapter?.durationMs ?: 0L
        if (epDur > 0L) (item.book.positionInChapterMs.toFloat() / epDur.toFloat()).coerceIn(0f, 1f) else 0f
    } else {
        item.progressFraction()
    }
    val percent = (cardProgress * 100f).roundToInt()

    Card(
        colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
        border = BorderStroke(
            width = if (isPlaying) 3.dp else 2.dp,
            color = if (isPlaying) EldeColors.PlayGreen else EldeColors.CardBorder
        ),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Tapping the book's cover, title, or progress opens the focused book screen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = safeOpen)
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookCoverArt(
                    coverImagePath = item.book.coverImagePath,
                    title = item.book.title,
                    size = 84.dp
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.book.title,
                            fontSize = 21.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = EldeColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (item.book.isFinished) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Finished",
                                tint = EldeColors.DoneGreen,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    if (item.book.author.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = item.book.author,
                            fontSize = 16.sp,
                            color = EldeColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when {
                            isPodcast -> {
                                val epName = activeChapter?.title.orEmpty()
                                when {
                                    epName.isNotBlank() && item.book.lastPlayedAt > 0L -> "$epName • $percent%"
                                    epName.isNotBlank() -> "Latest: $epName ($chapterCount episodes)"
                                    else -> "$chapterCount episodes"
                                }
                            }
                            item.book.isFinished -> "Finished"
                            item.book.lastPlayedAt == 0L && chapterCount > 1 -> "$chapterCount chapters • New"
                            item.book.lastPlayedAt == 0L -> "New book"
                            chapterCount > 1 -> "Chapter $chapterNum of $chapterCount • $percent%"
                            else -> "$percent% listened"
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EldeColors.Navy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (percent > 0 && !item.book.isFinished) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { cardProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = EldeColors.PlayGreen,
                            trackColor = EldeColors.NavyLight
                        )
                    }
                }
            }

            // Dedicated PLAY / PAUSE button on each book card (auto-pauses any other playing book!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
            ) {
                BigSolidButton(
                    text = if (isPlaying) "PAUSE" else "PLAY",
                    icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    containerColor = if (isPlaying) EldeColors.PauseAmber else EldeColors.PlayGreen,
                    height = 68.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onTogglePlayPause
                )
            }
        }
    }
}
