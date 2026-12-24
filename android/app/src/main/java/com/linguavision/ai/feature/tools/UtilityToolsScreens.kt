package com.linguavision.ai.feature.tools

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PremiumLockChip
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.SecondaryOutlineButton
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.components.TopBarWithBack
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.StatusError
import com.linguavision.ai.core.designsystem.theme.StatusWarning
import com.linguavision.ai.domain.model.AudioFormat
import com.linguavision.ai.domain.model.AudioTrackType
import com.linguavision.ai.domain.model.PlanConfig
import com.linguavision.ai.domain.model.SocialPlatform
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.feature.entry.LinguaTextField

// Screen 17: Audio Extraction
@Composable
fun AudioExtractionScreen(
    activePlan: PlanConfig = PreviewCatalog.freePlan,
    uiState: AudioToolUiState = AudioToolUiState(),
    isLiveReady: Boolean = false,
    onExtract: (String, String, String, Long, AudioTrackType, String?, AudioFormat) -> Unit = { _, _, _, _, _, _, _ -> },
    onSaveAudio: () -> Unit = {},
    onClearMessages: () -> Unit = {},
    onBack: () -> Unit,
    onOpenSubscription: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedUri by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFileName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMime by rememberSaveable { mutableStateOf("video/mp4") }
    var selectedSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    var trackType by rememberSaveable { mutableStateOf(AudioTrackType.ORIGINAL) }
    var selectedFormat by rememberSaveable { mutableStateOf(AudioFormat.MP3) }
    var targetLang by rememberSaveable { mutableStateOf("kn") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "selected_video.mp4"
            var size = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
            selectedUri = uri.toString()
            selectedFileName = name
            selectedMime = context.contentResolver.getType(uri) ?: "video/mp4"
            selectedSizeBytes = size
            onClearMessages()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
    ) {
        TopBarWithBack(
            title = "Audio Extraction",
            subtitle = "MP3 · WAV · M4A · AAC",
            onBack = onBack
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!isLiveReady) {
                item {
                    PreviewModeBanner("UI Preview Mode — Sign in with Supabase Auth and disable UI_PREVIEW_MODE to run live FFmpeg extraction.")
                }
            }
            item {
                GlassCard(onClick = { picker.launch(arrayOf("video/*")) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AudioFile, null, tint = AccentCyanBright)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedFileName ?: "Select an Authorized Video", style = MaterialTheme.typography.titleMedium)
                            Text("Tap to choose local video from mobile storage", style = MaterialTheme.typography.bodyMedium)
                        }
                        StatusPill(if (selectedFileName != null) "Selected" else "Pick", color = AccentCyan)
                    }
                }
            }
            item {
                Text("Audio Track Source", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioTrackType.entries.forEach { option ->
                        GlassCard(
                            selected = trackType == option,
                            onClick = { trackType = option; onClearMessages() }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(option.label, style = MaterialTheme.typography.titleMedium)
                                    Text(option.subtitle, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (option == AudioTrackType.SEPARATED_VOCALS) {
                                    PremiumLockChip()
                                }
                            }
                        }
                    }
                }
            }
            if (trackType == AudioTrackType.TRANSLATED) {
                item {
                    LinguaTextField(
                        value = targetLang,
                        onValueChange = { targetLang = it },
                        label = "Target translated speech code (e.g., kn, hi, ta, en)"
                    )
                }
            }
            item {
                Text("Output Format", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AudioFormat.entries.forEach { fmt ->
                        val allowed = fmt in activePlan.allowedAudioFormats
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = {
                                if (!allowed) {
                                    onOpenSubscription("${fmt.label} audio export")
                                } else {
                                    selectedFormat = fmt
                                }
                            },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(fmt.label)
                                    if (!allowed) {
                                        Spacer(Modifier.width(4.dp))
                                        Text("★", color = AccentCyanBright)
                                    }
                                }
                            }
                        )
                    }
                }
            }
            if (!uiState.errorMessage.isNullOrBlank()) {
                item {
                    GlassCard {
                        Text(uiState.errorMessage, style = MaterialTheme.typography.bodyMedium, color = StatusError)
                    }
                }
            }
            if (!uiState.statusMessage.isNullOrBlank()) {
                item {
                    GlassCard {
                        Text(uiState.statusMessage, style = MaterialTheme.typography.bodyMedium, color = AccentCyanBright)
                    }
                }
            }
            item {
                GradientPrimaryButton(
                    text = when {
                        uiState.isBusy -> "Working..."
                        isLiveReady -> "Extract ${selectedFormat.label}"
                        else -> "Extract ${selectedFormat.label} (Preview)"
                    },
                    enabled = selectedUri != null && !uiState.isBusy,
                    onClick = {
                        onExtract(
                            selectedUri.orEmpty(),
                            selectedFileName ?: "video.mp4",
                            selectedMime,
                            selectedSizeBytes,
                            trackType,
                            targetLang,
                            selectedFormat
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (uiState.exportResult?.downloadUrl != null) {
                item {
                    SecondaryOutlineButton(
                        text = "Save ${uiState.exportResult.format.uppercase()} to Device",
                        enabled = !uiState.isBusy,
                        onClick = onSaveAudio,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// Screen 18: Social Media Video Downloader (Authorized Sources Only)
@Composable
fun SocialDownloaderScreen(
    uiState: DownloaderToolUiState = DownloaderToolUiState(),
    isLiveReady: Boolean = false,
    onInspect: (SocialPlatform, String) -> Unit = { _, _ -> },
    onStartDownload: (String, String) -> Unit = { _, _ -> },
    onSaveToDevice: () -> Unit = {},
    onBack: () -> Unit,
    onSendToWorkflow: () -> Unit
) {
    var platform by rememberSaveable { mutableStateOf(SocialPlatform.DIRECT) }
    var urlText by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
    ) {
        TopBarWithBack(
            title = "Authorized Downloader",
            subtitle = "Official APIs & permitted media only",
            onBack = onBack
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = StatusWarning)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Strictly uses official APIs, creator-authorized media, and direct permitted URLs. " +
                                "DRM-protected or platform-restricted streams are never bypassed.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            item {
                Text("1. Select Source Platform", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SocialPlatform.entries.forEach { p ->
                        FilterChip(
                            selected = platform == p,
                            onClick = { platform = p },
                            label = { Text(p.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(platform.notice, style = MaterialTheme.typography.labelMedium, color = AccentCyanBright)
            }
            item {
                Text("2. Paste Authorized Video URL", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LinguaTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    label = "https://...",
                    leadingIcon = Icons.Rounded.Link
                )
            }
            item {
                GradientPrimaryButton(
                    text = when {
                        uiState.isBusy -> "Checking..."
                        isLiveReady -> "Validate URL & Check Formats"
                        else -> "Validate URL & Check Formats (Preview)"
                    },
                    enabled = !uiState.isBusy,
                    leadingIcon = Icons.Rounded.CloudDownload,
                    onClick = { onInspect(platform, urlText) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (uiState.inspected != null) {
                items(uiState.inspected.formats) { fmt ->
                    GlassCard(onClick = { onStartDownload(fmt.formatId, fmt.quality) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("${fmt.quality} · ${fmt.container.uppercase()}", style = MaterialTheme.typography.titleMedium)
                                Text(fmt.formatId, style = MaterialTheme.typography.labelSmall)
                            }
                            StatusPill("Download", color = AccentCyan)
                        }
                    }
                }
            }
            if (uiState.activeJob?.downloadUrl != null) {
                item {
                    GradientPrimaryButton(
                        text = "Save Downloaded Video to Device",
                        enabled = !uiState.isBusy,
                        leadingIcon = Icons.Rounded.Download,
                        onClick = onSaveToDevice,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (!uiState.errorMessage.isNullOrBlank()) {
                item {
                    GlassCard {
                        Text(uiState.errorMessage, style = MaterialTheme.typography.bodyMedium, color = StatusError)
                    }
                }
            }
            if (!uiState.statusMessage.isNullOrBlank()) {
                item {
                    GlassCard {
                        Text(uiState.statusMessage, style = MaterialTheme.typography.bodyMedium, color = AccentCyanBright)
                    }
                }
            }
            item {
                GlassCard(onClick = onSendToWorkflow) {
                    Text("Translate an Authorized Video Instead?", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Jump directly into the 10-step translation & subtitle workflow.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
