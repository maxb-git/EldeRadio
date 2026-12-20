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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elderadio.app.data.ChapterEntity
import com.elderadio.app.media.SleepTimerSchedule

@Composable
fun ChapterListScreen(
    bookTitle: String,
    isPodcast: Boolean = false,
    chapters: List<ChapterEntity>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onBack: () -> Unit
) {
    val safeBack = rememberDebouncedClick(onClick = onBack)
    val listState = rememberLazyListState()
    var pendingChapter by remember { mutableStateOf<Pair<Int, String>?>(null) }

    LaunchedEffect(currentChapterIndex, chapters.size) {
        if (currentChapterIndex in chapters.indices) {
            listState.scrollToItem((currentChapterIndex - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EldeColors.Background)
            .navigationBarsPadding()
    ) {
        Surface(
            color = EldeColors.Navy,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        text = if (isPodcast) "Back to Podcast" else "Back to Book",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${if (isPodcast) "Episodes" else "Chapters"} — $bookTitle",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(chapters, key = { idx, ch -> "${ch.id}_$idx" }) { index, chapter ->
                val isCurrent = index == currentChapterIndex
                val safeSelect = rememberDebouncedClick {
                    pendingChapter = index to chapter.title
                }

                Card(
                    onClick = safeSelect,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCurrent) EldeColors.NavyLight else EldeColors.Surface
                    ),
                    border = BorderStroke(
                        width = if (isCurrent) 3.dp else 2.dp,
                        color = if (isCurrent) EldeColors.Navy else EldeColors.CardBorder
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (!isPodcast || isCurrent) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isPodcast) {
                                        Text(
                                            text = "Chapter ${index + 1}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = EldeColors.Navy
                                        )
                                    }
                                    if (isCurrent) {
                                        if (!isPodcast) Spacer(Modifier.width(10.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = if (isPodcast) "Current episode" else "Current chapter",
                                            tint = EldeColors.PlayGreen,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "CURRENT",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = EldeColors.PlayGreen
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                            Text(
                                text = chapter.title,
                                fontSize = 21.sp,
                                lineHeight = 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = EldeColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (chapter.durationMs > 0L) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = SleepTimerSchedule.formatDuration(chapter.durationMs),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = EldeColors.TextSecondary
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    val chosen = pendingChapter
    if (chosen != null) {
        val (idx, title) = chosen
        SafeConfirmDialog(
            title = when {
                isPodcast && idx == currentChapterIndex -> "Restart \"$title\"?"
                isPodcast -> "Play \"$title\"?"
                idx == currentChapterIndex -> "Restart Chapter ${idx + 1}?"
                else -> "Jump to Chapter ${idx + 1}?"
            },
            message = "Play \"$title\" from the beginning? Your previous spot will be saved so you can return to it with one tap.",
            confirmText = if (isPodcast) "Yes, Play Episode" else "Yes, Play Chapter ${idx + 1}",
            onConfirm = {
                pendingChapter = null
                onSelectChapter(idx)
            },
            onDismiss = { pendingChapter = null }
        )
    }
}
