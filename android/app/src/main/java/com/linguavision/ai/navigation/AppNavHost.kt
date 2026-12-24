package com.linguavision.ai.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.linguavision.ai.core.common.PreviewJobStore
import com.linguavision.ai.domain.model.ComingSoonFeature
import com.linguavision.ai.feature.auth.AuthViewModel
import com.linguavision.ai.feature.entry.LoginScreen
import com.linguavision.ai.feature.entry.OnboardingScreen
import com.linguavision.ai.feature.entry.SignupScreen
import com.linguavision.ai.feature.entry.SplashScreen
import com.linguavision.ai.feature.history.DownloadsScreen
import com.linguavision.ai.feature.history.ProjectHistoryScreen
import com.linguavision.ai.feature.home.HomeDashboardScreen
import com.linguavision.ai.feature.jobs.ProcessingStatusScreen
import com.linguavision.ai.feature.jobs.ProcessingViewModel
import com.linguavision.ai.feature.jobs.VideoPreviewScreen
import com.linguavision.ai.feature.jobs.VideoPreviewViewModel
import com.linguavision.ai.feature.main.MainAppViewModel
import com.linguavision.ai.feature.profile.ComingSoonDetailScreen
import com.linguavision.ai.feature.profile.PremiumSubscriptionScreen
import com.linguavision.ai.feature.profile.UserProfileScreen
import com.linguavision.ai.feature.tools.AudioExtractionScreen
import com.linguavision.ai.feature.tools.SocialDownloaderScreen
import com.linguavision.ai.feature.tools.ToolsViewModel
import com.linguavision.ai.feature.workflow.DeviceOptimizationScreen
import com.linguavision.ai.feature.workflow.LanguageSelectionScreen
import com.linguavision.ai.feature.workflow.SubtitleCustomizationScreen
import com.linguavision.ai.feature.workflow.TranslationSettingsScreen
import com.linguavision.ai.feature.workflow.UrlInputScreen
import com.linguavision.ai.feature.workflow.VideoQualityScreen
import com.linguavision.ai.feature.workflow.VideoUploadScreen
import com.linguavision.ai.feature.workflow.WorkflowViewModel

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = mainBottomTabs.any { currentDestination?.hasRoute(it.route::class) == true }
    val authVm: AuthViewModel = hiltViewModel()
    val mainVm: MainAppViewModel = hiltViewModel()
    val authState by authVm.uiState.collectAsStateWithLifecycle()
    val mainState by mainVm.uiState.collectAsStateWithLifecycle()
    val cachedDownloads by mainVm.cachedDownloads.collectAsStateWithLifecycle()

    LaunchedEffect(authState.isAuthenticated, mainState.isLiveSession) {
        if (!authState.isAuthenticated && mainState.isLiveSession) {
            navController.navigate(Route.AuthGraph) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Route.Splash,
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. Splash
            composable<Route.Splash> {
                SplashScreen(
                    onFinished = {
                        if (authState.isAuthenticated) {
                            mainVm.refreshIfAuthenticated()
                            navController.navigate(Route.MainGraph) {
                                popUpTo<Route.Splash> { inclusive = true }
                            }
                        } else {
                            navController.navigate(Route.Onboarding) {
                                popUpTo<Route.Splash> { inclusive = true }
                            }
                        }
                    }
                )
            }

            // 2. Onboarding
            composable<Route.Onboarding> {
                OnboardingScreen(
                    onComplete = {
                        navController.navigate(Route.AuthGraph) {
                            popUpTo<Route.Onboarding> { inclusive = true }
                        }
                    }
                )
            }

            // Nested Auth Graph (Screens 3 & 4)
            navigation<Route.AuthGraph>(startDestination = Route.Login) {
                composable<Route.Login> {
                    LaunchedEffect(authState.isAuthenticated) {
                        if (authState.isAuthenticated) {
                            mainVm.refreshIfAuthenticated()
                            navController.navigate(Route.MainGraph) {
                                popUpTo<Route.AuthGraph> { inclusive = true }
                            }
                        }
                    }
                    LoginScreen(
                        authState = authState,
                        onSignIn = authVm::signIn,
                        onPreviewBypass = {
                            mainVm.refreshIfAuthenticated()
                            navController.navigate(Route.MainGraph) {
                                popUpTo<Route.AuthGraph> { inclusive = true }
                            }
                        },
                        onNavigateToSignup = {
                            authVm.clearMessages()
                            navController.navigate(Route.Signup)
                        }
                    )
                }
                composable<Route.Signup> {
                    LaunchedEffect(authState.isAuthenticated) {
                        if (authState.isAuthenticated) {
                            mainVm.refreshIfAuthenticated()
                            navController.navigate(Route.MainGraph) {
                                popUpTo<Route.AuthGraph> { inclusive = true }
                            }
                        }
                    }
                    SignupScreen(
                        authState = authState,
                        onSignUp = authVm::signUp,
                        onNavigateToLogin = {
                            authVm.clearMessages()
                            navController.popBackStack()
                        }
                    )
                }
            }

            // Nested Main Bottom-Tab Graph (Screens 5, 15, 16, 20)
            navigation<Route.MainGraph>(startDestination = Route.Home) {
                composable<Route.Home> {
                    HomeDashboardScreen(
                        mainState = mainState,
                        onStartUploadWorkflow = { navController.navigate(Route.WorkflowGraph) },
                        onStartUrlWorkflow = {
                            navController.navigate(Route.WorkflowGraph)
                            navController.navigate(Route.UrlInput)
                        },
                        onOpenAudioExtract = { navController.navigate(Route.AudioExtraction) },
                        onOpenSocialDownloader = { navController.navigate(Route.SocialDownloader) },
                        onOpenSubscription = { navController.navigate(Route.PremiumSubscription()) },
                        onOpenHistory = {
                            navController.navigate(Route.ProjectHistory) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenJob = { jobId -> navController.navigate(Route.ProcessingStatus(jobId)) },
                        onOpenComingSoon = { module -> navController.navigate(Route.ComingSoon(module.name)) }
                    )
                }

                composable<Route.ProjectHistory> {
                    ProjectHistoryScreen(
                        jobs = mainState.jobs,
                        statusNotice = mainState.statusNotice,
                        onOpenJob = { jobId -> navController.navigate(Route.ProcessingStatus(jobId)) },
                        onStartNewWorkflow = { navController.navigate(Route.WorkflowGraph) }
                    )
                }

                composable<Route.Downloads> {
                    DownloadsScreen(
                        downloads = cachedDownloads,
                        isLiveSession = mainState.isLiveSession,
                        statusNotice = mainState.statusNotice,
                        onOpenPreview = { id -> navController.navigate(Route.VideoPreview(id)) },
                        onStartNewWorkflow = { navController.navigate(Route.WorkflowGraph) }
                    )
                }

                composable<Route.Profile> {
                    UserProfileScreen(
                        profile = mainState.profile,
                        isLiveSession = mainState.isLiveSession,
                        onOpenSubscription = { navController.navigate(Route.PremiumSubscription()) },
                        onOpenComingSoon = { module -> navController.navigate(Route.ComingSoon(module.name)) },
                        onLogout = {
                            mainVm.resetOnLogout()
                            authVm.logout()
                            navController.navigate(Route.AuthGraph) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }

            // Nested Combined Video Workflow Graph (Screens 6-12 sharing WorkflowViewModel!)
            navigation<Route.WorkflowGraph>(startDestination = Route.VideoUpload) {
                composable<Route.VideoUpload> { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    val activePlan = mainState.plans.firstOrNull { it.tier == mainState.profile.planTier }
                    LaunchedEffect(activePlan) { activePlan?.let(vm::syncActivePlan) }
                    VideoUploadScreen(
                        uiState = state,
                        onSelectMedia = vm::selectLocalMedia,
                        onTitleChange = vm::updateProjectTitle,
                        onSwitchToUrl = { navController.navigate(Route.UrlInput) },
                        onNext = { navController.navigate(Route.TranslationSettings) },
                        onBack = { navController.popBackStack<Route.WorkflowGraph>(inclusive = true) }
                    )
                }

                composable<Route.UrlInput> { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    UrlInputScreen(
                        uiState = state,
                        onUrlChanged = vm::onUrlChanged,
                        onConfirmUrl = {
                            if (vm.confirmAuthorizedUrl()) {
                                navController.navigate(Route.TranslationSettings)
                            }
                        },
                        onSwitchToUpload = { navController.popBackStack() },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Route.LanguageSelection> { entry ->
                    val args = entry.toRoute<Route.LanguageSelection>()
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    val current = when (args.mode) {
                        LanguagePickerMode.SOURCE -> state.draft.sourceLangOverride
                        LanguagePickerMode.VOICE_TARGET -> state.draft.targetVoiceLang
                        LanguagePickerMode.SUBTITLE_TARGET -> state.draft.targetSubtitleLang
                    }
                    LanguageSelectionScreen(
                        mode = args.mode,
                        currentCode = current,
                        onSelect = { code ->
                            vm.selectLanguage(args.mode, code)
                            navController.popBackStack()
                        },
                        onOpenSubscription = { feat -> navController.navigate(Route.PremiumSubscription(feat)) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Route.TranslationSettings> { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    TranslationSettingsScreen(
                        uiState = state,
                        vm = vm,
                        onPickLanguage = { mode -> navController.navigate(Route.LanguageSelection(mode)) },
                        onOpenSubscription = { feat -> navController.navigate(Route.PremiumSubscription(feat)) },
                        onNext = { navController.navigate(Route.VideoQualitySelection) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Route.VideoQualitySelection> { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    VideoQualityScreen(
                        uiState = state,
                        vm = vm,
                        onOpenSubscription = { feat -> navController.navigate(Route.PremiumSubscription(feat)) },
                        onNext = { navController.navigate(Route.DeviceOptimization) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Route.DeviceOptimization> { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    DeviceOptimizationScreen(
                        uiState = state,
                        vm = vm,
                        onOpenSubscription = { feat -> navController.navigate(Route.PremiumSubscription(feat)) },
                        onNext = { navController.navigate(Route.SubtitleCustomization) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<Route.SubtitleCustomization> { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry<Route.WorkflowGraph>() }
                    val vm: WorkflowViewModel = hiltViewModel(parent)
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    val useLive = vm.canUseLiveBackend
                    SubtitleCustomizationScreen(
                        uiState = state,
                        vm = vm,
                        isLiveBackend = useLive,
                        onPickSubtitleLanguage = {
                            navController.navigate(Route.LanguageSelection(LanguagePickerMode.SUBTITLE_TARGET))
                        },
                        onOpenSubscription = { feat -> navController.navigate(Route.PremiumSubscription(feat)) },
                        onSubmitJob = {
                            if (useLive) {
                                vm.submitRealVideoJob { createdJobId ->
                                    navController.navigate(Route.ProcessingStatus(createdJobId)) {
                                        popUpTo<Route.WorkflowGraph> { inclusive = true }
                                    }
                                }
                            } else {
                                val job = vm.buildPreviewJobIfValid()
                                if (job != null) {
                                    PreviewJobStore.save(job, state.plannedStages)
                                    navController.navigate(Route.ProcessingStatus(job.id)) {
                                        popUpTo<Route.WorkflowGraph> { inclusive = true }
                                    }
                                }
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            // 13. Processing Status
            composable<Route.ProcessingStatus> { entry ->
                val args = entry.toRoute<Route.ProcessingStatus>()
                val stored = PreviewJobStore.get(args.jobId)
                val processingVm: ProcessingViewModel = hiltViewModel()
                val liveState by processingVm.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(args.jobId) {
                    processingVm.startWatching(args.jobId)
                }
                ProcessingStatusScreen(
                    jobId = args.jobId,
                    previewJob = stored?.first,
                    plannedStages = stored?.second.orEmpty(),
                    liveState = liveState,
                    onCancel = { processingVm.cancelActiveJob(args.jobId) },
                    onRetry = { processingVm.retryActiveJob(args.jobId) },
                    onOpenPreviewScreen = { navController.navigate(Route.VideoPreview(args.jobId)) },
                    onBackHome = {
                        navController.navigate(Route.Home) {
                            popUpTo<Route.MainGraph> { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                )
            }

            // 14. Video Preview
            composable<Route.VideoPreview> { entry ->
                val args = entry.toRoute<Route.VideoPreview>()
                val previewVm: VideoPreviewViewModel = hiltViewModel()
                val previewState by previewVm.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(args.jobId) {
                    previewVm.loadOutputForJob(args.jobId)
                }
                VideoPreviewScreen(
                    jobId = args.jobId,
                    previewState = previewState,
                    onRefreshUrl = previewVm::refreshPlaybackUrl,
                    onPlaybackError = previewVm::onPlaybackError,
                    onSaveToDevice = previewVm::downloadOutputToDevice,
                    onBack = { navController.popBackStack() },
                    onOpenDownloads = {
                        navController.navigate(Route.Downloads) {
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            // 17. Audio Extraction
            composable<Route.AudioExtraction> {
                val toolsVm: ToolsViewModel = hiltViewModel()
                val audioState by toolsVm.audioState.collectAsStateWithLifecycle()
                val activePlan = mainState.plans.firstOrNull { it.tier == mainState.profile.planTier }
                    ?: com.linguavision.ai.domain.repository.PreviewCatalog.freePlan
                AudioExtractionScreen(
                    activePlan = activePlan,
                    uiState = audioState,
                    isLiveReady = toolsVm.isLiveReady,
                    onExtract = { uri, name, mime, size, track, lang, fmt ->
                        toolsVm.submitAudioExtraction(uri, name, mime, size, track, lang, fmt, activePlan)
                    },
                    onSaveAudio = toolsVm::saveAudioToDevice,
                    onClearMessages = toolsVm::clearAudioMessages,
                    onBack = { navController.popBackStack() },
                    onOpenSubscription = { feat -> navController.navigate(Route.PremiumSubscription(feat)) }
                )
            }

            // 18. Social Media Downloader
            composable<Route.SocialDownloader> {
                val toolsVm: ToolsViewModel = hiltViewModel()
                val downloaderState by toolsVm.downloaderState.collectAsStateWithLifecycle()
                SocialDownloaderScreen(
                    uiState = downloaderState,
                    isLiveReady = toolsVm.isLiveReady,
                    onInspect = toolsVm::inspectUrl,
                    onStartDownload = toolsVm::startDownload,
                    onSaveToDevice = toolsVm::saveCompletedDownloadToDevice,
                    onBack = { navController.popBackStack() },
                    onSendToWorkflow = { navController.navigate(Route.WorkflowGraph) }
                )
            }

            // 19. Premium Subscription
            composable<Route.PremiumSubscription> { entry ->
                val args = entry.toRoute<Route.PremiumSubscription>()
                PremiumSubscriptionScreen(
                    highlightFeature = args.highlightFeature,
                    plans = mainState.plans,
                    onBack = { navController.popBackStack() }
                )
            }

            // 21. Coming Soon Detail
            composable<Route.ComingSoon> { entry ->
                val args = entry.toRoute<Route.ComingSoon>()
                val module = ComingSoonFeature.entries.firstOrNull { it.name == args.moduleKey }
                    ?: ComingSoonFeature.AI_CARTOON
                ComingSoonDetailScreen(
                    feature = module,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        if (showBottomBar) {
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                LinguaBottomBar(
                    isTabSelected = { route -> currentDestination?.hasRoute(route::class) == true },
                    onTabSelected = { route ->
                        navController.navigate(route) {
                            popUpTo<Route.Home> { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onCreateClick = { navController.navigate(Route.WorkflowGraph) }
                )
            }
        }
    }
}
