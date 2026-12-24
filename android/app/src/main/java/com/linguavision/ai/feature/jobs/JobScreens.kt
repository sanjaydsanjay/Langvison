package com.linguavision.ai.feature.jobs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.SecondaryOutlineButton
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.components.TopBarWithBack
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.NavySurfaceBorder
import com.linguavision.ai.core.designsystem.theme.StatusWarning
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.domain.model.JobStatus
import com.linguavision.ai.domain.model.JobSummaryItem

// Screen 13: Processing Status (Honest — ZERO fake progress!)
@Composable
fun ProcessingStatusScreen(
    jobId: String,
    previewJob: JobSummaryItem?,
    plannedStages: List<String>,
    liveState: LiveProcessingUiState? = null,
    onCancel: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenPreviewScreen: () -> Unit,
    onBackHome: () -> Unit
) {
    val displayPct = liveState?.progressPercent ?: 0f
    val displayMessage = liveState?.errorMessage ?: liveState?.stageMessage
        ?: "Real-time WebSocket progress streams here when connected."
    val isLiveMode = liveState?.previewModeNotice == false
    val isTerminal = liveState?.status in setOf(
        JobStatus.COMPLETED,
        JobStatus.FAILED,
        JobStatus.CANCELLED
    )
    val canRetry = isLiveMode && liveState?.status in setOf(JobStatus.FAILED, JobStatus.CANCELLED)
    val statusBadge = when {
        liveState?.usingPollingFallback == true -> "Polling Fallback"
        liveState?.isLiveConnected == true -> "Live WS"
        isLiveMode -> liveState?.status?.label ?: "Queued"
        else -> "Waiting Backend"
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(
            title = "Processing Status",
            subtitle = "Job ID: $jobId",
            onBack = onBackHome
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!isLiveMode) {
                item {
                    PreviewModeBanner(
                        "Honest Status: FastAPI/Celery/AI workers are not connected in Preview Mode, " +
                            "so progress stays at 0% instead of simulating fake AI processing."
                    )
                }
            }
            item {
                GlassCard(selected = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(previewJob?.title ?: "Configured Video Job", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                displayMessage,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        StatusPill(statusBadge, color = StatusWarning)
                    }
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { (displayPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = AccentCyan,
                        trackColor = NavySurfaceBorder
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when {
                            displayPct > 0f -> "${displayPct.toInt()}% — $displayMessage"
                            isLiveMode -> "0% — $displayMessage"
                            else -> "0% — Awaiting real worker connection"
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (isLiveMode && !isTerminal) {
                        Spacer(Modifier.height(10.dp))
                        SecondaryOutlineButton(
                            text = "Cancel Active Job",
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (canRetry) {
                        Spacer(Modifier.height(10.dp))
                        GradientPrimaryButton(
                            text = "Retry Job",
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                GlassCard {
                    Text("Conditional Pipeline Stages Ready to Run", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    val stages = if (plannedStages.isNotEmpty()) plannedStages else listOf(
                        "FFprobe metadata check",
                        "FFmpeg conditional processing",
                        "Signed URL output upload"
                    )
                    stages.forEach { stage ->
                        Row(
                            modifier = Modifier.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.HourglassEmpty, null, tint = AccentCyanBright, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(stage, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GradientPrimaryButton(
                text = "Inspect Video Preview Layout",
                onClick = onOpenPreviewScreen,
                modifier = Modifier.fillMaxWidth()
            )
            SecondaryOutlineButton(
                text = "Return to Home",
                onClick = onBackHome,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Screen 14: Video Preview (Real Media3 ExoPlayer surface bound to signed backend output URL)
@Composable
fun VideoPreviewScreen(
    jobId: String,
    previewState: VideoPreviewUiState = VideoPreviewUiState(),
    onRefreshUrl: () -> Unit = {},
    onPlaybackError: (String) -> Unit = {},
    onSaveToDevice: () -> Unit = {},
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    val context = LocalContext.current
    val mediaUrl = previewState.playbackUrl

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        TopBarWithBack(
            title = "Video Preview",
            subtitle = "Media3 ExoPlayer · Job $jobId",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                when {
                    previewState.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF050811)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AccentCyanBright)
                        }
                    }
                    !mediaUrl.isNullOrBlank() -> {
                        val exoPlayer = remember(mediaUrl) {
                            ExoPlayer.Builder(context).build().apply {
                                setMediaItem(MediaItem.fromUri(mediaUrl))
                                prepare()
                                playWhenReady = false
                            }
                        }
                        DisposableEffect(exoPlayer) {
                            val listener = object : Player.Listener {
                                override fun onPlayerError(error: PlaybackException) {
                                    onPlaybackError(error.errorCodeName)
                                }
                            }
                            exoPlayer.addListener(listener)
                            onDispose {
                                exoPlayer.removeListener(listener)
                                exoPlayer.release()
                            }
                        }
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(20.dp))
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF050811))
                                .border(1.dp, NavySurfaceBorder, RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = AccentCyanBright, modifier = Modifier.size(56.dp))
                                Spacer(Modifier.height(6.dp))
                                Text("Media3 ExoPlayer Ready", style = MaterialTheme.typography.titleMedium)
                                Text("Streams signed output URL once backend renders video", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            if (previewState.isPreviewMode) {
                item {
                    PreviewModeBanner("UI Preview Mode — No generated video URL exists yet. Connect FastAPI + Auth to stream real outputs.")
                }
            }
            if (!previewState.errorMessage.isNullOrBlank()) {
                item {
                    GlassCard {
                        Text(previewState.errorMessage, style = MaterialTheme.typography.bodyMedium)
                        if (previewState.output != null) {
                            Spacer(Modifier.height(8.dp))
                            SecondaryOutlineButton(
                                text = "Refresh Signed Link",
                                onClick = onRefreshUrl,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            if (previewState.output != null) {
                val out = previewState.output
                item {
                    GlassCard {
                        Text("Output Metadata", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${out.width}×${out.height} · ${out.videoCodec} / ${out.audioCodec ?: "none"} · ${out.containerFormat.uppercase()}\n" +
                                "Video copied: ${out.videoWasCopied} · Audio copied: ${out.audioWasCopied}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            if (previewState.isDownloading || !previewState.downloadMessage.isNullOrBlank()) {
                item {
                    GlassCard {
                        if (previewState.isDownloading) {
                            LinearProgressIndicator(
                                progress = { (previewState.downloadProgressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = AccentCyan
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            previewState.downloadMessage ?: "Downloading (${previewState.downloadProgressPercent}%)...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            item {
                GlassCard {
                    Text("Track Controls", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatusPill("Audio: Original / Translated", color = AccentCyan)
                        StatusPill("Subs: Off / SRT / VTT", color = AccentCyanBright)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradientPrimaryButton(
                        text = if (previewState.output != null) "Save Video" else "Downloads",
                        leadingIcon = Icons.Rounded.Download,
                        enabled = !previewState.isDownloading,
                        onClick = {
                            if (previewState.output != null) onSaveToDevice() else onOpenDownloads()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GlassCard(onClick = onRefreshUrl, contentPadding = 15.dp) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh URL", tint = AccentCyanBright)
                    }
                    GlassCard(onClick = onOpenDownloads, contentPadding = 15.dp) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = "Downloads", tint = AccentCyanBright)
                    }
                    GlassCard(onClick = {}, contentPadding = 15.dp) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = AccentCyanBright)
                    }
                }
            }
        }
    }
}
