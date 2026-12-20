package com.elderadio.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.elderadio.app.BuildConfig
import com.elderadio.app.data.CaregiverSettings
import com.elderadio.app.media.SleepTimerSchedule
import com.elderadio.app.sync.SyncProgress
import com.elderadio.app.update.ApkInstaller
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaregiverScreen(
    settings: CaregiverSettings,
    syncProgress: SyncProgress,
    updateStatusMessage: String,
    isCheckingUpdate: Boolean,
    testerStatusMessage: String,
    isLinkingTester: Boolean,
    remoteProfileStatusMessage: String,
    isLinkingRemoteProfile: Boolean,
    onSaveDriveConfig: (folderId: String, apiKey: String) -> Unit,
    onSaveSyncPrefs: (wifiOnly: Boolean, deleteRemoved: Boolean) -> Unit,
    onSaveDailySyncTime: (hour: Int, minute: Int) -> Unit,
    onPairRemoteProfile: (portalUrl: String, profileId: String, syncCode: String) -> Unit,
    onSyncRemoteProfileNow: () -> Unit,
    onUnlinkRemoteProfile: () -> Unit,
    onAddPodcastFeed: (feedUrl: String, customTitle: String, maxEpisodes: Int) -> Unit,
    onRemovePodcastFeed: (feedId: String) -> Unit,
    onSaveSleepTimer: (enabled: Boolean, startMin: Int, endMin: Int, durationMin: Int) -> Unit,
    onSaveGitHubConfig: (repo: String, token: String, controlCentreUrl: String) -> Unit,
    onLinkPrivateTester: (controlCentreUrl: String, code: String) -> Unit,
    onUnlinkPrivateTester: () -> Unit,
    onTriggerSyncNow: () -> Unit,
    onRescanChapters: () -> Unit,
    onCheckUpdateNow: () -> Unit,
    onInstallUpdate: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var folderId by remember { mutableStateOf(settings.driveFolderId) }
    var apiKey by remember { mutableStateOf(settings.driveApiKey) }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnlySync) }
    var deleteRemoved by remember { mutableStateOf(settings.deleteRemovedBooks) }
    var dailySyncMinutes by remember { mutableIntStateOf(settings.dailySyncHour * 60 + settings.dailySyncMinute) }

    var remoteProfileId by remember { mutableStateOf(settings.remoteProfileId) }
    var remoteSyncCode by remember { mutableStateOf("") }

    var sleepEnabled by remember { mutableStateOf(settings.sleepTimerEnabled) }
    var sleepStartMin by remember { mutableIntStateOf(settings.sleepWindowStartMinutes) }
    var sleepEndMin by remember { mutableIntStateOf(settings.sleepWindowEndMinutes) }
    var sleepDurationMin by remember { mutableIntStateOf(settings.sleepDurationMinutes) }

    var githubRepo by remember { mutableStateOf(settings.githubRepo) }
    var githubToken by remember { mutableStateOf(settings.githubToken) }
    var controlCentreUrl by remember { mutableStateOf(settings.controlCentreUrl) }
    var adminTesterCode by remember { mutableStateOf("") }

    var newPodcastUrl by remember { mutableStateOf("") }
    var newPodcastTitle by remember { mutableStateOf("") }
    var newPodcastMaxEpisodes by remember { mutableIntStateOf(5) }

    var savedBanner by remember { mutableStateOf("") }
    var canInstallUnknownApps by remember { mutableStateOf(ApkInstaller.canRequestPackageInstalls(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canInstallUnknownApps = ApkInstaller.canRequestPackageInstalls(context)
    }

    LaunchedEffect(settings.driveFolderId, settings.driveApiKey, settings.controlCentreUrl) {
        if (folderId.isBlank() && settings.driveFolderId.isNotBlank()) folderId = settings.driveFolderId
        if (apiKey.isBlank() && settings.driveApiKey.isNotBlank()) apiKey = settings.driveApiKey
        if (controlCentreUrl.isBlank() && settings.controlCentreUrl.isNotBlank()) {
            controlCentreUrl = settings.controlCentreUrl
        }
    }

    val lastSyncFormatted = remember(settings.lastSyncTimestampMs) {
        if (settings.lastSyncTimestampMs <= 0L) {
            "Never"
        } else {
            SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(settings.lastSyncTimestampMs))
        }
    }

    val inputColors = eldeTextFieldColors()
    val chipColors = eldeChipColors()
    val switchColors = eldeSwitchColors()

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
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onBack,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.2f),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Done", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Caregiver Settings",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (savedBanner.isNotBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = EldeColors.NavyLight),
                    border = BorderStroke(1.5.dp, EldeColors.Navy),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = EldeColors.PlayGreen)
                        Spacer(Modifier.width(8.dp))
                        Text(savedBanner, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = EldeColors.TextPrimary)
                    }
                }
            }

            // 1. Google Drive Sync Section
            SectionCard(title = "1. Google Drive Sync (Zero-Login)") {
                Text(
                    text = "Share your Drive audiobooks folder as \"Anyone with the link -> Viewer\" and paste either the folder URL or Folder ID below.",
                    fontSize = 15.sp,
                    color = EldeColors.TextSecondary
                )
                OutlinedTextField(
                    value = folderId,
                    onValueChange = { folderId = it },
                    label = { Text("Google Drive Folder URL or ID") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Google Cloud Drive API Key") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )

                ToggleRow(
                    title = "Daily sync on Wi-Fi only",
                    subtitle = "Saves mobile data for large audiobooks",
                    checked = wifiOnly,
                    switchColors = switchColors,
                    onCheckedChange = {
                        wifiOnly = it
                        onSaveSyncPrefs(wifiOnly, deleteRemoved)
                    }
                )
                ToggleRow(
                    title = "Delete books removed from Drive",
                    subtitle = "Frees up phone storage automatically",
                    checked = deleteRemoved,
                    switchColors = switchColors,
                    onCheckedChange = {
                        deleteRemoved = it
                        onSaveSyncPrefs(wifiOnly, deleteRemoved)
                    }
                )

                TimeStepperRow(
                    label = "Nightly auto-sync time",
                    minutesOfDay = dailySyncMinutes,
                    onChange = { newMins ->
                        dailySyncMinutes = newMins
                        onSaveDailySyncTime(newMins / 60, newMins % 60)
                        savedBanner = "Nightly auto-sync set to ${SleepTimerSchedule.formatMinutesOfDay(newMins)}."
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveDriveConfig(folderId, apiKey)
                            onSaveSyncPrefs(wifiOnly, deleteRemoved)
                            savedBanner = "Google Drive settings saved."
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.Navy,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f).height(54.dp)
                    ) {
                        Text("Save Drive", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            onSaveDriveConfig(folderId, apiKey)
                            onTriggerSyncNow()
                        },
                        enabled = !syncProgress.isSyncing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.PlayGreen,
                            contentColor = Color.White,
                            disabledContainerColor = EldeColors.DisabledBg,
                            disabledContentColor = EldeColors.DisabledText
                        ),
                        modifier = Modifier.weight(1f).height(54.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CloudSync,
                            contentDescription = null,
                            tint = if (!syncProgress.isSyncing) Color.White else EldeColors.DisabledText,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (syncProgress.isSyncing) "Syncing..." else "Sync Now",
                            color = if (!syncProgress.isSyncing) Color.White else EldeColors.DisabledText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onRescanChapters()
                        savedBanner = "Re-scanning chapters for downloaded books..."
                    },
                    border = BorderStroke(2.dp, EldeColors.Navy),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = EldeColors.Navy
                    ),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = EldeColors.Navy, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Re-scan Chapters in Downloaded Books", color = EldeColors.Navy, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                Text(
                    text = "Last sync ($lastSyncFormatted): ${settings.lastSyncSummary}",
                    fontSize = 14.sp,
                    color = EldeColors.TextSecondary
                )
                if (syncProgress.isSyncing && syncProgress.statusMessage.isNotBlank()) {
                    Text(
                        text = syncProgress.statusMessage,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EldeColors.Navy
                    )
                }
            }

            // 2. Podcast Feeds (RSS) Section (Private Testing Feature!)
            SectionCard(title = "2. Podcast Feeds (RSS)") {
                Text(
                    text = "Add any podcast RSS link (such as BBC Radio 4's The Shipping Forecast). Each podcast appears on My Books just like a book, with its latest episodes ready to play.",
                    fontSize = 15.sp,
                    color = EldeColors.TextSecondary
                )

                Text(
                    text = "Quick presets:",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EldeColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = newPodcastUrl.contains("ShippingForecast", ignoreCase = true),
                        onClick = {
                            newPodcastUrl = "https://feeds.bbcsoundsrss.media/ShippingForecast.rss"
                            newPodcastTitle = "The Shipping Forecast"
                        },
                        colors = chipColors,
                        label = {
                            Text(
                                text = "+ BBC Shipping Forecast",
                                color = if (newPodcastUrl.contains("ShippingForecast", ignoreCase = true)) Color.White else EldeColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    )
                    FilterChip(
                        selected = newPodcastUrl.contains("p0cjyk2w", ignoreCase = true),
                        onClick = {
                            newPodcastUrl = "https://podcasts.files.bbci.co.uk/p0cjyk2w.rss"
                            newPodcastTitle = "The Sleeping Forecast"
                        },
                        colors = chipColors,
                        label = {
                            Text(
                                text = "+ BBC Sleeping Forecast",
                                color = if (newPodcastUrl.contains("p0cjyk2w", ignoreCase = true)) Color.White else EldeColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    )
                }

                OutlinedTextField(
                    value = newPodcastUrl,
                    onValueChange = { newPodcastUrl = it },
                    label = { Text("Podcast RSS Feed URL") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPodcastTitle,
                    onValueChange = { newPodcastTitle = it },
                    label = { Text("Display Name (optional — auto-detected from RSS)") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Keep latest episodes:",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EldeColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(3, 5, 10).forEach { count ->
                        val selected = newPodcastMaxEpisodes == count
                        FilterChip(
                            selected = selected,
                            onClick = { newPodcastMaxEpisodes = count },
                            colors = chipColors,
                            label = {
                                Text(
                                    text = "$count episodes",
                                    color = if (selected) Color.White else EldeColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                    }
                }

                Button(
                    onClick = {
                        onAddPodcastFeed(newPodcastUrl, newPodcastTitle, newPodcastMaxEpisodes)
                        savedBanner = "Podcast added! Downloading latest episodes in the background..."
                        newPodcastUrl = ""
                        newPodcastTitle = ""
                    },
                    enabled = newPodcastUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EldeColors.PlayGreen,
                        contentColor = Color.White,
                        disabledContainerColor = EldeColors.DisabledBg,
                        disabledContentColor = EldeColors.DisabledText
                    ),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Icon(
                        Icons.Rounded.Podcasts,
                        contentDescription = null,
                        tint = if (newPodcastUrl.isNotBlank()) Color.White else EldeColors.DisabledText,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Add Podcast & Download",
                        color = if (newPodcastUrl.isNotBlank()) Color.White else EldeColors.DisabledText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (settings.podcastFeeds.isNotEmpty()) {
                    Text(
                        text = "Subscribed podcasts (${settings.podcastFeeds.size}):",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = EldeColors.Navy
                    )
                    settings.podcastFeeds.forEach { feed ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = EldeColors.Background),
                            border = BorderStroke(1.5.dp, EldeColors.CardBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = feed.customTitle.ifBlank { feed.feedUrl },
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = EldeColors.TextPrimary
                                    )
                                    Text(
                                        text = "Latest ${feed.maxEpisodes} episodes • ${feed.feedUrl}",
                                        fontSize = 12.sp,
                                        color = EldeColors.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onRemovePodcastFeed(feed.id)
                                        savedBanner = "Podcast removed."
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Remove podcast",
                                        tint = EldeColors.ErrorText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Auto-Engaging Night Sleep Timer Section
            SectionCard(title = "3. Auto-Engaging Night Sleep Timer") {
                ToggleRow(
                    title = "Enable automatic night sleep timer",
                    subtitle = "Automatically stops playback during night hours",
                    checked = sleepEnabled,
                    switchColors = switchColors,
                    onCheckedChange = { sleepEnabled = it }
                )

                TimeStepperRow(
                    label = "Night starts at",
                    minutesOfDay = sleepStartMin,
                    onChange = { sleepStartMin = it }
                )
                TimeStepperRow(
                    label = "Night ends at",
                    minutesOfDay = sleepEndMin,
                    onChange = { sleepEndMin = it }
                )

                Text(
                    text = "Auto-stop after:",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EldeColors.TextPrimary
                )
                val presets = listOf(5, 10, 15, 20, 30, 45, 60)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { mins ->
                        val selected = sleepDurationMin == mins
                        FilterChip(
                            selected = selected,
                            onClick = { sleepDurationMin = mins },
                            colors = chipColors,
                            label = {
                                Text(
                                    text = "$mins min",
                                    color = if (selected) Color.White else EldeColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                    }
                }

                Button(
                    onClick = {
                        onSaveSleepTimer(sleepEnabled, sleepStartMin, sleepEndMin, sleepDurationMin)
                        savedBanner = "Sleep timer saved (${SleepTimerSchedule.formatMinutesOfDay(sleepStartMin)} - ${SleepTimerSchedule.formatMinutesOfDay(sleepEndMin)}, $sleepDurationMin min)."
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EldeColors.Navy,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Text("Save Sleep Timer", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 4. Built-in App Updates (Control Centre + GitHub Releases)
            SectionCard(title = "4. Automatic App Updates") {
                Text(
                    text = "Installed version: v${BuildConfig.VERSION_NAME} (Channel: ${if (settings.isPrivateTester) "Private Testing" else "Public"})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (settings.isPrivateTester) EldeColors.PauseAmber else EldeColors.Navy
                )

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (canInstallUnknownApps) EldeColors.NavyLight else EldeColors.UpdateBg
                    ),
                    border = BorderStroke(1.5.dp, if (canInstallUnknownApps) EldeColors.Navy else EldeColors.UpdateButton),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = if (canInstallUnknownApps) EldeColors.DoneGreen else EldeColors.UpdateButton
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (canInstallUnknownApps) {
                                    "In-app update permission: Granted"
                                } else {
                                    "Enable 'Install unknown apps' once so updates work with 1 tap"
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = EldeColors.TextPrimary
                            )
                        }
                        if (!canInstallUnknownApps) {
                            OutlinedButton(
                                onClick = { ApkInstaller.openUnknownSourcesSettings(context) },
                                border = BorderStroke(2.dp, EldeColors.UpdateButton),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.White,
                                    contentColor = EldeColors.UpdateText
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Open Android Permission Setting",
                                    color = EldeColors.UpdateText,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = controlCentreUrl,
                    onValueChange = { controlCentreUrl = it },
                    label = { Text("Vercel Control Centre URL (e.g. https://...vercel.app)") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = { githubRepo = it },
                    label = { Text("Fallback GitHub Repo (owner/repo)") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = githubToken,
                    onValueChange = { githubToken = it },
                    label = { Text("GitHub Token (leave blank for Public repo)") },
                    singleLine = true,
                    colors = inputColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveGitHubConfig(githubRepo, githubToken, controlCentreUrl)
                            savedBanner = "Update settings saved."
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.Navy,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f).height(54.dp)
                    ) {
                        Text("Save Updates", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            onSaveGitHubConfig(githubRepo, githubToken, controlCentreUrl)
                            onCheckUpdateNow()
                        },
                        enabled = !isCheckingUpdate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.PlayGreen,
                            contentColor = Color.White,
                            disabledContainerColor = EldeColors.DisabledBg,
                            disabledContentColor = EldeColors.DisabledText
                        ),
                        modifier = Modifier.weight(1f).height(54.dp)
                    ) {
                        Icon(
                            Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = if (!isCheckingUpdate) Color.White else EldeColors.DisabledText,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isCheckingUpdate) "Checking..." else "Check Now",
                            color = if (!isCheckingUpdate) Color.White else EldeColors.DisabledText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (updateStatusMessage.isNotBlank()) {
                    Text(
                        text = updateStatusMessage,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EldeColors.Navy
                    )
                }

                if (settings.hasPendingUpdate && File(settings.pendingUpdateApkPath).exists()) {
                    Button(
                        onClick = onInstallUpdate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.UpdateButton,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                    ) {
                        Text(
                            text = "Install Downloaded Update (v${settings.pendingUpdateVersionName})",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 5. Remote Caregiver Portal Link (lets family manage podcasts & settings remotely!)
            SectionCard(title = "5. Remote Caregiver Portal Link") {
                if (settings.isRemoteCaregiverLinked) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EldeColors.NavyLight),
                        border = BorderStroke(2.dp, EldeColors.PlayGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Linked: ${settings.remoteProfileName.ifBlank { settings.remoteProfileId }}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = EldeColors.PlayGreen
                            )
                            Text(
                                text = "Caregivers can remotely add podcasts, edit Google Drive, and change sleep timer & nightly sync settings from ${settings.controlCentreUrl}.",
                                fontSize = 14.sp,
                                color = EldeColors.TextPrimary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { onSyncRemoteProfileNow() },
                            enabled = !isLinkingRemoteProfile,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EldeColors.PlayGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) {
                            Text(
                                text = if (isLinkingRemoteProfile) "Syncing..." else "Pull Settings Now",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onUnlinkRemoteProfile()
                                savedBanner = "Unlinked from Remote Caregiver Portal."
                            },
                            border = BorderStroke(2.dp, EldeColors.ErrorText),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White,
                                contentColor = EldeColors.ErrorText
                            ),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) {
                            Text("Unlink Portal", color = EldeColors.ErrorText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Text(
                        text = "Pair this phone once with your Vercel Caregiver Portal so family members can add podcasts and adjust settings remotely without visiting.",
                        fontSize = 14.sp,
                        color = EldeColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = controlCentreUrl,
                        onValueChange = { controlCentreUrl = it },
                        label = { Text("Caregiver Portal URL (https://...vercel.app)") },
                        singleLine = true,
                        colors = inputColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = remoteProfileId,
                        onValueChange = { remoteProfileId = it },
                        label = { Text("Profile ID (e.g. grandma-s-phone)") },
                        singleLine = true,
                        colors = inputColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = remoteSyncCode,
                        onValueChange = { remoteSyncCode = it },
                        label = { Text("Profile Sync Key (from Portal)") },
                        singleLine = true,
                        colors = inputColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onPairRemoteProfile(controlCentreUrl, remoteProfileId, remoteSyncCode)
                        },
                        enabled = !isLinkingRemoteProfile && controlCentreUrl.isNotBlank() && remoteProfileId.isNotBlank() && remoteSyncCode.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.Navy,
                            contentColor = Color.White,
                            disabledContainerColor = EldeColors.DisabledBg,
                            disabledContentColor = EldeColors.DisabledText
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                    ) {
                        Text(
                            text = if (isLinkingRemoteProfile) "Linking..." else "Link to Caregiver Portal",
                            color = if (!isLinkingRemoteProfile && controlCentreUrl.isNotBlank() && remoteProfileId.isNotBlank() && remoteSyncCode.isNotBlank()) Color.White else EldeColors.DisabledText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (remoteProfileStatusMessage.isNotBlank()) {
                    Text(
                        text = remoteProfileStatusMessage,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EldeColors.Navy
                    )
                }
            }

            // 6. Admin / Private Tester Access (bottom of Caregiver Settings)
            SectionCard(title = "6. Admin / Private Tester Access") {
                if (settings.isPrivateTester) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EldeColors.UpdateBg),
                        border = BorderStroke(2.dp, EldeColors.PauseAmber),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Linked as Private Tester",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = EldeColors.PauseAmber
                            )
                            Text(
                                text = "This phone receives Private Testing builds from your Vercel Control Centre before they are promoted to Public.",
                                fontSize = 14.sp,
                                color = EldeColors.TextPrimary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { onCheckUpdateNow() },
                            enabled = !isCheckingUpdate,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EldeColors.PlayGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) {
                            Text(
                                text = if (isCheckingUpdate) "Checking..." else "Check Beta Update",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onUnlinkPrivateTester()
                                savedBanner = "Phone switched back to Public channel."
                            },
                            border = BorderStroke(2.dp, EldeColors.ErrorText),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White,
                                contentColor = EldeColors.ErrorText
                            ),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) {
                            Text("Unlink Tester", color = EldeColors.ErrorText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Text(
                        text = "Enter your Vercel Control Centre URL and long unguessable Private Tester Code to link this phone for early beta testing before changes go Public.",
                        fontSize = 14.sp,
                        color = EldeColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = controlCentreUrl,
                        onValueChange = { controlCentreUrl = it },
                        label = { Text("Control Centre URL") },
                        singleLine = true,
                        colors = inputColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adminTesterCode,
                        onValueChange = { adminTesterCode = it },
                        label = { Text("Admin / Private Tester Sign-In Code") },
                        singleLine = true,
                        colors = inputColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onLinkPrivateTester(controlCentreUrl, adminTesterCode)
                        },
                        enabled = !isLinkingTester && controlCentreUrl.isNotBlank() && adminTesterCode.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EldeColors.PauseAmber,
                            contentColor = Color.White,
                            disabledContainerColor = EldeColors.DisabledBg,
                            disabledContentColor = EldeColors.DisabledText
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                    ) {
                        Text(
                            text = if (isLinkingTester) "Verifying Code..." else "Link Phone as Private Tester",
                            color = if (!isLinkingTester && controlCentreUrl.isNotBlank() && adminTesterCode.isNotBlank()) Color.White else EldeColors.DisabledText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (testerStatusMessage.isNotBlank()) {
                    Text(
                        text = testerStatusMessage,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EldeColors.Navy
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = EldeColors.Surface),
        border = BorderStroke(2.dp, EldeColors.CardBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = EldeColors.Navy
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    switchColors: androidx.compose.material3.SwitchColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = EldeColors.TextPrimary)
            Text(subtitle, fontSize = 14.sp, color = EldeColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = switchColors)
    }
}

@Composable
private fun TimeStepperRow(
    label: String,
    minutesOfDay: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = EldeColors.TextPrimary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(Math.floorMod(minutesOfDay - 30, 24 * 60)) }) {
                Icon(Icons.Rounded.Remove, contentDescription = "30 minutes earlier", tint = EldeColors.Navy)
            }
            Text(
                text = SleepTimerSchedule.formatMinutesOfDay(minutesOfDay),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = EldeColors.Navy,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            IconButton(onClick = { onChange(Math.floorMod(minutesOfDay + 30, 24 * 60)) }) {
                Icon(Icons.Rounded.Add, contentDescription = "30 minutes later", tint = EldeColors.Navy)
            }
        }
    }
}
