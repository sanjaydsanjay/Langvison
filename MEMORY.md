# MEMORY.md — LinguaVision AI Project Log

> **Rule:** Update this file whenever a milestone, feature, architectural decision, or notable piece of work is completed.

## Project Summary
- **Project Name:** LinguaVision AI
- **Type:** 100% Native **Android Kotlin** mobile app (`com.linguavision.ai`) + separate Python **FastAPI / Celery / AI** backend
- **Core Objective:** Multilingual video translation/dubbing (e.g., Hindi → Kannada), independent subtitle generation/translation, video quality conversion (`360p–2160p`), device optimization, audio extraction, and authorized social media video downloading — with backend-configurable Free/Premium plans.
- **Current Phase:** Phase 5B complete (full backend/Android contract & security audit, `T4.GAP6` `DELETE /jobs/{id}` closed, Android reactive auth expiry + screen bugfixes, offline unit tests added; WSL updating to `3.0.5` / Docker blocked; Phase 6 AI NOT started)

## Key Technical & License Decisions
- **Android Client:** Kotlin 2.x, Gradle Kotlin DSL, Jetpack Compose, Material 3 (Dark Navy + Purple/Cyan gradient), Navigation Compose (type-safe `@Serializable` routes for all 21 screens), ViewModel + `StateFlow`, Coroutines, Hilt, Retrofit/OkHttp + Kotlinx Serialization, Room, DataStore, Keystore-encrypted token store, WorkManager, Media3 ExoPlayer & Transformer, Coil.
- **Backend:** Python 3.11+, FastAPI, Pydantic v2, SQLAlchemy 2.0 (async), Alembic, PostgreSQL 16 (Supabase + RLS), Redis, Celery (`media_cpu`, `ai_gpu`, `priority`, `downloads`), WebSockets (first-frame JWT auth + Redis Pub/Sub), Docker, S3/MinIO private storage.
- **AI / NLP Commercial-Safe Defaults:**
  - ASR: `faster-whisper` (MIT)
  - Alignment (optional): `WhisperX` (BSD-2-Clause) — note: **no built-in default Kannada align model**; explicit HF `wav2vec2` checkpoint required via `languages.align_model_id` or fallback to segment timestamps
  - NLP: `spaCy` (MIT, Latin/English; blank-only `kn` tokenizer) + `indic-nlp-library` / `IndicTransToolkit` (MIT) for Indic languages
  - Translation: `IndicTrans2` (MIT) for EN↔Indic & Indic↔Indic (including Hindi↔Kannada)
  - TTS: `Indic Parler-TTS` (Apache 2.0) + pluggable Cloud TTS adapter
  - Optional: `pyannote.audio` (MIT code, gated HF weights, requires `HF_TOKEN`), `Demucs` (MIT code, audit pretrained MUSDB18 weight terms)
- **Non-Commercial / Incompatible Models Flagged (Disabled by Default):**
  - `NLLB-200` weights & `SeamlessM4T v2`: **CC-BY-NC 4.0** (non-commercial)
  - `XTTS-v2`: **CPML** (non-commercial) and **does NOT natively support Kannada**
  - `Piper TTS`: GPL-3.0-or-later engine; community Kannada voices inherit Lessac/Blizzard-2013 research terms (non-commercial)
- **Media Rendering Gotcha:** `Dockerfile.worker-media` must include `libass` + HarfBuzz + FriBidi + `Noto Sans Kannada` / Indic fonts so burned-in subtitles render cleanly without missing glyphs.
- **Honesty & Compliance:** Zero fake AI outputs or fake progress; SSRF defense; `shell=False` FFmpeg calls; authorized URLs/official APIs only for Social Media Downloader; no client-side provider secrets.

## Work Log

