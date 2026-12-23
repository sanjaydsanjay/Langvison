package com.linguavision.ai.feature.tools

import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PremiumLockChip
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.components.TopBarWithBack
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.StatusError
import com.linguavision.ai.core.designsystem.theme.StatusWarning
import com.linguavision.ai.domain.model.AudioFormat
import com.linguavision.ai.domain.model.AudioTrackType
import com.linguavision.ai.domain.model.SocialPlatform
import com.linguavision.ai.feature.entry.LinguaTextField

// Screen 17: Audio Extraction
@Composable
fun AudioExtractionScreen(
    onBack: () -> Unit,
    onOpenSubscription: (String) -> Unit
) {
    var selectedFileName by rememberSaveable { mutableStateOf<String?>(null) }
    var trackType by rememberSaveable { mutableStateOf(AudioTrackType.ORIGINAL) }
    var selectedFormat by rememberSaveable { mutableStateOf(AudioFormat.MP3) }
    var targetLang by rememberSaveable { mutableStateOf("kn") }
    var statusMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            selectedFileName = uri.lastPathSegment?.substringAfterLast('/') ?: "selected_video.mp4"
            statusMessage = null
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
            item {
                PreviewModeBanner("UI Preview Mode — Real FFmpeg & Demucs extraction run on the backend in Phases 2/3.")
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
                            onClick = { trackType = option; statusMessage = null }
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
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = {
                                if (!fmt.isStandard) {
                                    onOpenSubscription("${fmt.label} audio export")
                                } else {
                                    selectedFormat = fmt
                                }
                            },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(fmt.label)
                                    if (!fmt.isStandard) {
                                        Spacer(Modifier.width(4.dp))
                                        Text("★", color = AccentCyanBright)
                                    }
                                }
                            }
                        )
                    }
                }
            }
            if (statusMessage != null) {
                item {
                    GlassCard {
                        Text(statusMessage!!, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                GradientPrimaryButton(
                    text = "Extract ${selectedFormat.label} (Preview)",
                    enabled = selectedFileName != null,
                    onClick = {
                        statusMessage = "Configured: ${trackType.label} → ${selectedFormat.label}. " +
                            "Real FFmpeg/Demucs execution connects in Phase 2/3."
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// Screen 18: Social Media Video Downloader (Authorized Sources Only)
@Composable
fun SocialDownloaderScreen(
    onBack: () -> Unit,
    onSendToWorkflow: () -> Unit
) {
    var platform by rememberSaveable { mutableStateOf(SocialPlatform.DIRECT) }
    var urlText by rememberSaveable { mutableStateOf("") }
    var feedbackMsg by rememberSaveable { mutableStateOf<String?>(null) }
    var isError by rememberSaveable { mutableStateOf(false) }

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
                            onClick = { platform = p; feedbackMsg = null },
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
                    onValueChange = { urlText = it; feedbackMsg = null; isError = false },
                    label = "https://...",
                    leadingIcon = Icons.Rounded.Link
                )
            }
            item {
                GradientPrimaryButton(
                    text = "Validate URL & Check Formats (Preview)",
                    leadingIcon = Icons.Rounded.CloudDownload,
                    onClick = {
                        val trimmed = urlText.trim()
                        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
                            isError = true
                            feedbackMsg = "Enter a valid HTTP/HTTPS URL."
                        } else if (platform != SocialPlatform.DIRECT) {
                            isError = false
                            feedbackMsg = "${platform.label} official API adapter is not configured yet. " +
                                "Protected platform URLs are rejected server-side. Configure official OAuth/API credentials in backend Phase 2."
                        } else {
                            isError = false
                            feedbackMsg = "URL syntax valid. Server-side SSRF check & format inspection connect in Phase 2 (worker-downloads)."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (feedbackMsg != null) {
                item {
                    GlassCard {
                        Text(
                            text = feedbackMsg!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isError) StatusError else AccentCyanBright
                        )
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
