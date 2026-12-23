# LinguaVision AI — Navigation Architecture (All 21 Screens)

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Framework:** Android Jetpack Navigation Compose (`2.8.x+`) with **type-safe `@Serializable` Kotlin routes**  
**Total Screens Covered:** All 21 required screens from `PRD.md` Section 6

---

## 1. Navigation Graph Topology

```mermaid
flowchart TD
    Splash["1. Splash"] --> Decision{"Session & Onboarding?"}
    Decision -- "No onboarding" --> Onboarding["2. Onboarding"]
    Decision -- "Logged out" --> AuthGraph
    Decision -- "Valid session" --> MainTabs

    Onboarding --> AuthGraph

    subgraph AuthGraph["Nested Graph: AuthGraph"]
        Login["3. Login"] <--> Signup["4. Signup"]
    end
    AuthGraph -- "Auth success (popUpTo AuthGraph inclusive)" --> MainTabs

    subgraph MainTabs["Bottom Navigation Shell (Top-Level Tabs)"]
        Home["5. Home Dashboard"]
        History["16. Project History"]
        Downloads["15. Downloads"]
        Profile["20. User Profile"]
    end

    Home -- "New Video / Translate" --> WF_Entry
    Home -- "Audio Extraction" --> AudioExt["17. Audio Extraction"]
    Home -- "Social Downloader" --> SocialDL["18. Social Media Downloader"]
    Home -- "Upgrade Banner" --> Sub["19. Premium Subscription"]
    Home -- "Coming Soon Card" --> ComingSoon["21. Coming Soon Detail"]
    Home -- "Active Job Card" --> Processing["13. Processing Status"]
    Home -- "Recent Output" --> Preview["14. Video Preview"]

    subgraph WorkflowGraph["Nested Graph: WorkflowGraph (Shared WorkflowViewModel)"]
        WF_Entry{"Input Mode"}
        WF_Entry --> Upload["6. Video Upload"]
        WF_Entry --> UrlIn["7. URL Input"]
        Upload --> TransSettings["9. Translation Settings"]
        UrlIn --> TransSettings
        TransSettings --> LangPick["8. Language Selection"]
        LangPick --> TransSettings
        TransSettings --> Quality["10. Video Quality Selection"]
        Quality --> DeviceOpt["11. Device Optimization"]
        DeviceOpt --> SubCust["12. Subtitle Customization"]
        SubCust --> LangPick
    end

    SocialDL -- "Send Authorized Video to Workflow" --> TransSettings
    WorkflowGraph -- "Submit Job (202 Accepted)" --> Processing
    Processing -- "Job Completed" --> Preview
    History -- "Running Job" --> Processing
    History -- "Completed Job" --> Preview
    History -- "New Project" --> Upload
    Downloads -- "Open Video" --> Preview
    Profile -- "Subscription Card" --> Sub
    Profile -- "Logout" --> AuthGraph
    Profile -- "Coming Soon Info" --> ComingSoon
```

---

## 2. Bottom Navigation Bar Configuration

Shown **only** on the 4 top-level destination tabs (+ optional prominent center FAB for **New Video** launching `WorkflowGraph`):

| Tab Slot | Label | Icon (Material Symbols) | Route | State Preservation |
| :- | :--- | :--- | :--- | :--- |
| 1 | Home | `Home` | `Route.Home` | `launchSingleTop = true`, `restoreState = true` |
| 2 | History | `History` / `VideoLibrary` | `Route.ProjectHistory` | `launchSingleTop = true`, `restoreState = true` |
| *(FAB)* | *Create* | `Add` (Purple→Cyan gradient) | `Route.WorkflowGraph` | Starts fresh `JobDraft` |
| 3 | Downloads | `Download` | `Route.Downloads` | `launchSingleTop = true`, `restoreState = true` |
| 4 | Profile | `Person` | `Route.Profile` | `launchSingleTop = true`, `restoreState = true` |

*Hidden Chrome Rule:* Bottom bar is **hidden** on Splash, Onboarding, Login, Signup, the entire WorkflowGraph (Steps 1–8), Processing Status, Video Preview, Audio Extraction, Social Downloader, Subscription, and Coming Soon detail pages to maximize canvas space.

---

## 3. Type-Safe Kotlin Route Definitions (`Routes.kt`)