### 2026-12-23 — Phase 0 Documentation Completed
Created `MEMORY.md` and all 10 detailed specification documents under `docs/`:
1. `docs/PRD.md` — Product vision, personas, configurable Free/Premium tiers, FRs for 4 independent optional features + combined 10-step workflow + Social Downloader + Audio Extraction + Coming Soon modules, 21-screen inventory, UI/UX tokens, NFRs, risks.
2. `docs/TRD.md` — Engineering mandates, 10-stage AI/NLP pipeline spec, known model caveats, FFmpeg/filter specs, Android Kotlin architecture & streaming specs, security controls, testing & deployment specs.
3. `docs/SYSTEM_ARCHITECTURE.md` — Full Mermaid architecture, Kotlin layering, FastAPI module boundaries, upload/DAG/WebSocket sequence diagrams, job state machine, worker pools, storage layout, trust zones.
4. `docs/TECH_STACK.md` — Complete Android Kotlin, Python backend, media/subtitle stack, AI/NLP license & commercial-use audit matrix, NLP toolkit breakdown, hardware profiles.
5. `docs/DATABASE_DESIGN.md` — ER diagram, full PostgreSQL DDL for 12 required core tables (`profiles`, `subscriptions`, `projects`, `uploaded_videos`, `video_jobs`, `translation_jobs`, `languages`, `subtitles`, `generated_videos`, `audio_exports`, `download_jobs`, `usage_records`) + `plan_configs`, constraints, indexes, RLS policies, Alembic migration plan.
6. `docs/API_DOCUMENTATION.md` — REST `/api/v1` endpoint contracts, error envelope & codes, request/response JSON examples, first-frame JWT WebSocket protocol, rate limits.
7. `docs/PROJECT_STRUCTURE.md` — Complete monorepo tree (`infra/`, `backend/`, `android/app/src/main/java/com/linguavision/ai/...`).
8. `docs/NAVIGATION.md` — Full Compose Navigation graph Mermaid diagram, bottom nav rules, type-safe `@Serializable` `Routes.kt`, 21-screen matrix, deep links, auth-expiry & back-stack handling.
9. `docs/IMPLEMENTATION_PLAN.md` — Phase 0–4 roadmap + future backlog, 9-step per-feature implementation loop, exit gates, dependency checkpoints.
10. `docs/DEVELOPMENT_TASKS.md` — Phase-wise actionable checklist (`T0.1`–`T4.5` + `TF.1`–`TF.4`) with explicit dependencies.

### 2026-12-23 — Frontend-First Android Kotlin App Scaffolded (All 21 Screens)
Per user direction ("frontend first, then backend"), scaffolded the **100% native Android Kotlin** project under `android/` (`com.linguavision.ai`, AGP `8.7.3`, Kotlin `2.0.21`, KSP `2.0.21-1.0.28`, Hilt `2.52`, Compose BOM `2024.12.01`, Navigation Compose `2.8.5`, Media3 `1.5.1`) plus root `.gitignore`, `.env.example`, and `README.md`:
- **Design System:** Dark Navy (`#0A0F1E`/`#11182C`) + Purple (`#7C3AED`) → Cyan (`#06B6D4`) Material 3 theme + reusable components (`GradientPrimaryButton`, `GlassCard`, `PreviewModeBanner`, `UpscaleDisclaimerBanner`, `FeatureToggleCard`, `StageStepper`, `QuotaRing`, `PremiumLockChip`, `TopBarWithBack`).
- **Domain & Preview Layer:** Complete models, `EstimateUpscaleUseCase`, `ValidateJobDraftUseCase`, `BuildPlannedStagesUseCase`, `PreviewCatalog` (honest **UI Preview Mode** data — zero fake AI results/progress), `PreviewJobStore`, and `WorkflowUseCasesTest.kt`.
- **Navigation & All 21 Screens:** Type-safe `@Serializable` `Routes.kt`, `AppNavHost.kt` (using `hasRoute`), `LinguaBottomBar`, shared `WorkflowViewModel` scoped to `WorkflowGraph`:
  - Screens 1–4: Splash, Onboarding, Login, Signup (`EntryScreens.kt`)
  - Screen 5: Home Dashboard (`HomeDashboardScreen.kt`)
  - Screens 6–8: Video Upload (real OpenDocument picker), URL Input, searchable Language Selection w/ Indic scripts (`WorkflowInputScreens.kt`)
  - Screens 9–12: Translation Settings, Video Quality (`360p–2160p` + live upscaling disclaimer), Device Optimization (live Fit/Crop frame preview), Subtitle Customization (independent of voice + live Kannada subtitle canvas preview + planned pipeline summary) (`WorkflowSettingsScreens.kt`)
  - Screens 13–14: Processing Status (honest 0% waiting backend) & Video Preview (Media3 ExoPlayer host) (`JobScreens.kt`)
  - Screens 15–16: Downloads & Project History (`HistoryAndDownloadsScreens.kt`)
  - Screens 17–18: Audio Extraction & Authorized Social Media Downloader (`UtilityToolsScreens.kt`)
  - Screens 19–21: Premium Subscription (backend-configurable limits, no invented pricing), User Profile, Coming Soon Feature Detail (`ProfileAndSubscriptionScreens.kt`)
- **Build Verification Note:** Checked local environment — `java`, `JAVA_HOME`, `ANDROID_HOME`, and Android Studio are **not installed yet** on this machine, so `./gradlew assembleDebug` / unit tests could **not** be executed locally. Ready to open directly in Android Studio once installed.

