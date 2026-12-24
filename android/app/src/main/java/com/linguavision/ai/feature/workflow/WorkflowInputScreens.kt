package com.linguavision.ai.feature.workflow

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoFile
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PremiumLockChip
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.SecondaryOutlineButton
import com.linguavision.ai.core.designsystem.components.StageStepper
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.components.TopBarWithBack
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.StatusError
import com.linguavision.ai.core.designsystem.theme.StatusSuccess
import com.linguavision.ai.core.designsystem.theme.StatusWarning
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.domain.model.VideoMetadataPreview
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.feature.entry.LinguaTextField
import com.linguavision.ai.navigation.LanguagePickerMode
import java.util.UUID

// Screen 6: Video Upload
@Composable
fun VideoUploadScreen(
    uiState: WorkflowUiState,
    onSelectMedia: (VideoMetadataPreview) -> Unit,
    onTitleChange: (String) -> Unit,
    onSwitchToUrl: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "selected_video.mp4"
            var sizeBytes = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                }
            }
            val mime = context.contentResolver.getType(uri) ?: "video/mp4"
            onSelectMedia(
                VideoMetadataPreview(
                    assetId = "local-${UUID.randomUUID().toString().take(8)}",
                    displayName = name,
                    sourceType = "local_upload",
                    sourceUri = uri.toString(),
                    mimeType = mime,
                    fileSizeMb = sizeBytes / (1024.0 * 1024.0),
                    durationSec = 0,
                    widthPx = 1280,
                    heightPx = 720,
                    fps = 30,
                    detectedLangCode = null,
                    isPreviewPlaceholder = sizeBytes <= 0L,
                    fileSizeBytes = sizeBytes
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = "Upload Video", subtitle = "Step 1 of 5 · Input", onBack = onBack)
        StageStepper(currentStep = 0)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                PreviewModeBanner("Local picker reads real file name/size. Server FFprobe & language detection run in Phase 2/3.")
            }
            item {
                GlassCard(
                    selected = uiState.draft.media != null,
                    onClick = { picker.launch(arrayOf("video/mp4", "video/webm", "video/quicktime", "video/x-matroska", "video/*")) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (uiState.draft.media != null) Icons.Rounded.VideoFile else Icons.Rounded.UploadFile,
                            contentDescription = null,
                            tint = AccentCyanBright,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = uiState.draft.media?.displayName ?: "Tap to choose video from storage",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "MP4, WebM, MOV, MKV · Free limit: ${uiState.activePlan.maxUploadSizeMb} MB",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            item {
                SecondaryOutlineButton(
                    text = "Or Paste an Authorized Video URL",
                    onClick = onSwitchToUrl,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                GlassCard(
                    onClick = {
                        onSelectMedia(
                            VideoMetadataPreview(
                                assetId = "demo-hindi-clip",
                                displayName = "sample_hindi_lecture_720p.mp4",
                                sourceType = "local_upload",
                                sourceUri = "",
                                mimeType = "video/mp4",
                                fileSizeMb = 24.5,
                                durationSec = 135,
                                widthPx = 1280,
                                heightPx = 720,
                                fps = 30,
                                detectedLangCode = "hi",
                                detectedLangConfidence = 0.94f,
                                isPreviewPlaceholder = true
                            )
                        )
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = AccentCyanBright)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Load Sample Metadata (UI Demo)", style = MaterialTheme.typography.titleMedium)
                            Text("Hindi · 1280×720 · 2:15 — tests upscaling warning & Kannada preview", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (uiState.draft.media != null) {
                val m = uiState.draft.media
                item {
                    GlassCard {
                        Text("Detected / Preview Metadata", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        val sizeStr = if (m.fileSizeMb > 0) String.format("%.2f MB", m.fileSizeMb) else "Pending FFprobe"
                        Text("File: ${m.displayName}\nFormat: ${m.mimeType} · Size: $sizeStr\nResolution: ${m.widthPx}×${m.heightPx} (${m.fps} fps)", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Spacer(Modifier.height(10.dp))
                        LinguaTextField(
                            value = uiState.draft.projectTitle,
                            onValueChange = onTitleChange,
                            label = "Project title (optional)"
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            GradientPrimaryButton(
                text = "Continue to Translation Settings",
                enabled = uiState.draft.media != null,
                onClick = onNext,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 7: URL Input
@Composable
fun UrlInputScreen(
    uiState: WorkflowUiState,
    onUrlChanged: (String) -> Unit,
    onConfirmUrl: () -> Unit,
    onSwitchToUpload: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = "Authorized Video URL", subtitle = "Step 1 of 5 · Input", onBack = onBack)
        StageStepper(currentStep = 0)

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, null, tint = StatusWarning)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Only official APIs, creator-authorized links, and direct permitted media URLs are supported. " +
                            "Backend checks SSRF IP rules and blocks DRM/restricted streams.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            LinguaTextField(
                value = uiState.urlInputText,
                onValueChange = onUrlChanged,
                label = "Paste authorized https:// video URL",
                leadingIcon = Icons.Rounded.Link
            )
            if (uiState.urlError != null) {
                Text(uiState.urlError, style = MaterialTheme.typography.bodyMedium, color = StatusError)
            }
            SecondaryOutlineButton(
                text = "Upload From Mobile Storage Instead",
                onClick = onSwitchToUpload,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Column(modifier = Modifier.padding(16.dp)) {
            GradientPrimaryButton(
                text = "Validate URL & Continue",
                onClick = onConfirmUrl,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 8: Language Selection
@Composable
fun LanguageSelectionScreen(
    mode: LanguagePickerMode,
    currentCode: String?,
    onSelect: (String?) -> Unit,
    onOpenSubscription: (String) -> Unit,
    onBack: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = PreviewCatalog.languages.filter {
        query.isBlank() ||
            it.nameEnglish.contains(query, ignoreCase = true) ||
            it.nameNative.contains(query, ignoreCase = true) ||
            it.code.contains(query, ignoreCase = true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = mode.title, subtitle = "Indic & Global Catalog", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            LinguaTextField(
                value = query,
                onValueChange = { query = it },
                label = "Search English, ಕನ್ನಡ, हिन्दी, Tamil...",
                leadingIcon = Icons.Rounded.Search
            )
        }
        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (mode == LanguagePickerMode.SOURCE) {
                item {
                    GlassCard(
                        selected = currentCode == null,
                        onClick = { onSelect(null) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Auto-Detect Original Language", style = MaterialTheme.typography.titleMedium)
                                Text("Recommended — Whisper detects spoken language automatically", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (currentCode == null) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = StatusSuccess)
                            }
                        }
                    }
                }
            }

            items(filtered) { lang ->
                val selected = currentCode == lang.code
                GlassCard(
                    selected = selected,
                    onClick = {
                        if (lang.isPremiumOnly && mode != LanguagePickerMode.SOURCE) {
                            onOpenSubscription("${lang.nameEnglish} language pack")
                        } else {
                            onSelect(lang.code)
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${lang.nameEnglish} · ${lang.nameNative}", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (lang.asrSupported) StatusPill("ASR", color = AccentCyan)
                                if (lang.mtSupported) StatusPill("MT", color = AccentCyanBright)
                                if (lang.ttsSupported) StatusPill("TTS", color = StatusSuccess)
                            }
                        }
                        when {
                            lang.isPremiumOnly && mode != LanguagePickerMode.SOURCE -> PremiumLockChip()
                            selected -> Icon(Icons.Rounded.CheckCircle, null, tint = StatusSuccess)
                        }
                    }
                }
            }
        }
    }
}
