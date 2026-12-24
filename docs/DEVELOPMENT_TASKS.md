# LinguaVision AI — Phase-Wise Development Tasks

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-24  
**Legend:** `[ ]` Not started · `[/]` In progress · `[x]` Completed · **Deps:** task IDs that must finish first

---

## Phase 0 — Documentation & Baseline

- [x] **T0.1** Analyze Master Project Prompt and confirm 100% native Android Kotlin architecture.
- [x] **T0.2** Audit AI/NLP model licenses, commercial-use rules, Kannada support, and hardware needs.
- [x] **T0.3** Author all 10 pin-to-pin documents inside `docs/` (`PRD`, `TRD`, `SYSTEM_ARCHITECTURE`, `TECH_STACK`, `DATABASE_DESIGN`, `API_DOCUMENTATION`, `PROJECT_STRUCTURE`, `NAVIGATION`, `IMPLEMENTATION_PLAN`, `DEVELOPMENT_TASKS`).
- [x] **T0.4** Create root `README.md`, `.gitignore`, and `.env.example` *(start of Phase 1)*.

---

## Phase 1 — Database, Auth Foundation & Native Kotlin Android Shell

### 1A. Backend Core & Database Foundation
- [x] **T1.1** Initialize `backend/pyproject.toml`, `requirements-api.txt`, `app/main.py`, `core/config.py`, `core/logging.py`, `core/exceptions.py`. *(Deps: T0.3)*
- [x] **T1.2** Implement SQLAlchemy 2.0 async models for all 12 core tables + `plan_configs`. *(Deps: T1.1)*
- [x] **T1.3** Author Alembic migrations (`0001`–`0003`) **and** apply hosted Supabase migration `20261223141058_linguavision_initial_schema.sql` to `yhszhwmihfjfoprzlkrd` (all 13 tables, RLS enabled, `free`/`premium` + 8 Indic languages seeded, `linguavision-private` bucket, Realtime enabled — live read-only verified). *(Deps: T1.2)*
- [/] **T1.4** Implement `core/security.py` Supabase JWT/JWKS verifier + `CurrentUser` dependency *(unit/integration HTTP tests pending `pytest`/`fastapi` install)*. *(Deps: T1.2)*
- [x] **T1.5** Implement `/health/live`, `/health/ready`, `/capabilities` endpoints. *(Deps: T1.1)*
- [/] **T1.6** Implement `users`, `subscriptions` (`/plans`, `/subscriptions/me`, `/usage/summary`), `languages`, and `projects` CRUD APIs with ownership enforcement *(live DB tests pending Docker/DB)*. *(Deps: T1.3, T1.4)*

### 1B. Android Kotlin Foundation & Theme
- [x] **T1.7** Scaffold `android/` Gradle Kotlin DSL project (`com.linguavision.ai`, `libs.versions.toml`, `minSdk 26`, `targetSdk 35`, `compileSdk 35`, Kotlin `2.0.21`, Hilt `2.52`, KSP). *(Deps: T0.3)*
- [x] **T1.8** Add Dark Navy + Purple/Cyan Material 3 theme (`Color.kt`, `Type.kt`, `Shape.kt`, `Theme.kt`), Indic fallback typography, and reusable components (`GradientPrimaryButton`, `GlassCard`, `QuotaRing`, `UpscaleDisclaimerBanner`, `StageStepper`, `PreviewModeBanner`). *(Deps: T1.7)*
- [x] **T1.9** Implement `SecureTokenStore` (Keystore AES-256-GCM), `UserPrefsDataStore`, `AppDatabase` (Room), `AppModules` (Hilt), `ApiService` (exact implemented FastAPI routes incl. `UploadCompleteResponseDto` bugfix, projects, downloads, audio exports, subscriptions), `AuthInterceptor`, `TokenAuthenticator` (live Supabase refresh), `SupabaseAuthClient` (incl. `signOut`), `AppResult`, and `AuthSessionManager`. *(Deps: T1.7)*
- [x] **T1.10** Implement `Routes.kt` (all 21 screens), `AppNavHost.kt` (using `hasRoute` + Hilt ViewModels `AuthViewModel`, `MainAppViewModel`, `ProcessingViewModel`), and `BottomNavBar.kt`. *(Deps: T1.8)*