### 2026-12-23 — Android Phase 2 Networking/Storage/Workers + Backend Downloads & Phase 3 Core Modules Built
Completed the next vertical slice across both Android Kotlin and Python backend:
- **Android Kotlin Core Infrastructure (`android/app/src/main/java/com/linguavision/ai/core/`):**
  - Enabled Retrofit `2.11.0` + `converter-kotlinx-serialization`, OkHttp `4.12.0`, Room `2.6.1` (KSP), DataStore `1.1.1`, WorkManager `2.10.0`, and Media3 Transformer `1.5.1` in `libs.versions.toml` & `app/build.gradle.kts`.
  - `common/AppResult.kt` — typed `AppResult` & API error code mapper (`Unauthorized`, `Forbidden`, `QuotaExceeded`, `ProviderNotConfigured`, `UrlRejected`, `Validation`, `Server`).
  - `security/SecureTokenStore.kt` — Android Keystore **AES-256-GCM** encrypted JWT token store (zero plaintext tokens).
  - `network/` — `dto/ApiDtos.kt` (Kotlinx `@Serializable` DTOs matching `API_DOCUMENTATION.md`), `ApiService.kt`, `AuthInterceptor.kt`, `JobWebSocketClient.kt` (first-frame JWT auth over WSS), `StreamingUploadRequestBody.kt` (64 KB chunked streaming from `ContentResolver`).
  - `database/AppDatabase.kt` (Room entities/DAOs for `cached_languages` & `cached_downloads`), `datastore/UserPrefsDataStore.kt`, `di/AppModules.kt` (`NetworkModule` + `DatabaseModule`).
  - `workers/MediaTransferWorkers.kt` — `VideoUploadWorker` (streaming presigned PUT) & `MediaDownloadWorker` (scoped `MediaStore` Videos / Music / Downloads for SRT/VTT).
- **Backend Complete `downloads/` Module (`T2.8`):**
  - Expanded `backend/app/modules/downloads/router.py` with `POST /downloads`, `GET /downloads`, `GET /downloads/{id}`, `POST /downloads/{id}/promote-to-upload`, and `DELETE /downloads/{id}` (authorized sources only).
  - Added `download_authorized_media_task` to `backend/app/workers/tasks.py` and routed to `downloads` queue in `celery_app.py`.
- **Backend Phase 3 Core Modules:**
  - `subtitles/generator.py` — pure-Python UTF-8 Indic-safe `SRT`, `VTT`, and styled `ASS` generator (Kannada/Indic font support, gap sanitization ≥ 40 ms, top/center/bottom alignment, hex→ASS color conversion).
  - `translation/nlp_preprocess.py` — NFKC cleaning, music-marker removal, danda pause spacing, Whisper hallucination-loop deduplication, dubbing length risk check.
  - `tts/sync_mixer.py` — clamped pitch-preserving `atempo` factor (`[1.0, 1.30]`), multi-stage FFmpeg `atempo` chain helper, shell-safe ducking mix builder.
  - `ai_providers/adapters.py` — lazy-loading `FasterWhisperAdapter` (MIT), `IndicTrans2Adapter` (MIT), and `IndicParlerTTSAdapter` (Apache 2.0) raising explicit `ProviderNotConfiguredError` when ML deps/weights are absent.
- **Verification Executed Locally (`Python 3.14.11`):**
  - `python -m compileall -q backend infra/scripts` → **PASSED (`COMPILEALL_OK`)**
  - `python -m unittest discover -s backend/tests/unit -v` → **22/22 PASSED in 0.008s** (12 core + 10 Phase 3 tests: SRT/VTT/ASS Kannada output, NLP dedup/danda, `atempo` clamping/chaining, ducking mix command).
  - **Still pending local toolchains:** Android Studio/JDK Gradle sync & build, Docker Compose runtime, live PostgreSQL/Alembic migration run, real FFmpeg/GPU inference.

### 2026-12-23 — GitHub Actions CI & Android Repository Layer Built
- **GitHub Actions CI (`.github/workflows/ci.yml`):** 3 parallel jobs on `push`/`pull_request` (`main`, `master`, `develop`):
  1. `backend-checks` (Python 3.11, `pip install`, `ruff check`, `compileall`, `unittest`, FastAPI import check)
  2. `android-build-test` (JDK 17 Temurin, `gradle/actions/setup-gradle@v4` with Gradle `8.10.2` until `./gradlew` wrapper is committed from Android Studio, `testDebugUnitTest assembleDebug`, debug APK artifact upload)
  3. `security-hygiene` (blocks committed `.env`/`.keystore`/`.jks`/`google-services.json` and scans `android/` for backend/AI secret names)
