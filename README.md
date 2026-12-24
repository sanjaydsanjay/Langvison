# LinguaVision AI

AI-powered multilingual video translation, dubbing, subtitle generation, video quality conversion, device optimization, audio extraction, and authorized media downloading — built as a **100% native Android Kotlin application** (`Jetpack Compose` + `Material 3`) with a **hosted Supabase backend** (Auth, PostgreSQL/RLS, private Storage, Realtime) and a modular **Python FastAPI + Celery + AI** media backend.

## Project Status (Phase 5B Complete — Pre-AI Runtime, Docker/WSL Updating)

- **Android Kotlin App (`android/`):** All 21 Material 3 screens built & wired to Hilt ViewModels (`AuthViewModel` w/ reactive session-expiry redirect, `MainAppViewModel` w/ logout state reset & duplicate-refresh guard, `WorkflowViewModel`, `ProcessingViewModel` w/ WS canonical `state` + retry + cancel + polling backoff), `SupabaseAuthClient` (GoTrue v2 error handling + Keystore AES-256-GCM + single-flight `TokenAuthenticator`), Retrofit `ApiService` (full REST parity for core endpoints incl. `T4.GAP1`–`T4.GAP6`), Room offline cache, WorkManager streaming upload/download, `JobWebSocketClient`, and Media3 `ExoPlayer` preview.
- **Hosted Supabase (`yhszhwmihfjfoprzlkrd`):** Connected & migrated via `supabase/migrations/20261223141058_linguavision_initial_schema.sql` — 13/13 tables with RLS enabled, `free`/`premium` plan configs, 8 Indic/EN languages, `linguavision-private` bucket, signup trigger, and Realtime (`video_jobs`, `download_jobs`). **Source of truth for hosted DB is `supabase/migrations/`** (do not re-run Alembic `0001–0003` over it).
- **Python Backend (`backend/`):** Modular FastAPI + Celery + FFmpeg/FFprobe + hardened SSRF (`not ip.is_global`, IPv4-mapped IPv6, redirect revalidation), `project_id`/storage-key ownership checks, upload idempotency, retry guards, terminal-only `DELETE /jobs/{id}`, canonical WebSocket states (`queued | uploading | processing | completed | failed | cancelled`, zero fake progress). **Live Docker/WSL runtime is currently blocked** while WSL updates to `3.0.5`.
- **GitHub Actions CI (`.github/workflows/ci.yml`):** Automated Backend (`ruff`, `compileall`, `unittest`, FastAPI import), Android (`JDK 17`, `Gradle 8.10.2`, unit tests + debug APK upload), and Secret Hygiene scan.

## Documentation Index

1. [`docs/PRD.md`](docs/PRD.md) — Product Requirements Document
2. [`docs/TRD.md`](docs/TRD.md) — Technical Requirements Document
3. [`docs/SYSTEM_ARCHITECTURE.md`](docs/SYSTEM_ARCHITECTURE.md) — Architecture, DAG, sequence flows & state machine
4. [`docs/TECH_STACK.md`](docs/TECH_STACK.md) — Android Kotlin, backend & AI model license/hardware audit
5. [`docs/DATABASE_DESIGN.md`](docs/DATABASE_DESIGN.md) — PostgreSQL DDL (12 core tables + `plan_configs`), ER diagram & RLS
6. [`docs/API_DOCUMENTATION.md`](docs/API_DOCUMENTATION.md) — REST `/api/v1` & WebSocket progress specifications
7. [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md) — Monorepo folder structure
8. [`docs/NAVIGATION.md`](docs/NAVIGATION.md) — Type-safe Compose Navigation graph for all 21 screens
9. [`docs/IMPLEMENTATION_PLAN.md`](docs/IMPLEMENTATION_PLAN.md) — Phased roadmap
10. [`docs/DEVELOPMENT_TASKS.md`](docs/DEVELOPMENT_TASKS.md) — Trackable phase-wise task list + unimplemented API backlog

## Windows Setup Instructions (Android Studio)

