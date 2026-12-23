package com.linguavision.ai.core.common

import com.linguavision.ai.domain.model.JobSummaryItem

/**
 * Lightweight in-memory handoff for UI Preview Mode only so ProcessingStatusScreen
 * displays the user's exact configured job title & conditional pipeline stages
 * after WorkflowGraph pops. Replaced by Room + FastAPI/WebSocket in Phase 2.
 */
object PreviewJobStore {
    private val jobs = mutableMapOf<String, Pair<JobSummaryItem, List<String>>>()

    fun save(job: JobSummaryItem, plannedStages: List<String>) {
        jobs[job.id] = job to plannedStages
    }

    fun get(jobId: String): Pair<JobSummaryItem, List<String>>? = jobs[jobId]
}