- **Android Repository & Auth Hardening:**
  - `data/mapper/DtoMappers.kt` (maps DTOs & Room entities cleanly to domain models)
  - `data/repository/LinguaVisionRepository.kt` (unified Retrofit + Room + `JobWebSocketClient` with typed `ErrorEnvelopeDto` → `AppError` mapping, zero silent fake fallbacks)
  - `core/network/TokenAuthenticator.kt` (single-flight 401 refresh hook, clears expired tokens cleanly; wired into `NetworkModule`)
- **Verification Executed Locally:**
  - `.github/workflows/ci.yml` verified present & structure-checked (`CI_STRUCTURE_OK`, 3239 bytes; PyYAML not installed locally).
  - `android/` secret scan returned **0 matches**.
  - `backend/tests/unit` → **22/22 PASSED in 0.013s**.
  - Confirmed `.git` does not exist yet — run `git init`, commit, and push to a GitHub remote to activate GitHub Actions.

- **GitHub Remote:** `https://github.com/sanjaydsanjay/Langvison.git` (`main` branch initialized, `.gitignore` bug fixed from `models/` → `/models/` so `backend/app/db/models/` is tracked, remote `LICENSE` merged cleanly, ready/pushed to trigger GitHub Actions CI).

### 2026-12-23 — Fixed GitHub Actions CI Failure (164 Ruff Errors) → All 3 Jobs GREEN
- **Failed Baseline Run:** `51326416154` (commit `8e1dd36`) — `Backend Lint, Compile & Unit Tests` failed at Step 5 (`Run Ruff lint`). `Android Kotlin Unit Tests & Debug APK` and `Secret & Config Hygiene Scan` passed.
- **Root Cause (Reproduced Locally with `ruff 0.17.8` in scratch folder):** 164 lint findings (`100` × `E501` line > 100 chars, `61` × `B008` `Depends()` in parameter defaults, `1` × `B904` missing `from exc`, `1` × `F401` unused import, `1` × `I001` unsorted imports). Raw GitHub log download returned HTTP `403` without admin auth; reproduced identically locally.
- **Real Fixes Applied (Zero Rules Disabled, Zero `# noqa`, Zero CI Checks Removed — commit `33be8d7`):**
  - Added idiomatic FastAPI `Annotated` aliases: `CurrentUserDep` (`backend/app/core/security.py`), `DbSessionDep` (`backend/app/db/session.py`), and `Annotated[None, Depends(rate_limit(...))]` across all routers (reordering default parameters after required parameters).
  - Fixed `B904` exception chaining in `backend/app/core/rate_limit.py` (`raise AppError(...) from exc`).
  - Formatted all Python files with `ruff format` and wrapped remaining long strings/constraints/docstrings cleanly to ≤100 chars (27 files updated).
- **Verified Green CI Run:** **`51344037667`** (commit `33be8d70e0aec0b6ed690f7ae09d66e39c641c7b`) — **ALL 3 JOBS `completed / success`:**
  - `Backend Lint, Compile & Unit Tests` (`158622410880`): Ruff, compileall, unittest, and FastAPI import check all **PASS**.
  - `Android Kotlin Unit Tests & Debug APK` (`158622410397`): JDK 17 Gradle `testDebugUnitTest assembleDebug` + APK artifact upload **PASS**.
  - `Secret & Config Hygiene Scan` (`158622410923`): Forbidden files + `android/` secret scan **PASS**.
- **Minor Warning Noted (Non-blocking):** GitHub runner warned that `actions/checkout@v4` and `actions/setup-python@v5` target Node.js 20 (can be bumped in a future maintenance commit).

### 2026-12-23 — Next Phase Completed: Conditional 10-Stage AI Orchestrator + Android ExoPlayer & Live Job VM
- **Backend Phase 3 Orchestration & Quota Guardrails:**
  - `backend/app/modules/ai_providers/pipeline.py` — full conditional 10-stage DAG orchestrator (`run_conditional_ai_pipeline`) supporting shared single-ASR pass across dubbing + subtitles, MT language caching (e.g., HI→EN dub + HI→KN subs vs single KN MT call), independent subtitle-only mode preserving audio/video streams, clamped `[1.0, 1.30]` `atempo` checks, UTF-8 Kannada `SRT`/`VTT`/`ASS` generation, and single-pass FFmpeg command building (`shell=False`).
  - `backend/app/modules/ai_providers/interfaces.py` — lazy config/exception imports so AI provider contracts stay cleanly importable in pure-Python test environments.
  - `backend/app/modules/video_jobs/quota.py` — pure quota allowance validator (`jobs_used`/`minutes_used` vs configurable `plan_configs`).
  - New tests: `backend/tests/unit/test_ai_pipeline_orchestration.py` (7 tests) & `backend/tests/unit/test_security_guards.py` (3 tests covering SSRF IP blocklist, container magic bytes, and non-commercial model blocking; run live in CI where `requirements-api.txt` is installed).
