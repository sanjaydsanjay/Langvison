package com.linguavision.ai.feature.workflow

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.linguavision.ai.core.designsystem.components.FeatureToggleCard
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PremiumLockChip
import com.linguavision.ai.core.designsystem.components.StageStepper
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.components.TopBarWithBack
import com.linguavision.ai.core.designsystem.components.UpscaleDisclaimerBanner
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.AccentPurple
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.NavySurfaceHigh
import com.linguavision.ai.core.designsystem.theme.StatusError
import com.linguavision.ai.core.designsystem.theme.StatusSuccess
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.core.designsystem.theme.TextSecondary
import com.linguavision.ai.domain.model.DevicePreset
import com.linguavision.ai.domain.model.FitMode
import com.linguavision.ai.domain.model.SubtitleFormat
import com.linguavision.ai.domain.model.SubtitleMode
import com.linguavision.ai.domain.model.SubtitlePosition
import com.linguavision.ai.domain.model.VideoQuality
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.feature.entry.LinguaTextField
import com.linguavision.ai.navigation.LanguagePickerMode

// Screen 9: Translation Settings
@Composable
fun TranslationSettingsScreen(
    uiState: WorkflowUiState,
    vm: WorkflowViewModel,
    onPickLanguage: (LanguagePickerMode) -> Unit,
    onOpenSubscription: (String) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit
) {
    val draft = uiState.draft
    val voiceStyles = listOf("Natural Neutral", "Warm Narrator", "Clear Educator")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = "Translation Settings", subtitle = "Step 2 of 5 · Optional", onBack = onBack)
        StageStepper(currentStep = 1)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                GlassCard(onClick = { onPickLanguage(LanguagePickerMode.SOURCE) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Translate, null, tint = AccentCyanBright)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Original Spoken Language", style = MaterialTheme.typography.labelMedium)
                                Text(PreviewCatalog.languageName(draft.sourceLangOverride), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = TextSecondary)
                    }
                }
            }

            item {
                FeatureToggleCard(
                    title = "AI Voice Translation",
                    subtitle = if (draft.enableVoiceTranslation) {
                        "Generates synced dubbed speech using IndicTrans2 + TTS"
                    } else {
                        "Disabled — original voice track stays untouched (-c:a copy)"
                    },
                    checked = draft.enableVoiceTranslation,
                    onCheckedChange = vm::toggleVoiceTranslation,
                    badge = if (draft.enableVoiceTranslation) "Enabled" else "Skipped"
                ) {
                    GlassCard(onClick = { onPickLanguage(LanguagePickerMode.VOICE_TARGET) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Target Voice Language", style = MaterialTheme.typography.labelMedium)
                                Text(PreviewCatalog.languageName(draft.targetVoiceLang), style = MaterialTheme.typography.titleMedium)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = TextSecondary)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Voice Style", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        voiceStyles.forEach { style ->
                            FilterChip(
                                selected = draft.voiceStyle == style,
                                onClick = { vm.selectVoiceStyle(style) },
                                label = { Text(style) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Preserve Background Audio", style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.width(6.dp))
                                PremiumLockChip()
                            }
                            Text("Optional Demucs vocal separation (when enabled)", style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(
                            checked = draft.preserveBackgroundAudio,
                            onCheckedChange = { onOpenSubscription("Demucs vocal separation") }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Multi-Speaker Diarization", style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.width(6.dp))
                                PremiumLockChip()
                            }
                            Text("Optional Pyannote speaker detection (requires HF token)", style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(
                            checked = draft.enableDiarization,
                            onCheckedChange = { onOpenSubscription("Speaker diarization") }
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            GradientPrimaryButton(
                text = "Next: Video Quality (Optional)",
                onClick = onNext,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 10: Video Quality Selection
@Composable
fun VideoQualityScreen(
    uiState: WorkflowUiState,
    vm: WorkflowViewModel,
    onOpenSubscription: (String) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit
) {
    val draft = uiState.draft
    val sourceH = draft.media?.heightPx ?: 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = "Video Quality", subtitle = "Step 3 of 5 · Optional", onBack = onBack)
        StageStepper(currentStep = 2)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = if (sourceH > 0) "Source video height: ${sourceH}p. Leave on Original to skip transcoding." else "Select a quality or keep Original.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (uiState.upscaleCheck.isUpscale && uiState.upscaleCheck.message != null) {
                item { UpscaleDisclaimerBanner(uiState.upscaleCheck.message) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VideoQuality.entries.forEach { q ->
                        val locked = q !in uiState.activePlan.allowedResolutions
                        val selected = if (!draft.enableQualityConversion) q == VideoQuality.ORIGINAL else draft.targetQuality == q
                        GlassCard(
                            selected = selected,
                            onClick = {
                                if (locked) {
                                    onOpenSubscription("${q.label} video output")
                                } else {
                                    vm.selectQuality(q)
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(q.label, style = MaterialTheme.typography.titleMedium)
                                    val note = when {
                                        q == VideoQuality.ORIGINAL -> "Preserves original video stream (-c:v copy if no burn-in/resize)"
                                        sourceH > 0 && q.heightPx > sourceH -> "Upscale (resizes pixels — no new detail created)"
                                        else -> "FFmpeg Lanczos transcode"
                                    }
                                    Text(note, style = MaterialTheme.typography.bodyMedium)
                                }
                                when {
                                    locked -> PremiumLockChip()
                                    selected -> Icon(Icons.Rounded.CheckCircle, null, tint = StatusSuccess)
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            GradientPrimaryButton(
                text = "Next: Device Optimization (Optional)",
                onClick = onNext,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 11: Device Optimization
@Composable
fun DeviceOptimizationScreen(
    uiState: WorkflowUiState,
    vm: WorkflowViewModel,
    onOpenSubscription: (String) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit
) {
    val draft = uiState.draft
    val previewRatio = when (draft.devicePreset) {
        DevicePreset.MOBILE -> 9f / 16f
        DevicePreset.TABLET -> 4f / 3f
        DevicePreset.LAPTOP -> 16f / 10f
        DevicePreset.DESKTOP -> 16f / 9f
        DevicePreset.CUSTOM -> {
            val w = draft.customWidth.toFloatOrNull() ?: 16f
            val h = draft.customHeight.toFloatOrNull() ?: 9f
            (w / h).coerceIn(0.45f, 2.5f)
        }
        DevicePreset.ORIGINAL -> 16f / 9f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = "Device Optimization", subtitle = "Step 4 of 5 · Optional", onBack = onBack)
        StageStepper(currentStep = 3)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                // Live aspect-ratio frame preview
                GlassCard {
                    Text("Frame Preview · ${draft.devicePreset.label} (${draft.fitMode.label})", style = MaterialTheme.typography.labelMedium, color = AccentCyanBright)
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(132.dp)
                                .aspectRatio(previewRatio)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black)
                                .border(1.5.dp, AccentCyan, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (draft.fitMode == FitMode.FIT) 0.92f else 1f)
                                    .aspectRatio(if (draft.fitMode == FitMode.CROP) previewRatio else 16f / 9f)
                                    .background(AccentPurple.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (draft.devicePreset == DevicePreset.ORIGINAL) "Original" else draft.devicePreset.ratioLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DevicePreset.entries.forEach { preset ->
                        val locked = preset !in uiState.activePlan.allowedDevicePresets
                        val selected = if (!draft.enableDeviceOptimization) preset == DevicePreset.ORIGINAL else draft.devicePreset == preset
                        GlassCard(
                            selected = selected,
                            onClick = {
                                if (locked) {
                                    onOpenSubscription("${preset.label} device preset")
                                } else {
                                    vm.selectDevicePreset(preset)
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("${preset.label} (${preset.ratioLabel})", style = MaterialTheme.typography.titleMedium)
                                    val dim = if (preset == DevicePreset.ORIGINAL) {
                                        "Preserve original resolution & aspect ratio"
                                    } else {
                                        "Target ${preset.defaultWidth}×${preset.defaultHeight} via FFmpeg"
                                    }
                                    Text(dim, style = MaterialTheme.typography.bodyMedium)
                                }
                                when {
                                    locked -> PremiumLockChip()
                                    selected -> Icon(Icons.Rounded.CheckCircle, null, tint = StatusSuccess)
                                }
                            }
                        }
                    }
                }
            }
            if (draft.enableDeviceOptimization && draft.devicePreset != DevicePreset.ORIGINAL) {
                item {
                    GlassCard {
                        Text("Aspect Ratio Handling", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FitMode.entries.forEach { fm ->
                                FilterChip(
                                    selected = draft.fitMode == fm,
                                    onClick = { vm.selectFitMode(fm) },
                                    label = { Text(fm.label) }
                                )
                            }
                        }
                        if (draft.devicePreset == DevicePreset.CUSTOM) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LinguaTextField(
                                    value = draft.customWidth,
                                    onValueChange = vm::updateCustomWidth,
                                    label = "Width (even)",
                                    modifier = Modifier.weight(1f)
                                )
                                LinguaTextField(
                                    value = draft.customHeight,
                                    onValueChange = vm::updateCustomHeight,
                                    label = "Height (even)",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            GradientPrimaryButton(
                text = "Next: Subtitles & Review (Optional)",
                onClick = onNext,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 12: Subtitle Customization + Final Review Summary
@Composable
fun SubtitleCustomizationScreen(
    uiState: WorkflowUiState,
    vm: WorkflowViewModel,
    isLiveBackend: Boolean = false,
    onPickSubtitleLanguage: () -> Unit,
    onOpenSubscription: (String) -> Unit,
    onSubmitJob: () -> Unit,
    onBack: () -> Unit
) {
    val draft = uiState.draft
    val style = draft.subtitleStyle
    val fonts = listOf("Noto Sans Kannada", "Noto Sans Devanagari", "Noto Sans")
    val colorOptions = listOf(0xFFFFFFFFL, 0xFFFDE047L, 0xFF22D3EEL)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(title = "Subtitles & Review", subtitle = "Step 5 of 5 · Independent Feature", onBack = onBack)
        StageStepper(currentStep = 4)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FeatureToggleCard(
                    title = "Subtitles Generation & Translation",
                    subtitle = "Works completely independently of voice translation",
                    checked = draft.enableSubtitles,
                    onCheckedChange = vm::toggleSubtitles,
                    badge = if (draft.enableSubtitles) "Enabled" else "Skipped"
                ) {
                    // Live Subtitle Canvas Preview (Kannada script!)
                    val verticalAlign = when (style.position) {
                        SubtitlePosition.TOP -> Alignment.TopCenter
                        SubtitlePosition.CENTER -> Alignment.Center
                        SubtitlePosition.BOTTOM -> Alignment.BottomCenter
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(136.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF05080F))
                            .border(1.dp, NavySurfaceHigh, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        contentAlignment = verticalAlign
                    ) {
                        val sampleText = when (draft.targetSubtitleLang) {
                            "kn" -> "ನಮಸ್ಕಾರ! ಕನ್ನಡ ಉಪಶೀರ್ಷಿಕೆ ಪೂರ್ವವೀಕ್ಷಣೆ"
                            "hi" -> "नमस्ते! हिंदी उपशीर्षक पूर्वावलोकन"
                            "ta" -> "வணக்கம்! தமிழ் வசன முன்னோட்டம்"
                            else -> "Hello! Styled subtitle live preview"
                        }
                        Text(
                            text = sampleText,
                            fontSize = style.fontSizeSp.coerceIn(14, 24).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(style.textColorHex),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = style.bgOpacity))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    GlassCard(onClick = onPickSubtitleLanguage) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Subtitle Language", style = MaterialTheme.typography.labelMedium)
                                Text(PreviewCatalog.languageName(draft.targetSubtitleLang), style = MaterialTheme.typography.titleMedium)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = TextSecondary)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("Embedding Mode", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SubtitleMode.entries.forEach { mode ->
                            val locked = mode != SubtitleMode.SOFT && !uiState.activePlan.allowHardcodedSubs
                            FilterChip(
                                selected = draft.subtitleMode == mode,
                                onClick = {
                                    if (locked) onOpenSubscription("Hardcoded styled subtitles")
                                    else vm.selectSubtitleMode(mode)
                                },
                                label = { Text(if (locked) "${mode.label} ★" else mode.label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("Export Formats", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SubtitleFormat.entries.forEach { fmt ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 16.dp)
                            ) {
                                Checkbox(
                                    checked = fmt in draft.subtitleFormats,
                                    onCheckedChange = { vm.toggleSubtitleFormat(fmt) }
                                )
                                Text(fmt.label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }

                    Text("Font Family", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        fonts.forEach { f ->
                            FilterChip(
                                selected = style.fontFamily == f,
                                onClick = { vm.updateSubtitleFont(f) },
                                label = { Text(f) }
                            )
                        }
                    }

                    Text("Font Size: ${style.fontSizeSp} sp", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = style.fontSizeSp.toFloat(),
                        onValueChange = { vm.updateSubtitleSize(it.toInt()) },
                        valueRange = 14f..32f
                    )

                    Text("Background Box Opacity: ${(style.bgOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = style.bgOpacity,
                        onValueChange = vm::updateSubtitleBgOpacity,
                        valueRange = 0f..0.9f
                    )

                    Text("Position", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtitlePosition.entries.forEach { pos ->
                            FilterChip(
                                selected = style.position == pos,
                                onClick = { vm.updateSubtitlePosition(pos) },
                                label = { Text(pos.label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("Text Color", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        colorOptions.forEach { hex ->
                            val isSelected = style.textColorHex == hex
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) AccentCyanBright else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { vm.updateSubtitleColor(hex) }
                            )
                        }
                    }
                }
            }

            item {
                GlassCard(selected = true) {
                    Text("Planned Execution Pipeline", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Only selected features execute. Unselected properties preserve the original stream.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(8.dp))
                    uiState.plannedStages.forEachIndexed { idx, stage ->
                        Text("${idx + 1}. $stage", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                }
            }

            if (!uiState.lastValidation.isValid) {
                item {
                    GlassCard {
                        uiState.lastValidation.errors.forEach { err ->
                            Text("• $err", style = MaterialTheme.typography.bodyMedium, color = StatusError)
                        }
                    }
                }
            }
            if (uiState.isSubmitting) {
                item {
                    GlassCard(selected = true) {
                        Text(
                            uiState.submitStageMessage ?: "Submitting video job...",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (uiState.uploadProgressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = AccentCyan
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("${uiState.uploadProgressPercent}%", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (!uiState.submitError.isNullOrBlank()) {
                item {
                    GlassCard {
                        Text(uiState.submitError, style = MaterialTheme.typography.bodyMedium, color = StatusError)
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            GradientPrimaryButton(
                text = when {
                    uiState.isSubmitting -> "Uploading & Creating Job..."
                    isLiveBackend -> "Generate Final Video"
                    else -> "Generate Final Video (Preview Status)"
                },
                enabled = !uiState.isSubmitting,
                onClick = onSubmitJob,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
