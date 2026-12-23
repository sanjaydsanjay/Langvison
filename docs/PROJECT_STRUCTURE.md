# LinguaVision AI — Project Structure

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Repository Layout:** Clean monorepo separating native **Android Kotlin** (`android/`), **Python FastAPI + Celery** (`backend/`), **Docker infra** (`infra/`), and **engineering docs** (`docs/`).

---

## 1. Root Repository Tree

```text
languagetrans/
├── MEMORY.md                        # Persistent build log & progress memory (updated per milestone)
├── README.md                        # Setup guide, architecture summary, quick-start commands
├── .gitignore                       # Ignores .env, build/, .gradle/, __pycache__/, *.apk, *.keystore, models/
├── .env.example                     # Documented environment variable template (zero real secrets)
├── docs/                            # Engineering documentation (Phase 0)
│   ├── PRD.md
│   ├── TRD.md
│   ├── SYSTEM_ARCHITECTURE.md
│   ├── TECH_STACK.md
│   ├── DATABASE_DESIGN.md
│   ├── API_DOCUMENTATION.md
│   ├── PROJECT_STRUCTURE.md
│   ├── NAVIGATION.md
│   ├── IMPLEMENTATION_PLAN.md
│   └── DEVELOPMENT_TASKS.md
├── infra/
│   ├── docker-compose.yml           # Local stack: postgres, redis, minio, api, worker-media, worker-downloads, beat
│   ├── docker-compose.gpu.yml       # Optional NVIDIA GPU override adding worker-ai
│   ├── Dockerfile.api               # Lightweight FastAPI image
│   ├── Dockerfile.worker-media      # Debian Slim + FFmpeg + libass + HarfBuzz + Noto Sans Indic fonts
│   ├── Dockerfile.worker-ai         # CUDA + PyTorch + faster-whisper + IndicTrans2 + Indic Parler-TTS
│   └── scripts/
│       └── init_minio.py            # Creates private buckets & 24h intermediate/ lifecycle rule
├── backend/                         # Python 3.11+ FastAPI + Celery modular backend
└── android/                         # 100% Native Kotlin 2.x Android Studio project
```

---

## 2. Backend Tree (`backend/`)

```text
backend/
├── pyproject.toml                   # Dependencies, ruff, mypy, pytest configs
├── requirements-api.txt             # Slim dependencies for API pod (no torch/ML bloat!)
├── requirements-media.txt           # FFmpeg/pysubs2/librosa worker deps
├── requirements-ai.txt              # Heavy ML/GPU deps (faster-whisper, whisperx, indictrans2, parler-tts)
├── alembic.ini
├── alembic/
│   ├── env.py                       # Sync/async migration runner
│   └── versions/
│       ├── 0001_initial_schema.py
│       ├── 0002_rls_policies.py
│       └── 0003_seed_plans_and_languages.py
├── app/
│   ├── __init__.py
│   ├── main.py                      # FastAPI app factory, CORS, exception handlers, router registration
│   ├── core/
│   │   ├── config.py                # Pydantic BaseSettings (env vars, provider flags, limits)
│   │   ├── security.py              # Supabase JWT/JWKS validation, CurrentUser dependency
│   │   ├── rate_limit.py            # Redis sliding-window rate limiter dependency
│   │   ├── exceptions.py            # Domain exceptions + standard error envelope handlers
│   │   ├── logging.py               # structlog JSON setup + request_id middleware
│   │   ├── storage.py               # S3/MinIO/Supabase presigned PUT/GET, HEAD, delete, lifecycle helpers
│   │   ├── ssrf.py                  # DNS resolution, private-IP blocklist, redirect-safe URL fetcher
│   │   └── redis_client.py          # Async Redis pool + Pub/Sub helpers
│   ├── db/
│   │   ├── session.py               # AsyncEngine (API) + SyncEngine (Celery)
│   │   ├── base.py                  # DeclarativeBase + TimestampMixin
│   │   └── models/
│   │       ├── __init__.py
│   │       ├── plan_config.py
│   │       ├── profile.py
│   │       ├── subscription.py
│   │       ├── language.py
│   │       ├── project.py
│   │       ├── uploaded_video.py
│   │       ├── video_job.py
│   │       ├── translation_job.py
│   │       ├── subtitle.py
│   │       ├── generated_video.py
│   │       ├── audio_export.py
│   │       ├── download_job.py
│   │       └── usage_record.py
│   ├── modules/
│   │   ├── health/                  # router.py (/live, /ready, /capabilities)
│   │   ├── users/                   # router.py, schemas.py, service.py
│   │   ├── subscriptions/           # router.py, schemas.py, service.py (entitlements + quota ledger)
│   │   ├── languages/               # router.py, schemas.py, repository.py
│   │   ├── projects/                # router.py, schemas.py, service.py, repository.py
│   │   ├── uploads/                 # router.py, schemas.py, service.py, magic_bytes.py
│   │   ├── video_jobs/              # router.py, schemas.py, service.py, planner.py (conditional DAG)
│   │   ├── media_engine/            # ffprobe.py, ffmpeg_builder.py, runner.py (-progress parser), presets.py
│   │   ├── transcription/           # base.py (ASRProvider/AlignmentProvider), faster_whisper.py, whisperx_align.py
│   │   ├── translation/             # base.py, nlp_preprocess.py (spaCy + indic-nlp), indictrans2.py, registry.py
│   │   ├── tts/                     # base.py (TTSProvider), indic_parler.py, cloud_adapter.py, piper_adapter.py, sync_mixer.py
│   │   ├── subtitles/               # generator.py (pysubs2), line_wrapper.py, styles.py (ASS/SRT/VTT)
│   │   ├── audio/                   # router.py, schemas.py, service.py, separation.py (Demucs), diarization.py (Pyannote)
│   │   ├── downloads/               # router.py, schemas.py, service.py, adapters/ (direct_http.py, official_youtube.py, ...)
│   │   └── ws/                      # router.py (first-frame auth + Redis Pub/Sub bridge)
│   └── workers/
│       ├── celery_app.py            # Celery config, queues (media_cpu, ai_gpu, priority, downloads), Beat schedule
│       ├── events.py                # Redis Pub/Sub progress publisher (throttled <= 2 Hz)
│       ├── probe_tasks.py           # probe_video_task
│       ├── media_tasks.py           # ffmpeg_render_task, audio_extract_task
│       ├── ai_tasks.py              # run_video_pipeline_task (shared ASR + conditional DAG)
│       ├── download_tasks.py        # download_authorized_media_task
│       └── cleanup_tasks.py         # purge_expired_artifacts_task, purge_orphaned_uploads_task
└── tests/
    ├── conftest.py
    ├── unit/
    │   ├── test_ffmpeg_builder.py   # Verifies -c:v copy / -c:a copy & crop/pad math
    │   ├── test_ssrf.py
    │   ├── test_magic_bytes.py
    │   ├── test_subtitle_wrap.py    # Includes Kannada Unicode tests
    │   ├── test_dag_planner.py
    │   └── test_entitlements.py
    ├── integration/
    │   ├── test_auth_and_rls.py
    │   ├── test_uploads_flow.py
    │   ├── test_jobs_api.py
    │   ├── test_ws_progress.py
    │   └── test_downloads_api.py
    └── fixtures/                    # Tiny synthetic test video/audio clips
```