### 1C. Phase 1 Android Screens
- [x] **T1.11** Screens 1–4 wired to `AuthViewModel` + `SupabaseAuthClient` (`Splash` auto-skips login when session exists; `Login`/`Signup` have real loading spinner, validation, error/info states, and explicit preview bypass button). *(Deps: T1.9, T1.10)*
- [x] **T1.12** Screens 5, 15, 16, 19, 20 wired to `MainAppViewModel` (`Home Dashboard`, Room-backed `Downloads`, `Project History`, backend-ready `Premium Subscription`, `User Profile` with real `signOut`); Screens 17, 18, 21 UI complete. *(Deps: T1.10)*
- [x] **T1.13** Implement `WorkflowViewModel` (scoped to `WorkflowGraph`) + pure-Kotlin domain use cases (`ValidateJobDraftUseCase`, `EstimateUpscaleUseCase`, `BuildPlannedStagesUseCase`) + `WorkflowUseCasesTest.kt`. *(Deps: T1.10)*
- [x] **T1.14** Screens 6–14 UI & validation complete: `Video Upload`, `URL Input`, `Language Selection`, `Translation Settings`, `Video Quality Selection` (w/ upscaling disclaimer), `Device Optimization` (Fit/Crop frame preview), `Subtitle Customization` (live Kannada canvas preview + planned pipeline review), `Processing Status` (honest 0%), `Video Preview` (Media3 host). *(Deps: T1.12, T1.13)*
- [ ] **T1.15** Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` *(blocked locally: JDK / Android SDK / Android Studio not installed on this machine yet)*. *(Deps: T1.14)*

---

## Phase 2 — FastAPI Media Engine, Uploads, FFmpeg, Audio Extract & Downloader

### 2A. Docker Infra & Secure Uploads
- [x] **T2.1** Create `infra/docker-compose.yml`, `docker-compose.gpu.yml`, `Dockerfile.api`, `Dockerfile.worker-media` (FFmpeg + `libass` + HarfBuzz + Noto Indic fonts), `Dockerfile.worker-ai`, and `init_minio.py`. *(Deps: T1.6)*
- [/] **T2.2** Implement `core/storage.py`, `core/rate_limit.py`, `core/ssrf.py`, and `uploads/magic_bytes.py` *(SSRF/magic-byte HTTP tests pending `fastapi`/`httpx` install)*. *(Deps: T2.1)*
- [x] **T2.3** Implement `/uploads/init`, `/uploads/{id}/complete`, `/uploads/{id}`, `DELETE /uploads/{id}` + Celery `probe_video_task`. *(Deps: T2.2)*

### 2B. Conditional FFmpeg Engine & WebSocket Progress
- [x] **T2.4** Implement `media_engine/` (`ffprobe.py`, `presets.py`, `ffmpeg_builder.py` w/ `shell=False` + `-c:v copy`/`-c:a copy` + `-progress pipe:1`) + verified unit tests (`test_core_pipeline.py`). *(Deps: T2.1)*
- [x] **T2.5** Implement `workers/events.py` (Redis Pub/Sub throttled ≤ 2 Hz) + `ws/router.py` (first-frame JWT auth, ownership check, snapshot). *(Deps: T2.1)*
- [x] **T2.6** Implement `video_jobs/` (`planner.py`, `/estimate`, `/jobs`, `/cancel`, entitlement checks) + `run_video_job_task` for Quality Conversion & Device Optimization. *(Deps: T2.3, T2.4, T2.5)*

### 2C. Audio Extraction, Authorized Downloader & Cleanup
- [x] **T2.7** Implement `audio/` module + `audio_extract_task` supporting `original` track → `MP3`, `WAV`, `M4A`, `AAC` (entitlement-gated; honest `503` for unconfigured translated/Demucs). *(Deps: T2.4)*
- [x] **T2.8** Implement `downloads/` module (`POST /inspect`, `POST /downloads`, `GET`, `promote-to-upload`, `DELETE`) + `download_authorized_media_task` on `downloads` queue *(official YouTube/IG/FB API adapters pending vendor credentials)*. *(Deps: T2.2)*
- [x] **T2.9** Implement `cleanup_orphaned_uploads_task` Celery Beat task. *(Deps: T2.3)*

### 2D. Phase 2 Android Integration
- [x] **T2.10** Implement `StreamingUploadRequestBody`, `VideoUploadWorker`, and `MediaDownloadWorker` (scoped `MediaStore` Videos/Music/Downloads). *(Deps: T1.14, T2.3)*
- [x] **T2.11** Implement `JobWebSocketClient` (first-frame JWT auth over WSS). *(Deps: T2.5)*
- [x] **T2.12** Upgrade `VideoPreviewScreen` with real Media3 `ExoPlayer` + `PlayerView` (`AndroidView` + `DisposableEffect`), wire `ProcessingStatusScreen` to `ProcessingViewModel` (WebSocket reconnect + 3s REST polling fallback, cancel action, honest 0% in preview mode), plus `DtoMappersTest.kt` & `SupabaseAuthParserTest.kt`. *(Deps: T2.6, T2.10, T2.11)*

### Phase 5 Backend API Gaps Closed (Code Complete & Unit-Tested — Live Docker Runtime Blocked)
- [x] **T4.GAP1** `POST /api/v1/uploads/from-url` *(SSRF + redirect + MIME/size guards + `ingest_authorized_url_upload_task` on `downloads` queue; matched in Android `ApiService.kt`)*
- [x] **T4.GAP2** `POST /api/v1/jobs/{job_id}/retry` *(row-locked `SELECT ... FOR UPDATE`, retry cap `3`, history stored in `pipeline_options_json`; matched in Android `ApiService.kt`)*
- [x] **T4.GAP3** `GET /api/v1/jobs/{job_id}/subtitles` *(owner-checked, short-lived signed URLs; matched in Android `ApiService.kt`)*
- [x] **T4.GAP4** `GET /api/v1/outputs/videos`, `GET /api/v1/outputs/videos/{id}/signed-url`, `GET /api/v1/outputs/subtitles/{id}/signed-url` *(new `modules/outputs/router.py`; matched in Android `ApiService.kt`)*
- [x] **T4.GAP5** `GET /api/v1/audio-exports`, `DELETE /api/v1/audio-exports/{export_id}` *(`409` while `processing`, owner-validated storage cleanup; matched in Android `ApiService.kt`)*
- [x] **T4.GAP6** Implemented `DELETE /api/v1/jobs/{job_id}` (terminal-only `409` guard + owner-validated cleanup of `GeneratedVideo` & `Subtitle` objects; matched in Android `ApiService.kt`). Optional future Android mapping: `/health/*` & `/capabilities`.
- [x] **T5B.1** Phase 5B offline audit & hardening: SSRF IPv4-mapped IPv6/CGNAT (`not ip.is_global`), `create_presigned_put` prefix guard, `create_job` `project_id` ownership + `upload_status=='ready'` + target language/subtitle format validation (`validation.py`), `complete_upload` idempotency, storage ownership guards on `uploads`/`downloads`, `audio-exports` rate limit + audio-track checks, `retry_job` AI-config check, Android `WsJobEventDto.state`, `TokenAuthenticator` reactive expiry + refresh-token preservation, `AuthViewModel` expiry listener, `ProcessingViewModel` regression/retry/polling fixes, `MainAppViewModel` logout state wipe, `ProjectHistoryScreen` filter bugfix, `DownloadsScreen` honest live empty state, `HomeDashboardScreen` dynamic plan labels, plus `test_phase5b_contracts.py` & `Phase5bDtosAndMapperTest.kt`.
- [ ] **T2.13** Wire Screen 17 (`Audio Extraction` — original audio) & Screen 18 (`Social Media Downloader`). *(Deps: T2.7, T2.8)*
- [ ] **T2.14** Verify real end-to-end upload → `480p` conversion (`-c:a copy`) → live WS progress → ExoPlayer preview → local MediaStore download; update `MEMORY.md`. *(Deps: T2.12, T2.13)*

---

## Phase 3 — AI & NLP Translation, Dubbing & Subtitle Pipeline

### 3A. AI Worker Infrastructure
- [ ] **T3.1** Create `infra/Dockerfile.worker-ai` (CUDA + PyTorch + Indic fonts + HF cache volume) and `infra/docker-compose.gpu.yml` + `requirements-ai.txt`. *(Deps: T2.1)*

### 3B. ASR, Alignment, NLP & Translation
- [ ] **T3.2** Implement `transcription/base.py`, `faster_whisper.py` (with auto language detection + chunk progress), and optional `whisperx_align.py` (reads `languages.align_model_id`; falls back cleanly to segment timestamps). *(Deps: T3.1)*
- [/] **T3.3** Implement `translation/nlp_preprocess.py` (NFKC cleaning, danda spacing, Whisper hallucination dedup, dubbing length risk) + unit tests *(optional `spaCy`/`indic-nlp-library` runtime hook ready)*. *(Deps: T3.1)*
- [/] **T3.4** Implement `ai_providers/adapters.py` `IndicTrans2Adapter` (MIT) + commercial license guard *(live GPU weight inference pending `worker-ai` GPU host)*. *(Deps: T3.3)*

### 3C. Subtitles, TTS, Sync & Optional Audio Add-ons
- [x] **T3.5** Implement `subtitles/generator.py` (`SRT`, `VTT`, styled `ASS` with Kannada `Noto Sans Kannada` alignment & gap sanitization) + verified unit tests. *(Deps: T3.4)*
- [/] **T3.6** Implement `tts/sync_mixer.py` (clamped `atempo`, multi-stage chain, shell-safe ducking mix) + `IndicParlerTTSAdapter` (Apache 2.0) stub raising explicit `ProviderNotConfiguredError` until GPU weights configured. *(Deps: T3.4)*
- [ ] **T3.7** Implement optional `Demucs` vocal separation & `pyannote.audio` diarization behind capability flags (raise explicit `PROVIDER_NOT_CONFIGURED` if unconfigured). *(Deps: T3.1)*

### 3D. Full DAG Orchestration & End-to-End Verification
- [x] **T3.8** Implement `ai_providers/pipeline.py` shared-ASR 10-stage conditional DAG orchestrator (`ASR` runs once, MT cached per language, independent subtitles/voice/quality/device flags) + `video_jobs/quota.py` + `test_ai_pipeline_orchestration.py` + `test_security_guards.py`. *(Deps: T3.2, T3.4, T3.5, T3.6, T3.7)*
- [ ] **T3.9** Enable `translated` & `separated_vocals` modes in `audio/` module + Android `AudioExtractionScreen`. *(Deps: T3.6, T3.7)*
- [ ] **T3.10** End-to-end Hindi → Kannada verification suite:
  - Subtitles-only (original audio verified via checksum/copy flag)
  - Voice-only dubbing
  - Combined Voice + Subtitles + Quality + Device Optimization (verify 1 ASR run)
  - Unconfigured provider test (confirm explicit error, zero fake output)
- [ ] **T3.11** Update `MEMORY.md` and docs with real measured timings/WER/sync metrics. *(Deps: T3.10)*

---

## Phase 4 — Hardening, Security, Testing & Release

- [ ] **T4.1** Security audit: RLS isolation across two test accounts, SSRF private-IP/redirect tests, command-injection fuzz check, APK secret scan.
- [ ] **T4.2** Android Compose UI test suite covering core workflow, upscaling disclaimer, independent subtitles, error banners, deep links.
- [ ] **T4.3** Performance & resilience check: network drop during upload/WS, job cancellation mid-FFmpeg, memory check on 100 MB+ file upload.
- [x] **T4.4** Create GitHub Actions CI (`.github/workflows/ci.yml`: `ruff`, `compileall`, `unittest`, FastAPI import check, Android JDK 17 Gradle `testDebugUnitTest assembleDebug`, secret hygiene scan) and push to `https://github.com/sanjaydsanjay/Langvison.git`.
- [ ] **T4.5** Configure R8 release build, deployment checklist (Staging + Production GPU/CPU split), and finalize `README.md` + `MEMORY.md`.

---

## Future Backlog (Strictly Out of Scope Until Phases 1–4 Complete)
- [ ] **TF.1** AI Cartoon Video Conversion module
- [ ] **TF.2** 360-Degree VR Video Creation module
- [ ] **TF.3** Advanced AI Video Enhancement / Super-Resolution module
- [ ] **TF.4** Google Play Billing live subscription integration (replaces `admin_config` provider)
