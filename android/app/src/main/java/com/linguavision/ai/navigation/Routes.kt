package com.linguavision.ai.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Kotlin routes for all 21 LinguaVision AI screens (see docs/NAVIGATION.md).
 */
sealed interface Route {
    // Entry & Auth
    @Serializable data object Splash : Route                       // Screen 1
    @Serializable data object Onboarding : Route                   // Screen 2
    @Serializable data object AuthGraph : Route
    @Serializable data object Login : Route                        // Screen 3
    @Serializable data object Signup : Route                       // Screen 4

    // Main Bottom-Tab Shell
    @Serializable data object MainGraph : Route
    @Serializable data object Home : Route                         // Screen 5
    @Serializable data object ProjectHistory : Route               // Screen 16
    @Serializable data object Downloads : Route                    // Screen 15
    @Serializable data object Profile : Route                      // Screen 20

    // Combined Video Workflow Nested Graph (shares WorkflowViewModel)
    @Serializable data object WorkflowGraph : Route
    @Serializable data object VideoUpload : Route                  // Screen 6
    @Serializable data object UrlInput : Route                     // Screen 7
    @Serializable data class LanguageSelection(                    // Screen 8
        val mode: LanguagePickerMode
    ) : Route
    @Serializable data object TranslationSettings : Route          // Screen 9
    @Serializable data object VideoQualitySelection : Route        // Screen 10
    @Serializable data object DeviceOptimization : Route           // Screen 11
    @Serializable data object SubtitleCustomization : Route        // Screen 12

    // Job Execution & Output Preview
    @Serializable data class ProcessingStatus(val jobId: String) : Route   // Screen 13
    @Serializable data class VideoPreview(val jobId: String) : Route       // Screen 14

    // Additional Modules & Future Coming Soon Pages
    @Serializable data object AudioExtraction : Route              // Screen 17
    @Serializable data object SocialDownloader : Route             // Screen 18
    @Serializable data class PremiumSubscription(                  // Screen 19
        val highlightFeature: String? = null
    ) : Route
    @Serializable data class ComingSoon(                           // Screen 21
        val moduleKey: String
    ) : Route
}

@Serializable
enum class LanguagePickerMode(val title: String) {
    SOURCE("Select Original Language"),
    VOICE_TARGET("Translated Voice Language"),
    SUBTITLE_TARGET("Subtitle Language")
}