```kotlin
package com.linguavision.ai.navigation

import kotlinx.serialization.Serializable

sealed interface Route {
    // Entry & Auth
    @Serializable data object Splash : Route
    @Serializable data object Onboarding : Route
    @Serializable data object AuthGraph : Route
    @Serializable data object Login : Route
    @Serializable data object Signup : Route

    // Main Bottom-Tab Destinations
    @Serializable data object MainGraph : Route
    @Serializable data object Home : Route
    @Serializable data object ProjectHistory : Route
    @Serializable data object Downloads : Route
    @Serializable data object Profile : Route

    // Combined Video Workflow Nested Graph (shared WorkflowViewModel)
    @Serializable data class WorkflowGraph(
        val initialUploadId: String? = null,
        val initialProjectId: String? = null,
        val startWithUrl: Boolean = false
    ) : Route
    @Serializable data object VideoUpload : Route                  // Screen 6
    @Serializable data object UrlInput : Route                     // Screen 7
    @Serializable data class LanguageSelection(                    // Screen 8
        val mode: LanguagePickerMode, // SOURCE, VOICE_TARGET, SUBTITLE_TARGET
        val currentCode: String? = null
    ) : Route
    @Serializable data object TranslationSettings : Route          // Screen 9
    @Serializable data object VideoQualitySelection : Route        // Screen 10
    @Serializable data object DeviceOptimization : Route           // Screen 11
    @Serializable data object SubtitleCustomization : Route        // Screen 12

    // Job Execution & Outputs
    @Serializable data class ProcessingStatus(val jobId: String) : Route  // Screen 13
    @Serializable data class VideoPreview(                                // Screen 14
        val generatedVideoId: String? = null,
        val jobId: String? = null,
        val localUri: String? = null
    ) : Route

    // Additional Feature Modules
    @Serializable data class AudioExtraction(val preselectedUploadId: String? = null) : Route // Screen 17
    @Serializable data object SocialDownloader : Route                                        // Screen 18
    @Serializable data class PremiumSubscription(val highlightFeature: String? = null) : Route // Screen 19
    @Serializable data class ComingSoon(val module: ComingSoonModule) : Route                 // Screen 21
}

@Serializable
enum class LanguagePickerMode { SOURCE, VOICE_TARGET, SUBTITLE_TARGET }

@Serializable
enum class ComingSoonModule { AI_CARTOON, VR_360, AI_ENHANCE }
```

---

## 4. Complete Screen-by-Screen Navigation Matrix (21 Screens)

| # | Screen | Route | Arguments | Entry Points | Primary Forward Actions | Back / Exit Behavior | Auth Guard |
| :- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | **Splash** | `Splash` | None | App launch | `Onboarding`, `AuthGraph`, or `MainGraph` (`popUpTo(Splash){ inclusive=true }`) | Exits app | Public |
| 2 | **Onboarding** | `Onboarding` | None | Splash (first run) | `AuthGraph` (`Skip` / `Get Started`, sets DataStore flag) | Exits app | Public |
| 3 | **Login** | `Login` | None | Splash / Onboarding / Logout / 401 expiry | `MainGraph` (clears AuthGraph) · `Signup` | Exits app | Public |
| 4 | **Signup** | `Signup` | None | Login | `MainGraph` (or email confirm dialog) · `Login` | Pops to Login | Public |
| 5 | **Home Dashboard** | `Home` | None | Bottom tab, Auth success | `WorkflowGraph`, `AudioExtraction`, `SocialDownloader`, `ProcessingStatus`, `VideoPreview`, `PremiumSubscription`, `ComingSoon` | Standard tab back / exit | Protected |
| 6 | **Video Upload** | `VideoUpload` | Scoped via `WorkflowGraph` | Home FAB/card, History | `TranslationSettings`, toggle to `UrlInput` | Pops WorkflowGraph (confirm if upload active) | Protected |
| 7 | **URL Input** | `UrlInput` | Scoped via `WorkflowGraph` | Home URL card, VideoUpload toggle | `TranslationSettings` (after validation) | Pops to previous or exits WorkflowGraph | Protected |
| 8 | **Language Selection** | `LanguageSelection` | `mode`, `currentCode` | `TranslationSettings`, `SubtitleCustomization` | Writes chosen code via `SavedStateHandle` / shared `WorkflowViewModel` & pops back | Pops without change | Protected |
| 9 | **Translation Settings** | `TranslationSettings` | Scoped | `VideoUpload`, `UrlInput`, `SocialDownloader` promote | `LanguageSelection(SOURCE\|VOICE_TARGET)`, `VideoQualitySelection`, `PremiumSubscription` (if locked) | Pops to input step (warns before discarding) | Protected |
| 10 | **Video Quality Selection** | `VideoQualitySelection` | Scoped | `TranslationSettings` | `DeviceOptimization`, `PremiumSubscription` (if `1080p–2160p` locked) | Pops to `TranslationSettings` | Protected |
| 11 | **Device Optimization** | `DeviceOptimization` | Scoped | `VideoQualitySelection` | `SubtitleCustomization`, `PremiumSubscription` (if locked preset) | Pops to `VideoQualitySelection` | Protected |
| 12 | **Subtitle Customization** | `SubtitleCustomization` | Scoped | `DeviceOptimization` | `LanguageSelection(SUBTITLE_TARGET)` · **Review Summary Sheet** → Submit → `ProcessingStatus(jobId)` (`popUpTo(WorkflowGraph){ inclusive=true }`) | Pops to `DeviceOptimization` | Protected |
| 13 | **Processing Status** | `ProcessingStatus` | `jobId` | Job submit, Home active card, History, Notification deep link | `VideoPreview(jobId)` on `completed` (`popUpTo(ProcessingStatus){ inclusive=true }`) · Retry on failure | Pops to `Home`/`History` (job continues on backend!) | Protected |
| 14 | **Video Preview** | `VideoPreview` | `generatedVideoId?`, `jobId?`, `localUri?` | `ProcessingStatus`, Home, History, Downloads | Download trigger (WorkManager), share sheet, `Downloads` | Pops to origin | Protected |
| 15 | **Downloads** | `Downloads` | None | Bottom tab | `VideoPreview(localUri=...)`, system share, delete confirm | Pops to `Home` | Protected |
| 16 | **Project History** | `ProjectHistory` | None | Bottom tab | `ProcessingStatus(jobId)`, `VideoPreview(jobId)`, `WorkflowGraph` | Pops to `Home` | Protected |
| 17 | **Audio Extraction** | `AudioExtraction` | `preselectedUploadId?` | Home card, VideoPreview secondary action | Runs export, plays inline, `Downloads`, `PremiumSubscription` (if locked format) | Pops to origin | Protected |
| 18 | **Social Media Downloader** | `SocialDownloader` | None | Home card | `WorkflowGraph(initialUploadId=promoted)` after download completes · `Downloads` | Pops to Home | Protected |
| 19 | **Premium Subscription** | `PremiumSubscription` | `highlightFeature?` | Home, Profile, any locked feature chip | Shows backend-loaded plan comparison & current usage (no fake checkout!) | Pops to origin | Protected |
| 20 | **User Profile** | `Profile` | None | Bottom tab | `PremiumSubscription`, `ComingSoon`, logout → `AuthGraph` (`popUpTo(0)`) | Pops to `Home` | Protected |
| 21 | **Coming Soon Pages** | `ComingSoon` | `module` | Home teaser strip, Profile | Local "Notify Me" toggle + info only | Pops to origin | Protected |