---

## 3. Android Kotlin Tree (`android/`)

**Application ID / Base Package:** `com.linguavision.ai`

```text
android/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   └── libs.versions.toml           # Single version catalog for Kotlin, Compose, Hilt, Media3, Room, Retrofit
└── app/
    ├── build.gradle.kts             # BuildTypes (debug, staging, release), BuildConfig public URLs only
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml  # Permissions (INTERNET, POST_NOTIFICATIONS), no legacy WRITE_EXTERNAL_STORAGE
        │   ├── res/
        │   │   ├── font/            # Inter / Plus Jakarta Sans + Noto Sans Kannada/Devanagari/Tamil/Telugu
        │   │   ├── xml/network_security_config.xml
        │   │   ├── values/strings.xml, themes.xml
        │   │   └── drawable/        # Adaptive launcher icons, brand logo vector
        │   └── java/com/linguavision/ai/
        │       ├── LinguaVisionApp.kt       # @HiltAndroidApp + HiltWorkerFactory
        │       ├── MainActivity.kt          # Edge-to-edge Compose host + deep link forwarding
        │       ├── core/
        │       │   ├── designsystem/
        │       │   │   ├── theme/           # Color.kt (Dark Navy, Purple/Cyan), Type.kt, Shape.kt, Theme.kt
        │       │   │   └── components/      # GradientButton, GlassCard, QuotaRing, UpscaleBanner, StageStepper, EmptyState, ErrorBanner
        │       │   ├── network/
        │       │   │   ├── ApiService.kt    # Retrofit /api/v1 endpoints
        │       │   │   ├── AuthInterceptor.kt
        │       │   │   ├── TokenAuthenticator.kt   # Single-flight JWT refresh
        │       │   │   ├── JobWebSocketClient.kt   # First-frame auth + reconnect + backoff
        │       │   │   ├── StreamingUploadRequestBody.kt
        │       │   │   └── dto/             # Kotlinx @Serializable request/response DTOs
        │       │   ├── security/
        │       │   │   └── SecureTokenStore.kt     # Android Keystore-backed encrypted token persistence
        │       │   ├── database/
        │       │   │   ├── AppDatabase.kt
        │       │   │   ├── dao/             # ProjectDao, LanguageDao, DownloadDao, JobCacheDao
        │       │   │   └── entity/
        │       │   ├── datastore/
        │       │   │   └── UserPrefsDataStore.kt   # onboarding_done, last settings, UI prefs
        │       │   ├── media/
        │       │   │   ├── LocalMediaInspector.kt  # OpenDocument URI metadata helper
        │       │   │   ├── MediaStoreSaver.kt      # Scoped storage saver (Movies/Music/Documents)
        │       │   │   └── PreTrimHelper.kt        # Optional Media3 Transformer helper
        │       │   ├── workers/
        │       │   │   ├── VideoUploadWorker.kt    # CoroutineWorker streaming PUT + progress notification
        │       │   │   └── MediaDownloadWorker.kt  # CoroutineWorker streaming GET + MediaStore save
        │       │   ├── common/
        │       │   │   └── AppResult.kt            # Sealed result + domain error mapping
        │       │   └── di/
        │       │       ├── NetworkModule.kt
        │       │       ├── DatabaseModule.kt
        │       │       ├── RepositoryModule.kt
        │       │       └── DispatchersModule.kt
        │       ├── domain/                         # Pure Kotlin (zero Android imports!)
        │       │   ├── model/                      # User, PlanConfig, Language, Project, VideoAsset, JobDraft, VideoJob, SubtitleStyle, AudioExport, DownloadJob
        │       │   ├── repository/                 # Interfaces for all repositories
        │       │   └── usecase/                    # ValidateJobDraftUseCase, EstimateUpscaleUseCase, CheckEntitlementUseCase, FormatJobSummaryUseCase
        │       ├── data/
        │       │   ├── mapper/                     # DTO <-> Entity <-> Domain mappers
        │       │   └── repository/                 # AuthRepositoryImpl, ProfileRepositoryImpl, UploadRepositoryImpl, JobRepositoryImpl, LanguageRepositoryImpl, AudioRepositoryImpl, DownloadRepositoryImpl, SubscriptionRepositoryImpl
        │       ├── navigation/
        │       │   ├── Routes.kt                   # @Serializable type-safe routes (all 21 screens)
        │       │   ├── AppNavHost.kt               # Root + nested Auth / Main / Workflow graphs
        │       │   ├── BottomNavBar.kt             # Home, Create, History, Downloads, Profile
        │       │   └── DeepLinks.kt
        │       └── feature/                        # 1 package per cohesive screen group
        │           ├── splash/
        │           ├── onboarding/
        │           ├── auth/                       # LoginScreen + SignupScreen + AuthViewModel
        │           ├── home/                       # HomeDashboardScreen + HomeViewModel
        │           ├── workflow/                   # Shared WorkflowViewModel (scoped to WorkflowGraph!)
        │           │   ├── upload/                 # VideoUploadScreen
        │           │   ├── urlinput/               # UrlInputScreen
        │           │   ├── language/               # LanguageSelectionScreen
        │           │   ├── translation/            # TranslationSettingsScreen
        │           │   ├── quality/                # VideoQualityScreen
        │           │   ├── deviceopt/              # DeviceOptimizationScreen
        │           │   ├── subtitles/              # SubtitleCustomizationScreen
        │           │   └── review/                 # Summary confirmation bottom sheet / step
        │           ├── processing/                 # ProcessingStatusScreen + ProcessingViewModel
        │           ├── preview/                    # VideoPreviewScreen (Media3 ExoPlayer) + PreviewViewModel
        │           ├── downloads/                  # DownloadsScreen + DownloadsViewModel
        │           ├── history/                    # ProjectHistoryScreen + HistoryViewModel
        │           ├── audioextract/               # AudioExtractionScreen + AudioExtractViewModel
        │           ├── socialdownloader/           # SocialDownloaderScreen + SocialDownloaderViewModel
        │           ├── subscription/               # PremiumSubscriptionScreen + SubscriptionViewModel
        │           ├── profile/                    # UserProfileScreen + ProfileViewModel
        │           └── comingsoon/                 # ComingSoonDetailScreen (Cartoon / 360 VR / AI Enhance)
        └── test/java/com/linguavision/ai/          # JVM unit tests (ViewModels, UseCases, Mappers, Authenticator)
        └── androidTest/java/com/linguavision/ai/   # Compose UI tests & Room instrumentation tests
```

---

## 4. Architectural File Rules
1. **Strict Single Responsibility:** Composables do **not** call Retrofit, Room, or `WorkManager` directly—only `ViewModel` callbacks.
2. **Scoped Workflow State:** Steps 1–8 share a single `WorkflowViewModel` scoped to the `WorkflowGraph` NavBackStackEntry so user selections survive screen changes and clear automatically on submission or exit.
3. **Zero Java Code:** All Android files use `.kt` or `.kts`.
4. **No Large Binaries in Git:** Model weights, `.mp4` test fixtures > 5 MB, APKs, and keystores stay excluded via `.gitignore`.