- **Android Phase 2/3 Real Wiring:**
  - `android/.../feature/jobs/ProcessingViewModel.kt` — live first-frame-auth WebSocket consumer with exponential backoff reconnect (5 retries) + 3s REST polling fallback, cancel action, and truthful 0% hold in `UI_PREVIEW_MODE`.
  - `android/.../feature/jobs/JobScreens.kt` — upgraded `VideoPreviewScreen` to embed real **Media3 `ExoPlayer` + `PlayerView`** via `AndroidView` + `DisposableEffect` release when a signed `mediaUrl` is supplied.
  - `android/.../data/repository/AuthSessionManager.kt` — Keystore JWT session + DataStore onboarding coordinator.
  - `android/app/src/test/java/com/linguavision/ai/DtoMappersTest.kt` — unit tests covering `ProfileDto`, `PlanConfigDto`, `LanguageDto` (Kannada native script), `VideoJobDto`, and `mapApiErrorCode`.
- **Verification Executed Locally:**
  - `ruff check app tests ../infra/scripts` → **All checks passed!**
  - `python -m compileall -q app tests ../infra/scripts` → **PASSED (`COMPILEALL_OK`)**
  - `python -m unittest discover -s tests/unit -v` → **32 discovered: 29 PASS locally, 3 skipped locally (CI deps), 0 FAIL**.

- **Verified Green CI Run (`0a1f7c3`):** `51346123584` — Backend (`completed / success`), Secret Hygiene (`completed / success`), Android (`testDebugUnitTest assembleDebug` + APK upload `success`).

### 2026-12-23 — Supabase Auth Client, Token Refresh & Live Celery-to-AI Orchestrator Wiring
- **Android Auth & Session Hardening (`android/`):**
  - Added empty public `SUPABASE_URL` & `SUPABASE_ANON_KEY` `BuildConfig` fields (zero private secrets!) to `android/app/build.gradle.kts`.
  - `core/network/SupabaseAuthClient.kt` — OkHttp/Kotlinx REST client (`signIn`, `signUp`, synchronous `refreshTokenBlocking`), returning explicit `AppError.ProviderNotConfigured` when unconfigured.
  - `core/network/TokenAuthenticator.kt` — upgraded to perform real single-flight refresh via `SupabaseAuthClient.refreshTokenBlocking(...)`, clearing stale JWTs cleanly on failure.
  - `feature/auth/AuthViewModel.kt` — `@HiltViewModel` coordinating `SupabaseAuthClient` + `AuthSessionManager`.
  - `android/app/src/test/java/com/linguavision/ai/SupabaseAuthParserTest.kt` — JSON response & error parsing unit tests.
- **Backend Celery Worker Live Pipeline (`backend/app/workers/tasks.py`):**
  - Rewired `run_video_job_task` directly to `run_conditional_ai_pipeline(...)`, passing real `get_asr_provider` / `get_translation_provider` / `get_tts_provider` (catching `ProviderNotConfiguredError` honestly!), `subprocess.Popen` `-progress` pipe (mapped `90%–99%`), and `probe_media_file`.
  - Uploads generated `SRT`/`VTT`/`ASS` subtitles to private S3/MinIO and persists `Subtitle`, `TranslationJob`, `GeneratedVideo`, and `UsageRecord` (`job_count` + `processing_minutes`) rows in PostgreSQL.
- **Verification Executed Locally:**
  - `ruff format --check` / `ruff check` → **44 files clean, All checks passed!**
  - `python -m compileall -q` → **`COMPILEALL_OK`**
  - `unittest` → **32 discovered: 29 PASS locally, 3 skipped locally (CI deps), 0 FAIL**.

### 2026-12-23 — Supabase Step 2 Complete (**CONNECTED & LINKED — Read-Only Verified**)
- **Linked Project:** `sanjaydsanjay's Project` (`yhszhwmihfjfoprzlkrd`, production) via `supabase link --project-ref yhszhwmihfjfoprzlkrd --yes`.
- **Live Endpoints Verified (Zero Secrets Used):**
  - Auth Health: `GoTrue v2.200.0` (`200 OK`)
  - JWKS: `ES256` (`P-256`, `kid: d6ef261a-eecf-46ca-a81b-f441b7149b20`) — matches `backend/app/core/security.py` natively.
