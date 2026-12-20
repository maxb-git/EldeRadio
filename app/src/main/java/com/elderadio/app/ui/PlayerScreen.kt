package com.elderadio.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.elderadio.app.data.ChapterEntity
import com.elderadio.app.media.BookProgressLocator
import com.elderadio.app.media.PlaybackState
import com.elderadio.app.media.SleepTimerSchedule
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private sealed interface PendingChapterAction {
    data object RestartCurrent : PendingChapterAction
    data class JumpToChapter(val index: Int, val title: String) : PendingChapterAction
}

@Composable
fun PlayerScreen(
    playbackState: PlaybackState,
    chapters: List<ChapterEntity>,
    onBackToLibrary: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onJumpToOverallPosition: (Long) -> Unit,
    onJumpToPositionInCurrentChapter: (Long) -> Unit,
    onRestartChapter: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onUndoLastJump: () -> Unit,
    onDismissUndo: () -> Unit,
    onOpenFullChapters: () -> Unit,
    onResetSleepTimer: () -> Unit,
    onDismissError: () -> Unit
) {
    val safeBack = rememberDebouncedClick(onClick = onBackToLibrary)
    val safePlayPause = rememberDebouncedClick(debounceMs = 450L, onClick = onTogglePlayPause)
    val safeResetSleep = rememberDebouncedClick(onClick = onResetSleepTimer)
    val safeUndo = rememberDebouncedClick(onClick = onUndoLastJump)
    val safeDismissUndo = rememberDebouncedClick(onClick = onDismissUndo)

    var showJumpDialog by remember { mutableStateOf(false) }
    var pendingChapterAction by remember { mutableStateOf<PendingChapterAction?>(null) }

    val isPodcast = playbackState.isPodcast
    val totalDurationMs = playbackState.totalBookDurationMs.coerceAtLeast(playbackState.chapterDurationMs)
    val overallPositionMs = playbackState.overallPositionMs
    val overallProgress = if (totalDurationMs > 0L) {
        (overallPositionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val chapterProgress = if (playbackState.chapterDurationMs > 0L) {
        (playbackState.positionInChapterMs.toFloat() / playbackState.chapterDurationMs.toFloat())
            .coerceIn(0f, 1f)
    } else {
        overallProgress
    }
    val remainingInChapterMs = (playbackState.chapterDurationMs - playbackState.positionInChapterMs)
        .coerceAtLeast(0L)

    // For podcasts, progress & jumping operate cleanly on the current episode; for books, on the whole book.
    val displayedPositionMs = if (isPodcast) playbackState.positionInChapterMs else overallPositionMs
    val displayedDurationMs = if (isPodcast) playbackState.chapterDurationMs else totalDurationMs
    val displayedProgress = if (isPodcast) chapterProgress else overallProgress
    val displayedPercent = (displayedProgress * 100f).roundToInt()

    val hasNextChapter = playbackState.chapterIndex + 1 < chapters.size
    val nextChapterTitle = chapters.getOrNull(playbackState.chapterIndex + 1)?.title.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EldeColors.Background)
            .navigationBarsPadding()
    ) {
        // Giant unmistakable "All Books" back header
        Surface(
            color = EldeColors.Navy,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = safeBack,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.2f),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier.height(64.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "All Books",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Error Banner if any
            if (!playbackState.errorMessage.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EldeColors.ErrorBg),
                    border = BorderStroke(2.dp, EldeColors.ErrorText),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = playbackState.errorMessage,
                            color = EldeColors.ErrorText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = onDismissError,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EldeColors.ErrorText,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(54.dp)
                        ) {
                            Text("OK", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Safety-Net "Return to Previous Spot" Banner after any progress or chapter jump
            val prevSpot = playbackState.previousSpotBeforeJump
            if (prevSpot != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EldeColors.UndoBg),
                    border = BorderStroke(2.5.dp, EldeColors.UndoBorder),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (isPodcast) {
                                "Moved from ${SleepTimerSchedule.formatDuration(prevSpot.positionInChapterMs)} (${prevSpot.chapterTitle})"
                            } else {
                                "Moved from ${SleepTimerSchedule.formatDuration(prevSpot.overallPositionMs)}" +
                                    if (chapters.size > 1) " (Chapter ${prevSpot.chapterIndex + 1})" else ""
                            },
                            color = EldeColors.UndoText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = safeUndo,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EldeColors.UndoBorder,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(62.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Return Back",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = safeDismissUndo,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(2.dp, EldeColors.UndoBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.White,
                                    contentColor = EldeColors.UndoText
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(62.dp)
                            ) {
                                Text(
                                    text = "Stay Here",
                                    color = EldeColors.UndoText,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Book & Chapter Identity Card
            Card(
                colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
                border = BorderStroke(2.dp, EldeColors.CardBorder),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BookCoverArt(
                        coverImagePath = playbackState.coverImagePath,
                        title = playbackState.bookTitle,
                        size = 88.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playbackState.bookTitle,
                            fontSize = 22.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.Bold,
                            color = EldeColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = playbackState.chapterTitle,
                            fontSize = 18.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EldeColors.Navy,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (chapters.size > 1) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (isPodcast) {
                                    "${chapters.size} episodes available"
                                } else {
                                    "Chapter ${playbackState.chapterIndex + 1} of ${chapters.size}"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = EldeColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // Active Night Sleep Timer Card
            if (playbackState.sleepTimerActive) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EldeColors.SleepBg),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = null,
                                tint = EldeColors.SleepGold,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Sleep Timer",
                                    color = EldeColors.SleepGold,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${SleepTimerSchedule.formatDuration(playbackState.sleepTimerRemainingMs)} left",
                                    color = Color.White,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Button(
                            onClick = safeResetSleep,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EldeColors.SleepGold,
                                contentColor = EldeColors.TextPrimary
                            ),
                            modifier = Modifier.height(60.dp)
                        ) {
                            Text(
                                text = "+${playbackState.sleepDurationMinutes} min",
                                color = EldeColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // GIANT Play / Pause Hero Button (always prominent near top)
            Button(
                onClick = safePlayPause,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (playbackState.isPlaying) EldeColors.PauseAmber else EldeColors.PlayGreen,
                    contentColor = Color.White
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(54.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = if (playbackState.isPlaying) "PAUSE" else "PLAY",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            // Widely Spaced Back 30s / Forward 30s Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                BigOutlinedButton(
                    text = "Back 30s",
                    icon = Icons.Rounded.Replay30,
                    height = 82.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onSkipBackward
                )
                BigOutlinedButton(
                    text = "Fwd 30s",
                    icon = Icons.Rounded.Forward30,
                    height = 82.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onSkipForward
                )
            }

            // Book / Episode Progress Card (tapping opens Accidental-Click-Proof Jump Dialog — never seeks on stray tap!)
            Card(
                onClick = rememberDebouncedClick {
                    if (displayedDurationMs > 0L) showJumpDialog = true
                },
                colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
                border = BorderStroke(2.dp, EldeColors.CardBorder),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                isPodcast -> "Episode Progress"
                                chapters.size > 1 -> "Book Progress"
                                else -> "Progress"
                            },
                            color = EldeColors.Navy,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$displayedPercent%",
                            color = EldeColors.Navy,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { displayedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        color = EldeColors.Navy,
                        trackColor = EldeColors.NavyLight
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = SleepTimerSchedule.formatDuration(displayedPositionMs),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = EldeColors.TextPrimary
                        )
                        Text(
                            text = if (displayedDurationMs > 0L) {
                                val rem = (displayedDurationMs - displayedPositionMs).coerceAtLeast(0L)
                                "${SleepTimerSchedule.formatDuration(rem)} left"
                            } else {
                                ""
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EldeColors.TextSecondary
                        )
                    }
                    if (!isPodcast && chapters.size > 1 && playbackState.chapterDurationMs > 0L) {
                        Text(
                            text = "This chapter: ${SleepTimerSchedule.formatDuration(playbackState.positionInChapterMs)} • ${SleepTimerSchedule.formatDuration(remainingInChapterMs)} left",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = EldeColors.TextSecondary
                        )
                    }
                    if (displayedDurationMs > 0L) {
                        Spacer(Modifier.height(2.dp))
                        BigOutlinedButton(
                            text = "Jump to Another Spot",
                            icon = Icons.Rounded.FastForward,
                            height = 68.dp,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showJumpDialog = true }
                        )
                    }
                }
            }

            // Accidental-Click-Proof Chapter / Episode Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BigOutlinedButton(
                    text = when {
                        isPodcast -> "Restart Ep."
                        chapters.size > 1 -> "Restart Ch."
                        else -> "Start Over"
                    },
                    icon = Icons.Rounded.Replay,
                    height = 76.dp,
                    modifier = Modifier.weight(1f),
                    onClick = { pendingChapterAction = PendingChapterAction.RestartCurrent }
                )
                if (chapters.size > 1) {
                    BigOutlinedButton(
                        text = if (isPodcast) "Next Ep." else "Next Ch.",
                        icon = Icons.Rounded.SkipNext,
                        height = 76.dp,
                        enabled = hasNextChapter,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (hasNextChapter) {
                                pendingChapterAction = PendingChapterAction.JumpToChapter(
                                    index = playbackState.chapterIndex + 1,
                                    title = nextChapterTitle
                                )
                            }
                        }
                    )
                }
            }

            // Inline Chapters / Episodes List — only shown when the book/podcast has multiple sections!
            if (chapters.size > 1) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
                    border = BorderStroke(2.dp, EldeColors.CardBorder),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isPodcast) "Episodes (${chapters.size})" else "Chapters (${chapters.size})",
                                color = EldeColors.Navy,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (chapters.size > 6) {
                                OutlinedButton(
                                    onClick = rememberDebouncedClick(onClick = onOpenFullChapters),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(2.dp, EldeColors.Navy),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color.White,
                                        contentColor = EldeColors.Navy
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                        contentDescription = null,
                                        tint = EldeColors.Navy,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Full List",
                                        color = EldeColors.Navy,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        chapters.forEachIndexed { index, chapter ->
                            val isCurrent = index == playbackState.chapterIndex
                            val safeSelect = rememberDebouncedClick {
                                pendingChapterAction = if (isCurrent) {
                                    PendingChapterAction.RestartCurrent
                                } else {
                                    PendingChapterAction.JumpToChapter(index, chapter.title)
                                }
                            }
                            Card(
                                onClick = safeSelect,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrent) EldeColors.NavyLight else EldeColors.Background
                                ),
                                border = BorderStroke(
                                    width = if (isCurrent) 2.5.dp else 1.5.dp,
                                    color = if (isCurrent) EldeColors.Navy else EldeColors.CardBorder
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (!isPodcast || isCurrent) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (!isPodcast) {
                                                    Text(
                                                        text = "Chapter ${index + 1}",
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = EldeColors.Navy
                                                    )
                                                }
                                                if (isCurrent) {
                                                    if (!isPodcast) Spacer(Modifier.width(8.dp))
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                                        contentDescription = if (isPodcast) "Current episode" else "Current chapter",
                                                        tint = EldeColors.PlayGreen,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = "NOW PLAYING",
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = EldeColors.PlayGreen
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                        }
                                        Text(
                                            text = chapter.title,
                                            fontSize = 19.sp,
                                            lineHeight = 24.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = EldeColors.TextPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (chapter.durationMs > 0L) {
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = SleepTimerSchedule.formatDuration(chapter.durationMs),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = EldeColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    // Accidental-Click-Proof Progress Jump Dialog
    if (showJumpDialog && displayedDurationMs > 0L) {
        ProgressJumpDialog(
            currentOverallMs = displayedPositionMs,
            totalDurationMs = displayedDurationMs,
            chapters = if (isPodcast) emptyList() else chapters,
            isMultiFile = playbackState.isMultiFile,
            onConfirmJump = { targetMs ->
                showJumpDialog = false
                if (isPodcast) {
                    onJumpToPositionInCurrentChapter(targetMs)
                } else {
                    onJumpToOverallPosition(targetMs)
                }
            },
            onDismiss = { showJumpDialog = false }
        )
    }

    // Accidental-Click-Proof Chapter / Episode Confirmation Dialog
    when (val action = pendingChapterAction) {
        is PendingChapterAction.RestartCurrent -> {
            SafeConfirmDialog(
                title = when {
                    isPodcast -> "Restart This Episode?"
                    chapters.size > 1 -> "Restart This Chapter?"
                    else -> "Start From Beginning?"
                },
                message = when {
                    isPodcast -> "Go back to the start of \"${playbackState.chapterTitle}\"? You can always tap \"Return Back\" afterward if you change your mind."
                    chapters.size > 1 -> "Go back to the start of \"${playbackState.chapterTitle}\"? You can always tap \"Return Back\" afterward if you change your mind."
                    else -> "Go back to the very beginning (0:00)? You can always tap \"Return Back\" afterward if you change your mind."
                },
                confirmText = when {
                    isPodcast -> "Yes, Restart Episode"
                    chapters.size > 1 -> "Yes, Restart Chapter"
                    else -> "Yes, Start Over"
                },
                onConfirm = {
                    pendingChapterAction = null
                    onRestartChapter()
                },
                onDismiss = { pendingChapterAction = null }
            )
        }
        is PendingChapterAction.JumpToChapter -> {
            SafeConfirmDialog(
                title = if (isPodcast) "Play \"${action.title}\"?" else "Jump to Chapter ${action.index + 1}?",
                message = if (isPodcast) {
                    "Switch to this episode? Your current spot will be saved so you can return to it with one tap."
                } else {
                    "Switch to \"${action.title}\"? Your current spot will be saved so you can return to it with one tap."
                },
                confirmText = if (isPodcast) "Yes, Play Episode" else "Yes, Play Chapter ${action.index + 1}",
                onConfirm = {
                    pendingChapterAction = null
                    onSelectChapter(action.index)
                },
                onDismiss = { pendingChapterAction = null }
            )
        }
        null -> Unit
    }
}

@Composable
private fun ProgressJumpDialog(
    currentOverallMs: Long,
    totalDurationMs: Long,
    chapters: List<ChapterEntity>,
    isMultiFile: Boolean,
    onConfirmJump: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMs by remember { mutableLongStateOf(currentOverallMs.coerceIn(0L, totalDurationMs)) }
    val selectedPercent = if (totalDurationMs > 0L) {
        ((selectedMs.toFloat() / totalDurationMs.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    } else {
        0
    }
    val currentPercent = if (totalDurationMs > 0L) {
        ((currentOverallMs.toFloat() / totalDurationMs.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    } else {
        0
    }

    val previewTarget = remember(selectedMs, chapters, isMultiFile, totalDurationMs) {
        BookProgressLocator.resolveOverallPosition(
            chapters = chapters,
            isMultiFile = isMultiFile,
            storedBookDurationMs = totalDurationMs,
            targetOverallMs = selectedMs
        )
    }

    val safeConfirm = rememberDebouncedClick { onConfirmJump(selectedMs) }
    val safeDismiss = rememberDebouncedClick(onClick = onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(3.dp, EldeColors.Navy),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Jump to Another Spot",
                    color = EldeColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Currently at ${SleepTimerSchedule.formatDuration(currentOverallMs)} ($currentPercent%). Nothing moves until you tap \"Jump Here\".",
                    color = EldeColors.TextSecondary,
                    fontSize = 17.sp,
                    lineHeight = 23.sp
                )

                // Clear Preview Box
                Card(
                    colors = CardDefaults.cardColors(containerColor = EldeColors.NavyLight),
                    border = BorderStroke(2.dp, EldeColors.Navy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "New spot: ${SleepTimerSchedule.formatDuration(selectedMs)} ($selectedPercent%)",
                            color = EldeColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (chapters.size > 1 && previewTarget.chapterTitle.isNotBlank()) {
                            Text(
                                text = "Chapter ${previewTarget.chapterIndex + 1}: ${previewTarget.chapterTitle}",
                                color = EldeColors.Navy,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Slider for visual selection (does not affect live playback until confirmed!)
                Slider(
                    value = selectedMs.toFloat(),
                    onValueChange = { selectedMs = it.roundToLong().coerceIn(0L, totalDurationMs) },
                    valueRange = 0f..totalDurationMs.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = EldeColors.Navy,
                        activeTrackColor = EldeColors.Navy,
                        inactiveTrackColor = EldeColors.NavyLight
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Big Fine-Tuning Time Stepper Buttons (-10m, -5m, +5m, +10m)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(-10 to "-10m", -5 to "-5m", 5 to "+5m", 10 to "+10m").forEach { (mins, label) ->
                        OutlinedButton(
                            onClick = {
                                selectedMs = (selectedMs + mins * 60_000L).coerceIn(0L, totalDurationMs)
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(2.dp, EldeColors.Navy),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White,
                                contentColor = EldeColors.Navy
                            ),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                        ) {
                            Text(
                                text = label,
                                color = EldeColors.Navy,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Big Confirm & Cancel Buttons
                Button(
                    onClick = safeConfirm,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EldeColors.PlayGreen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                ) {
                    Text(
                        text = "Jump to ${SleepTimerSchedule.formatDuration(selectedMs)} ($selectedPercent%)",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = safeDismiss,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.5.dp, EldeColors.Navy),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = EldeColors.Navy
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                ) {
                    Text(
                        text = "Cancel (Stay Here)",
                        color = EldeColors.Navy,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
