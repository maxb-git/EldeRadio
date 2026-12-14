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
    onSaveDriveConfig: (folderId: String, apiKey: String) -> Unit,
    onSaveSyncPrefs: (wifiOnly: Boolean, deleteRemoved: Boolean) -> Unit,
    onSaveSleepTimer: (enabled: Boolean, startMin: Int, endMin: Int, durationMin: Int) -> Unit,
    onSaveGitHubConfig: (repo: String, token: String) -> Unit,
    onTriggerSyncNow: () -> Unit,
    onCheckUpdateNow: () -> Unit,
    onInstallUpdate: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var folderId by remember { mutableStateOf(settings.driveFolderId) }
    var apiKey by remember { mutableStateOf(settings.driveApiKey) }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnlySync) }
    var deleteRemoved by remember { mutableStateOf(settings.deleteRemovedBooks) }

    var sleepEnabled by remember { mutableStateOf(settings.sleepTimerEnabled) }
    var sleepStartMin by remember { mutableIntStateOf(settings.sleepWindowStartMinutes) }
    var sleepEndMin by remember { mutableIntStateOf(settings.sleepWindowEndMinutes) }
    var sleepDurationMin by remember { mutableIntStateOf(settings.sleepDurationMinutes) }

    var githubRepo by remember { mutableStateOf(settings.githubRepo) }
    var githubToken by remember { mutableStateOf(settings.githubToken) }

    var savedBanner by remember { mutableStateOf("") }
    var canInstallUnknownApps by remember { mutableStateOf(ApkInstaller.canRequestPackageInstalls(context)) }

    // Refresh install permission status whenever returning from Android Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canInstallUnknownApps = ApkInstaller.canRequestPackageInstalls(context)
    }

    LaunchedEffect(settings.driveFolderId, settings.driveApiKey) {
        if (folderId.isBlank() && settings.driveFolderId.isNotBlank()) folderId = settings.driveFolderId
        if (apiKey.isBlank() && settings.driveApiKey.isNotBlank()) apiKey = settings.driveApiKey
    }

    val lastSyncFormatted = remember(settings.lastSyncTimestampMs) {
        if (settings.lastSyncTimestampMs <= 0L) {
            "Never"
        } else {
            SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(settings.lastSyncTimestampMs))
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
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Done", fontSize = 18.sp, fontWeight = FontWeight.Bold)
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = EldeColors.PlayGreen)
                        Spacer(Modifier.width(8.dp))
                        Text(savedBanner, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = EldeColors.Navy)
                    }
                }
            }

            // 1. Google Drive Sync Section
            SectionCard(title = "1. Google Drive Sync (Zero-Login)") {
                Text(
                    text = "Share your Drive audiobooks folder as \"Anyone with the link -> Viewer\" and paste either the folder URL or Folder ID below.",
                    fontSize = 14.sp,
                    color = EldeColors.TextSecondary
                )
                OutlinedTextField(
                    value = folderId,
                    onValueChange = { folderId = it },
                    label = { Text("Google Drive Folder URL or ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Google Cloud Drive API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                ToggleRow(
                    title = "Daily sync on Wi-Fi only",
                    subtitle = "Saves mobile data for large audiobooks",
                    checked = wifiOnly,
                    onCheckedChange = {
                        wifiOnly = it
                        onSaveSyncPrefs(wifiOnly, deleteRemoved)
                    }
                )
                ToggleRow(
                    title = "Delete books removed from Drive",
                    subtitle = "Frees up phone storage automatically",
                    checked = deleteRemoved,
                    onCheckedChange = {
                        deleteRemoved = it
                        onSaveSyncPrefs(wifiOnly, deleteRemoved)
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
                        colors = ButtonDefaults.buttonColors(containerColor = EldeColors.Navy),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Text("Save Drive", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            onSaveDriveConfig(folderId, apiKey)
                            onTriggerSyncNow()
                        },
                        enabled = !syncProgress.isSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = EldeColors.PlayGreen),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (syncProgress.isSyncing) "Syncing..." else "Sync Now", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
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

            // 2. Auto-Engaging Night Sleep Timer Section
            SectionCard(title = "2. Auto-Engaging Night Sleep Timer") {
                ToggleRow(
                    title = "Enable automatic night sleep timer",
                    subtitle = "Automatically stops playback during night hours",
                    checked = sleepEnabled,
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
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presets.forEach { mins ->
                        FilterChip(
                            selected = sleepDurationMin == mins,
                            onClick = { sleepDurationMin = mins },
                            label = { Text("$mins min", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }

                Button(
                    onClick = {
                        onSaveSleepTimer(sleepEnabled, sleepStartMin, sleepEndMin, sleepDurationMin)
                        savedBanner = "Sleep timer saved (${SleepTimerSchedule.formatMinutesOfDay(sleepStartMin)} - ${SleepTimerSchedule.formatMinutesOfDay(sleepEndMin)}, $sleepDurationMin min)."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EldeColors.Navy),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text("Save Sleep Timer", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 3. Built-in GitHub Releases Updater Section
            SectionCard(title = "3. Automatic App Updates (GitHub)") {
                Text(
                    text = "Installed version: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EldeColors.Navy
                )

                // Unknown Apps Install permission checker (toggle once in person!)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (canInstallUnknownApps) EldeColors.NavyLight else EldeColors.UpdateBg
                    ),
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
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open Android Permission Setting")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = { githubRepo = it },
                    label = { Text("GitHub Repo (owner/repo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = githubToken,
                    onValueChange = { githubToken = it },
                    label = { Text("GitHub Token (leave blank for Public repo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveGitHubConfig(githubRepo, githubToken)
                            savedBanner = "GitHub updater settings saved."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EldeColors.Navy),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Text("Save GitHub", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            onSaveGitHubConfig(githubRepo, githubToken)
                            onCheckUpdateNow()
                        },
                        enabled = !isCheckingUpdate,
                        colors = ButtonDefaults.buttonColors(containerColor = EldeColors.PlayGreen),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isCheckingUpdate) "Checking..." else "Check Now", fontSize = 16.sp, fontWeight = FontWeight.Bold)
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
                        colors = ButtonDefaults.buttonColors(containerColor = EldeColors.UpdateButton),
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                    ) {
                        Text(
                            text = "Install Downloaded Update (v${settings.pendingUpdateVersionName})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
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
        border = BorderStroke(1.5.dp, EldeColors.CardBorder),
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
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = EldeColors.TextPrimary)
            Text(subtitle, fontSize = 13.sp, color = EldeColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
                Icon(Icons.Rounded.Remove, contentDescription = "30 minutes earlier")
            }
            Text(
                text = SleepTimerSchedule.formatMinutesOfDay(minutesOfDay),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = EldeColors.Navy,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            IconButton(onClick = { onChange(Math.floorMod(minutesOfDay + 30, 24 * 60)) }) {
                Icon(Icons.Rounded.Add, contentDescription = "30 minutes later")
            }
        }
    }
}