- **Read-Only Hosted DB Inspection (`--read-only`, ZERO mutations made):**
  - `public` tables: **`0`** (empty)
  - `storage.buckets`: **`0`** (empty)
  - `migrations`: **`0`** applied
- **Local Config Created:**
  - `.env` created with non-secret values, Session Pooler URL templates, and empty secret placeholders (confirmed gitignored by `.gitignore:2:.env`; never read back by agent).
  - `android/app/build.gradle.kts` updated with public-only `SUPABASE_URL` & `SUPABASE_ANON_KEY` (`sb_publishable_...`).
- **Features Selected:** Auth, Storage, Realtime (Edge Functions not required now).

### 2026-12-23 — Hosted Supabase Option A Applied & Live-Verified (**CONNECTED**)
- **Migration Created & Applied:** `supabase/migrations/20261223141058_linguavision_initial_schema.sql` (previewed via `supabase db push --dry-run --remote`, then pushed via `supabase db push --yes --remote` to `yhszhwmihfjfoprzlkrd` — exited `0`).
- **Live Verification (`--read-only` against hosted production DB):**
  - **13 / 13 tables created with `rls_enabled: true`:** `plan_configs`, `profiles`, `subscriptions`, `languages`, `projects`, `uploaded_videos`, `video_jobs`, `translation_jobs`, `subtitles`, `generated_videos`, `audio_exports`, `download_jobs`, `usage_records`.
  - **`plan_configs` seeded (2 rows):** `free` (`10` jobs / `30.00` min / `standard`), `premium` (`100` jobs / `300.00` min / `priority`).
  - **`languages` seeded (8 rows):** `en`, `hi` (`हिन्दी`), `kn` (`ಕನ್ನಡ`), `ta` (`தமிழ்`), `te` (`తెలుగు`), `ml` (`മലയാളം`), `mr` (`मराठी`), `bn` (`বাংলা`).
  - **Storage bucket:** `linguavision-private` (`public: false`) with owner-scoped RLS policies for `uploads/`, `outputs/`, `audio_exports/`, `downloads/`.
  - **Realtime (`supabase_realtime`):** `video_jobs` and `download_jobs` enabled.
  - **Signup trigger:** `on_auth_user_created` (`SECURITY DEFINER`, `SET search_path = public`) auto-creates `profiles` + starter `free` `subscriptions` row.

### 2026-12-24 — Phase 4: Android + Supabase Integration Complete (Docker/WSL Deferred)
- **Contract Audit & Bugfixes (`android/app/src/main/java/com/linguavision/ai/core/network/`):**
  - Caught & fixed `ApiService.completeUpload()` return mismatch (`UploadedVideoDto` → exact `UploadCompleteResponseDto` matching FastAPI `{"upload_id", "status", "detected_mime"}`).
  - Added all missing **implemented** FastAPI endpoints to `ApiService.kt`, `ApiDtos.kt`, and `LinguaVisionRepository.kt`: `PATCH/DELETE /profile`, `GET /subscriptions/me`, full `/projects` CRUD, `DELETE /uploads/{id}`, `POST /jobs/estimate`, `GET /audio-exports/{id}` (typed `AudioExportResponseDto`), and full `/downloads` lifecycle (`POST`, `GET`, `promote-to-upload`, `DELETE`).
  - Documented 5 remaining doc-planned backend route gaps (`T4.GAP1`–`T4.GAP5`) in `README.md` and `docs/DEVELOPMENT_TASKS.md` (zero invented endpoints).
- **Android Supabase Auth Completed:**
  - Added `signOut(accessToken)` (`POST /auth/v1/logout`) to `SupabaseAuthClient.kt`, `getAccessToken()` to `AuthSessionManager.kt`, and wired `AuthViewModel.logout()` to revoke server session while clearing Keystore tokens.
  - Secret audit clean: `android/app/build.gradle.kts` uses ONLY public `SUPABASE_URL` & `sb_publishable_...` key; `supabase/.temp/` and `.env` remain gitignored.
- **Compose UI Wired to Hilt ViewModels:**
  - Added `MainAppViewModel.kt` coordinating `LinguaVisionRepository` + Room `cachedDownloads` (honest notices when backend/Docker offline).
  - Connected `AppNavHost.kt` via `hiltViewModel()` to `AuthViewModel` (`Splash` auto-skip when authenticated, real `Login`/`Signup` loading/validation/error/info states + explicit preview bypass), `MainAppViewModel` (`Home`, `History`, Room-backed `Downloads`, `Subscription`, `Profile` w/ real logout), and `ProcessingViewModel` (`ProcessingStatus` live WS/polling badge + cancel + truthful `0%` preview hold).