1. Install **Android Studio** (Ladybug / Meerkat or newer — bundles JDK 17/21 and Android SDK).
2. Inside Android Studio **SDK Manager**, install **Android SDK Platform 35** and **Build-Tools 35.x**.
3. Open the `android/` folder in Android Studio and wait for Gradle sync (`gradle/libs.versions.toml`).
4. Create an Android Emulator (API 26–35) or plug in a phone with USB Debugging enabled, then press **Run (`app`)**.
5. Optional CLI build after Android Studio sets up JDK & SDK:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
   cd android
   gradle testDebugUnitTest assembleDebug
   ```
   *(Public `SUPABASE_URL` and `sb_publishable_...` key are already configured in `android/app/build.gradle.kts`. Never place service-role keys, DB passwords, or AI API keys in Android code.)*

## Local Secrets Setup (`.env` — Never Committed)

Fill in your private values locally in `.env` (gitignored):
- `SUPABASE_SERVICE_ROLE_KEY`: Supabase Dashboard → Project Settings → API Keys
- `[YOUR-DATABASE-PASSWORD]` in `DATABASE_URL` / `DATABASE_SYNC_URL`: Supabase Dashboard → Database Settings (uses Session Pooler for IPv4 networks)
- *(Optional)* `S3_ACCESS_KEY` / `S3_SECRET_KEY`: Storage Settings → S3 Access Keys

## API Contract Status (`docs/API_DOCUMENTATION.md`)

Android `ApiService.kt` intentionally maps **only** implemented FastAPI endpoints.
- **Closed in Phase 5 (`T4.GAP1`–`T4.GAP5`) and matched in Android `ApiService.kt`, `ApiDtos.kt`, and `LinguaVisionRepository.kt`:**
  - `POST /api/v1/uploads/from-url` (SSRF + redirect + MIME/size guards + async `downloads` worker)
  - `POST /api/v1/jobs/{job_id}/retry` (row-locked `SELECT ... FOR UPDATE`, retry cap `3`, history in `pipeline_options_json`)
  - `GET /api/v1/jobs/{job_id}/subtitles` (owner-checked, short-lived signed URLs)
  - `GET /api/v1/outputs/videos`, `GET /api/v1/outputs/videos/{id}/signed-url`, `GET /api/v1/outputs/subtitles/{id}/signed-url`
  - `GET /api/v1/audio-exports`, `DELETE /api/v1/audio-exports/{export_id}` (`409` while `processing`, owner-validated storage cleanup)
- **Closed in Phase 5B (`T4.GAP6`):**
  - `DELETE /api/v1/jobs/{job_id}` (terminal-only `409` guard + owner-validated cleanup of `GeneratedVideo` & `Subtitle` storage objects; matched in Android `ApiService.kt`).
  - Optional `?lang_code=` and `?format=` filters on `GET /api/v1/jobs/{job_id}/subtitles`.
- **Known Limitations & Remaining Optional Mappings:**
  - `GET /api/v1/health/live`, `GET /api/v1/health/ready`, and `GET /api/v1/capabilities` exist on FastAPI but are not yet wired in Android `ApiService.kt` (no UI consumer yet).
  - Atomic PostgreSQL `usage_records` quota reservation in `POST /jobs` (pure check exists in `video_jobs/quota.py`) awaits live PostgreSQL transactional concurrency testing.
  - `POST /uploads/from-url` and `POST /downloads/inspect` use `HEAD` preflight (CDNs returning `405` to `HEAD` are rejected safely rather than weakening SSRF validation).
  - Android Screen 17 (`Audio Extraction`) and Screen 18 (`Social Media Downloader`) await live backend integration (`T2.13` / `T2.14`) once Docker is operational.

## Remaining Blockers (WSL / Docker & Local Toolchains)

- **Windows WSL / Docker repair:** Backend runtime stack (`redis`, `api`, `worker-media`, `worker-downloads`, `beat`), FFmpeg transcoding, live WebSocket streaming, and backend integration tests cannot run locally until Docker is ready.
- **Android Studio / JDK / SDK:** Not installed on this machine locally — Debug APK and unit tests are currently verified on **GitHub Actions CI**.
- **AI Model Integration (Phase 6):** Live `faster-whisper`, `IndicTrans2`, `Indic Parler-TTS`, `Demucs`, and `pyannote.audio` inference remain intentionally unstarted until user approval after core backend runtime verification.
