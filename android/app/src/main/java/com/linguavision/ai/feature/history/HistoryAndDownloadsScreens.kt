package com.linguavision.ai.feature.history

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.StatusPill
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.AccentPurple
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.NavySurface
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.domain.model.DownloadedMediaItem
import com.linguavision.ai.domain.model.JobStatus
import com.linguavision.ai.domain.model.JobSummaryItem
import com.linguavision.ai.domain.repository.PreviewCatalog
import com.linguavision.ai.feature.home.RecentJobCard

// Screen 15: Downloads
@Composable
fun DownloadsScreen(
    downloads: List<DownloadedMediaItem> = PreviewCatalog.sampleDownloads,
    isLiveSession: Boolean = false,
    statusNotice: String? = null,
    onOpenPreview: (String) -> Unit,
    onStartNewWorkflow: () -> Unit
) {
    val visibleDownloads = if (isLiveSession) downloads else downloads.ifEmpty { PreviewCatalog.sampleDownloads }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Downloads", style = MaterialTheme.typography.headlineMedium)
        Text("Saved videos, audio exports, and SRT/VTT subtitles", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(14.dp))
        PreviewModeBanner(
            statusNotice ?: "Offline Room cache ready. MediaStore downloads activate when backend runs."
        )
        Spacer(Modifier.height(14.dp))

        LazyColumn(
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (visibleDownloads.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("No downloads yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Completed videos, audio exports, and SRT/VTT files saved to your device appear here.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                items(visibleDownloads) { item ->
                    GlassCard(onClick = { onOpenPreview(item.id) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.DownloadDone, null, tint = AccentCyanBright)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${item.kind} · ${item.formatLabel} · ${item.sizeLabel}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            StatusPill(item.savedDateLabel, color = AccentCyan)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                GradientPrimaryButton(
                    text = "Create New Video Project",
                    leadingIcon = Icons.Rounded.Add,
                    onClick = onStartNewWorkflow,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// Screen 16: Project History
@Composable
fun ProjectHistoryScreen(
    jobs: List<JobSummaryItem> = PreviewCatalog.sampleJobs,
    statusNotice: String? = null,
    onOpenJob: (String) -> Unit,
    onStartNewWorkflow: () -> Unit
) {
    val filters = listOf("All", "Preview", "Completed", "Processing", "Failed")
    var selectedFilter by rememberSaveable { mutableStateOf("All") }
    val allJobs = jobs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Project History", style = MaterialTheme.typography.headlineMedium)
                Text("All submitted translation & conversion jobs", style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = AccentCyanBright)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { label ->
                FilterChip(
                    selected = selectedFilter == label,
                    onClick = { selectedFilter = label },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = NavySurface,
                        selectedContainerColor = AccentPurple.copy(alpha = 0.3f),
                        selectedLabelColor = TextPrimary
                    )
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        PreviewModeBanner(
            statusNotice ?: "Showing sample project layout items until backend PostgreSQL history is connected."
        )
        Spacer(Modifier.height(12.dp))

        val filtered = when (selectedFilter) {
            "All" -> allJobs
            "Preview" -> allJobs.filter { it.isPreviewData || it.status == JobStatus.PREVIEW_READY }
            "Completed" -> allJobs.filter { it.status == JobStatus.COMPLETED }
            "Processing" -> allJobs.filter {
                it.status in setOf(
                    JobStatus.QUEUED,
                    JobStatus.PROBING,
                    JobStatus.EXTRACTING_AUDIO,
                    JobStatus.TRANSCRIBING,
                    JobStatus.TRANSLATING,
                    JobStatus.SYNTHESIZING_TTS,
                    JobStatus.GENERATING_SUBTITLES,
                    JobStatus.RENDERING
                )
            }
            "Failed" -> allJobs.filter { it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED }
            else -> allJobs
        }

        if (filtered.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("No $selectedFilter jobs yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Real jobs appear here once the FastAPI & Celery pipeline is running.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(14.dp))
                GradientPrimaryButton(
                    text = "Start New Workflow",
                    onClick = onStartNewWorkflow,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered) { job ->
                    RecentJobCard(job = job, onClick = { onOpenJob(job.id) })
                }
            }
        }
    }
}