- **Documentation & Restrictions Honored:** Updated `README.md` (Windows Android Studio setup, API gaps, WSL/Docker blockers) and `docs/DEVELOPMENT_TASKS.md`. Zero Docker commands run, zero Alembic runs against hosted Supabase, stopped cleanly before AI model integration.

### 2026-12-24 — Phase 5: Backend Gap Closure & Security/WS Hardening (Pre-AI)
- **API Gaps Closed (`T4.GAP1`–`T4.GAP5`) — Zero Hosted Schema Changes Required:**
  - `T4.GAP1`: `POST /api/v1/uploads/from-url` in `backend/app/modules/uploads/router.py` (rate-limited, project ownership check, `safe_head_with_redirects`, MIME/size enforcement, filename sanitization, enqueues `ingest_authorized_url_upload_task` on `downloads` queue).
  - `T4.GAP2`: `POST /api/v1/jobs/{job_id}/retry` in `backend/app/modules/video_jobs/router.py` + `backend/app/modules/video_jobs/retry.py` (`SELECT ... FOR UPDATE` row lock, `failed`/`cancelled` only, max `3` retries, retry history recorded inside `pipeline_options_json`).
  - `T4.GAP3`: `GET /api/v1/jobs/{job_id}/subtitles` in `backend/app/modules/video_jobs/router.py` (owner-checked, short-lived signed URLs, returns empty list honestly when none exist).
  - `T4.GAP4`: New `backend/app/modules/outputs/router.py` mounted in `backend/app/main.py` — `GET /api/v1/outputs/videos`, `GET /api/v1/outputs/videos/{video_id}/signed-url`, `GET /api/v1/outputs/subtitles/{subtitle_id}/signed-url`.
  - `T4.GAP5`: `GET /api/v1/audio-exports` and `DELETE /api/v1/audio-exports/{export_id}` in `backend/app/modules/audio/router.py` (`409` while `processing`, owner-validated storage cleanup via `delete_object`).
- **Security & WebSocket Hardening:**
  - `backend/app/core/storage.py`: added `sanitize_filename()`, `validate_storage_key_owner()` (blocks traversal, backslashes, leading `/`, foreign user IDs, `intermediate/`), and bounded `ttl_sec` on `create_presigned_get()`.
  - `backend/app/core/ssrf.py`: added `safe_stream_get_to_file()` re-validating SSRF on every redirect hop (max 3) with streaming byte cap; wired into both `download_authorized_media_task` and `ingest_authorized_url_upload_task` (`backend/app/workers/tasks.py`, `celery_app.py`).
  - `backend/app/modules/ws/states.py` + `backend/app/modules/ws/router.py`: emits canonical `state` (`queued | uploading | processing | completed | failed | cancelled`) alongside granular `status`, handles client `ping`/`pong`, zero fake progress.
- **Android API Compatibility Updated:**
  - Added matching DTOs (`UploadFromUrlRequestDto`, `UploadFromUrlResponseDto`, `SubtitleTrackDto`, `GeneratedVideoOutputDto`, `SignedUrlResponseDto`) in `ApiDtos.kt`, methods in `ApiService.kt`, and repository calls in `LinguaVisionRepository.kt`.
  - Remaining minor gaps documented honestly: `DELETE /api/v1/jobs/{job_id}` (doc-only, not invented on Android), `/health/*` & `/capabilities` not yet mapped in Android.
- **Tests Added & Local Checks Passed:**
  - `backend/tests/unit/test_phase5_gaps.py` (5 pure stdlib tests for retry policy & canonical WS states).
  - `backend/tests/unit/test_security_guards.py` (expanded to 5 tests: SSRF private IPs + bad schemes/localhost/creds, path traversal & storage key ownership, upload ext/size/magic bytes, commercial license guard; skipped locally without `fastapi`/`httpx`, run live in CI).
  - Local verification: `ruff check` → **All checks passed!**; `python -m compileall -q` → **`COMPILEALL_OK`**; `unittest` → **39 discovered: 34 passed locally, 5 skipped (CI deps), 0 failed**.