---

## 5. Deep Links & Notification Intents

Scheme: `linguavision://` (and future verified App Links `https://app.linguavision.ai/...`):

| URI Pattern | Target Route | Behavior |
| :--- | :--- | :--- |
| `linguavision://jobs/{jobId}` | `Route.ProcessingStatus(jobId)` | Fired when user taps processing/failure notification |
| `linguavision://preview/{jobId}` | `Route.VideoPreview(jobId = jobId)` | Fired when user taps "Video Ready!" notification |
| `linguavision://downloads` | `Route.Downloads` | Fired when user taps download-complete notification |
| `linguavision://subscription` | `Route.PremiumSubscription()` | Optional promotional/quota-limit entry |

*Auth Guard for Deep Links:* If a cold-start deep link arrives while logged out, stash the pending URI in memory, navigate to `Route.Login`, and replay the destination immediately after successful sign-in.

---

## 6. Global Auth Expiry & Workflow Exit Safety Rules
1. **Session Expiry (`401` refresh failed):** Global `AuthStateFlow` emits `Unauthenticated` → `AppNavHost` navigates immediately to `Route.AuthGraph` with `popUpTo(0) { inclusive = true }` and clears sensitive in-memory ViewModel state.
2. **Back-Stack Cleanup on Job Submit:** Submitting a job clears `WorkflowGraph` from the back stack (`popUpTo<Route.WorkflowGraph> { inclusive = true }`) so pressing Back on `ProcessingStatus` returns cleanly to `Home` instead of re-entering the finished form.
3. **Skip-Friendly Workflow Stepper:** Inside `WorkflowGraph`, a top progress stepper (`Input → Voice → Quality → Device → Subtitles → Review`) allows tapping completed steps directly and clearly displays `"Optional · Skipped"` badges for untouched features.
4. **Screen Transition Animations:**
   - Bottom tab switches: subtle crossfade (`180ms`).
   - Workflow step forward/back: horizontal slide + fade (`260ms`, `FastOutSlowInEasing`).
   - Modal/detail sheets (`LanguageSelection`, `PremiumSubscription`, `ComingSoon`): slide up vertically (`280ms`).
