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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elderadio.app.media.PlaybackState
import com.elderadio.app.media.SleepTimerSchedule

@Composable
fun PlayerScreen(
    playbackState: PlaybackState,
    onBackToLibrary: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onOpenChapters: () -> Unit,
    onResetSleepTimer: () -> Unit,
    onDismissError: () -> Unit
) {
    val safeBack = rememberDebouncedClick(onClick = onBackToLibrary)
    val safePlayPause = rememberDebouncedClick(debounceMs = 450L, onClick = onTogglePlayPause)
    val safeResetSleep = rememberDebouncedClick(onClick = onResetSleepTimer)

    val chapterProgress = if (playbackState.chapterDurationMs > 0L) {
        (playbackState.positionInChapterMs.toFloat() / playbackState.chapterDurationMs.toFloat())
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    val remainingInChapterMs = (playbackState.chapterDurationMs - playbackState.positionInChapterMs)
        .coerceAtLeast(0L)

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
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier.height(64.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "All Books",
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
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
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
                            colors = ButtonDefaults.buttonColors(containerColor = EldeColors.ErrorText),
                            modifier = Modifier.height(54.dp)
                        ) {
                            Text("OK", fontSize = 18.sp, fontWeight = FontWeight.Bold)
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
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BookCoverArt(
                        coverImagePath = playbackState.coverImagePath,
                        title = playbackState.bookTitle,
                        size = 96.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playbackState.bookTitle,
                            fontSize = 23.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = EldeColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = playbackState.chapterTitle,
                            fontSize = 19.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EldeColors.Navy,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (playbackState.chapterCount > 1) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Chapter ${playbackState.chapterIndex + 1} of ${playbackState.chapterCount}",
                                fontSize = 16.sp,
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
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Clear Non-Fiddly Progress Display
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { chapterProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(7.dp)),
                    color = EldeColors.Navy,
                    trackColor = EldeColors.NavyLight
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = SleepTimerSchedule.formatDuration(playbackState.positionInChapterMs),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = EldeColors.TextPrimary
                    )
                    Text(
                        text = if (playbackState.chapterDurationMs > 0L) {
                            "${SleepTimerSchedule.formatDuration(remainingInChapterMs)} left"
                        } else {
                            ""
                        },
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EldeColors.TextSecondary
                    )
                }
            }

            // GIANT Play / Pause Hero Button (impossible to miss even with shaking hands)
            Button(
                onClick = safePlayPause,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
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
                    modifier = Modifier.size(54.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = if (playbackState.isPlaying) "PAUSE" else "PLAY",
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            // Widely Spaced Back 30s / Forward 30s Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                BigOutlinedButton(
                    text = "Back 30s",
                    icon = Icons.Rounded.Replay30,
                    height = 84.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onSkipBackward
                )
                BigOutlinedButton(
                    text = "Fwd 30s",
                    icon = Icons.Rounded.Forward30,
                    height = 84.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onSkipForward
                )
            }

            // Large Choose Chapter Button
            if (playbackState.chapterCount > 1) {
                BigSolidButton(
                    text = "Choose Chapter (${playbackState.chapterIndex + 1} of ${playbackState.chapterCount})",
                    icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                    containerColor = EldeColors.Navy,
                    height = 84.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenChapters
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
