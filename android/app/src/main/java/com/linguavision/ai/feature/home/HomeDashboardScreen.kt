package com.linguavision.ai.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.components.BrandLogoMark
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.QuotaRing
import com.linguavision.ai.core.designsystem.components.SectionHeader
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.AccentPurple
import com.linguavision.ai.core.designsystem.theme.AccentPurpleSoft
import com.linguavision.ai.core.designsystem.theme.BrandDiagonalGradient
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.StatusWarning
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.core.designsystem.theme.TextSecondary
import com.linguavision.ai.domain.model.ComingSoonFeature
import com.linguavision.ai.domain.model.JobSummaryItem
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.feature.main.MainAppUiState

// Screen 5: Home Dashboard
@Composable
fun HomeDashboardScreen(
    mainState: MainAppUiState = MainAppUiState(),
    onStartUploadWorkflow: () -> Unit,
    onStartUrlWorkflow: () -> Unit,
    onOpenAudioExtract: () -> Unit,
    onOpenSocialDownloader: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenJob: (String) -> Unit,
    onOpenComingSoon: (ComingSoonFeature) -> Unit
) {
    val usage = mainState.usage
    val recentJobs = mainState.jobs

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandLogoMark(size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("LinguaVision AI", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${mainState.profile.planTier.displayName} Plan · Configurable Quotas",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                StatusPill(
                    text = "Upgrade",
                    color = AccentPurpleSoft,
                    modifier = Modifier.clickable(onClick = onOpenSubscription)
                )
            }
        }

        item {
            PreviewModeBanner(
                mainState.statusNotice
                    ?: "Connected to LinguaVision API — ${mainState.profile.planTier.displayName} Plan."
            )
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(BrandDiagonalGradient)
                    .padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, tint = TextPrimary)
                        Spacer(Modifier.width(8.dp))
                        StatusPill("10-Step Optional Workflow", color = TextPrimary)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Translate any video into your language",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Combine or skip voice dubbing, subtitles, quality conversion (360p–2160p), and device optimization.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary.copy(alpha = 0.88f)
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GradientPrimaryButton(
                            text = "Upload Video",
                            leadingIcon = Icons.Rounded.UploadFile,
                            onClick = onStartUploadWorkflow,
                            modifier = Modifier.weight(1f)
                        )
                        GlassCard(
                            onClick = onStartUrlWorkflow,
                            contentPadding = 14.dp
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = "Paste URL", tint = AccentCyanBright)
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Quick Tools")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickToolCard(
                    title = "Audio\nExtraction",
                    subtitle = "MP3 · WAV · M4A · AAC",
                    icon = Icons.Rounded.GraphicEq,
                    accent = AccentCyanBright,
                    onClick = onOpenAudioExtract,
                    modifier = Modifier.weight(1f)
                )
                QuickToolCard(
                    title = "Social\nDownloader",
                    subtitle = "Authorized URLs only",
                    icon = Icons.Rounded.CloudDownload,
                    accent = AccentPurpleSoft,
                    onClick = onOpenSocialDownloader,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            GlassCard(onClick = onOpenSubscription) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuotaRing(
                        fraction = usage.jobsFraction,
                        centerText = "${usage.jobsUsed}/${usage.jobsLimit}",
                        caption = if (mainState.isLiveSession) "Jobs Used" else "Jobs (Sample)"
                    )
                    QuotaRing(
                        fraction = usage.minutesFraction,
                        centerText = "${usage.minutesUsed.toInt()}m",
                        caption = "of ${usage.minutesLimit.toInt()}m Limit"
                    )
                    Column(modifier = Modifier.width(120.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.WorkspacePremium, null, tint = AccentPurpleSoft, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("${mainState.profile.planTier.displayName} Plan", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap to compare Free & Premium limits",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = if (mainState.isLiveSession) "Recent Projects" else "Sample Projects",
                actionLabel = "View All",
                onAction = onOpenHistory
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                recentJobs.forEach { job ->
                    RecentJobCard(job = job, onClick = { onOpenJob(job.id) })
                }
            }
        }

        item {
            SectionHeader(title = "Future Premium Modules")
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(ComingSoonFeature.entries) { module ->
                    val icon = when (module) {
                        ComingSoonFeature.AI_CARTOON -> Icons.Rounded.AutoAwesome
                        ComingSoonFeature.VR_360 -> Icons.Rounded.ViewInAr
                        ComingSoonFeature.AI_ENHANCE -> Icons.Rounded.PlayArrow
                    }
                    GlassCard(
                        onClick = { onOpenComingSoon(module) },
                        modifier = Modifier.width(210.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, contentDescription = null, tint = AccentCyanBright)
                            StatusPill(module.badge, color = StatusWarning)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(module.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(module.tagline, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(onClick = onClick, modifier = modifier) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
fun RecentJobCard(
    job: JobSummaryItem,
    onClick: () -> Unit
) {
    GlassCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(job.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                val routes = buildList {
                    job.voiceTargetLang?.let { add("Voice: ${job.sourceLang}→$it") }
                    job.subtitleTargetLang?.let { add("Subs: $it") }
                    add(job.qualityLabel)
                    add(job.deviceLabel)
                }.joinToString(" · ")
                Text(routes, style = MaterialTheme.typography.labelMedium, color = AccentCyanBright)
                Spacer(Modifier.height(6.dp))
                Text(job.stageMessage, style = MaterialTheme.typography.bodyMedium)
            }
            StatusPill(
                text = job.status.label,
                color = if (job.isPreviewData) AccentCyan else AccentPurpleSoft
            )
        }
    }
}