### 2026-12-24 — Phase 5B: Backend/Android Audit, Security Hardening & Offline Tests
- **Backend Fixes & `T4.GAP6` Closed:**
  - `backend/app/core/ssrf.py`: unwrapped IPv4-mapped IPv6 (`::ffff:127.0.0.1`, etc.) and enforced `not ip.is_global` (blocks CGNAT `100.64.0.0/10`, benchmarking `198.18.0.0/15`, TEST-NETs).
  - `backend/app/core/storage.py`: guarded `create_presigned_put()` to require `uploads/` prefix with zero `..` or `\`.
  - `backend/app/modules/uploads/router.py`: normalized `mime_type` to lowercase on `/init`, added `validate_storage_key_owner()` + `pending_upload` idempotency on `/complete`, blocked deleting `probing` uploads (`409`) with owner check.
  - `backend/app/modules/video_jobs/validation.py` (new) + `video_jobs/router.py`: enforced `project_id` ownership and `video.upload_status == "ready"` on `create_job`, validated required target languages & subtitle format allowlist (`srt`/`vtt`/`ass`), added `_assert_ai_providers_configured()` on `retry_job`, emitted canonical `state` in `_serialize_job`, added optional `?lang_code=` & `?format=` filters on `GET /jobs/{id}/subtitles`, and implemented **`DELETE /api/v1/jobs/{job_id}`** (`T4.GAP6`, terminal-only `409` guard + owner-validated cleanup of `GeneratedVideo` & `Subtitle` objects).
  - `backend/app/modules/audio/router.py`: added rate limit, `upload_status == "ready"`, `has_audio is False` (`422`), `target_lang_code` check for translated exports, and blocked deleting `queued`/`processing` exports (`409`).
  - `backend/app/modules/downloads/router.py`: added `sanitize_filename()` on `inspect`, `validate_storage_key_owner()` on `get_download` & `delete_download`, and blocked deleting `queued`/`downloading` jobs (`409`).
  - `backend/app/modules/users/router.py`: rejected whitespace-only `full_name` on `PATCH /profile`.
- **Android Integration Audit & Fixes:**
  - `ApiDtos.kt`, `ApiService.kt`, `LinguaVisionRepository.kt`: added `WsJobEventDto.state`, `VideoJobDto.state` & `retryCount`, `deleteJob()`, and optional `langCode`/`format` params on `listJobSubtitles()`.
  - `SecureTokenStore.kt`, `TokenAuthenticator.kt`, `AuthSessionManager.kt`, `AuthViewModel.kt`, `SupabaseAuthClient.kt`: added reactive `sessionActive: StateFlow<Boolean>` for automatic session-expiry redirect, stopped wiping tokens on unauthenticated 401s, preserved existing `refreshToken` if omitted, added GoTrue v2 `message`/`error_code` + HTTP `429` mapping.
  - `JobWebSocketClient.kt`, `DtoMappers.kt`, `ProcessingViewModel.kt`: shared `mapRawJobStatus()`, prevented `"progress"` event status regression to `QUEUED`, stopped marking `isLiveConnected = true` before first frame, guarded duplicate `startWatching()`, added `retryActiveJob()`, polling transient-error backoff (5 retries), `onCleared()` cleanup, and terminal close checks across `type`/`status`/`state`.
  - `MainAppViewModel.kt`, `AppNavHost.kt`: added duplicate-refresh guard, `resetOnLogout()` memory wipe, reactive session-expiry redirect (safe for explicit UI Preview Mode), and wired `onRetry` on `ProcessingStatusScreen`.
  - `HistoryAndDownloadsScreens.kt`, `JobScreens.kt`, `HomeDashboardScreen.kt`: fixed `ProjectHistoryScreen` filter bug (Completed/Processing/Failed previously returned empty), fixed `DownloadsScreen` live empty state, gated Preview banner + added Cancel/Retry controls on `ProcessingStatusScreen`, and replaced hardcoded `"Free Plan"` labels on `HomeDashboardScreen`.
- **Offline Tests Added & Executed:**
  - `backend/tests/unit/test_phase5b_contracts.py` (5 pure stdlib tests) + expanded `backend/tests/unit/test_security_guards.py` (IPv4-mapped IPv6/CGNAT SSRF, `create_presigned_put` key guards, case-insensitive MIME).
  - `android/app/src/test/java/com/linguavision/ai/Phase5bDtosAndMapperTest.kt` (5 Kotlin JUnit tests; compiles/runs on GitHub Actions CI — JDK/SDK still missing locally).
  - Local checks: `ruff check` → **All checks passed!**; `compileall` → **`0`**; `unittest` → **44 discovered: 39 passed locally, 5 skipped (CI deps), 0 failed**.

## Next Step
- Commit & push Phase 5B to `origin/main` and verify GitHub Actions CI runs `test_security_guards.py` (expanded) and `Phase5bDtosAndMapperTest.kt` green.
- Once WSL `3.0.5` & Docker Desktop are ready, run live media runtime verification (`redis`, `api`, `worker-media`, `worker-downloads`, `beat`, FFprobe/480p FFmpeg, WS, signed URL download, ExoPlayer) and wire Screen 17/18 live flows (`T2.13`/`T2.14`).
- Stop after Phase 5B report; wait for explicit approval before Phase 6 AI model integration.
