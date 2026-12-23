# LinguaVision AI — Implementation Plan (Roadmap)

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Guiding Rule:** Build **one vertical feature slice at a time**. Never dump the entire application in one step; never mock AI outputs or fake progress; verify every phase with real builds and tests before moving forward.

---

## 1. Phase Overview

```mermaid
flowchart LR
    P0["Phase 0: Docs & Memory"] --> P1["Phase 1: Kotlin UI + Auth + DB Foundation"]
    P1 --> P2["Phase 2: FastAPI + Uploads + FFmpeg Engine"]
    P2 --> P3["Phase 3: AI/NLP Dubbing + Subtitles Pipeline"]
    P3 --> P4["Phase 4: Hardening, QA & Deployment"]
    P4 --> PF["Future Backlog (Cartoon / 360 VR / AI Enhance)"]
```

| Phase | Core Focus | Exit Gate (Must Pass Before Next Phase) |
| :--- | :--- | :--- |
| **Phase 0** | Documentation (`docs/`), `MEMORY.md`, architecture & license audit | All 10 requested docs + `MEMORY.md` written and cross-checked |
| **Phase 1** | Database schema + RLS + seeds; Kotlin Android project setup, Material 3 theme, Navigation Compose (all 21 routes), Auth, Profile, Languages, Upload/URL/Settings UI shells | `./gradlew assembleDebug` green; Alembic migrate up/down/seed green; JWT Auth + Profile + Languages live against backend |
| **Phase 2** | Docker Compose stack, direct presigned uploads, FFprobe, conditional FFmpeg quality & device optimization, original audio extraction, authorized social URL downloader, WebSocket progress, ExoPlayer preview & WorkManager downloads | End-to-end real upload → `480p` quality-only (`-c:a copy`) → live WS progress → ExoPlayer preview & download |
| **Phase 3** | AI GPU worker (`faster-whisper`, optional `WhisperX`, `spaCy`+`indic-nlp-library`, `IndicTrans2`, `Indic Parler-TTS` / Cloud adapter, `pysubs2` SRT/VTT/ASS, audio sync, optional Demucs/Pyannote) + combined 10-step DAG | End-to-end Hindi → Kannada: (a) subtitles-only, (b) voice-only, (c) voice + subtitles sharing 1 ASR run, verified visually & aurally |
| **Phase 4** | Rate limits, SSRF penetration checks, RLS audit, R8 release build, performance profiling, CI/CD, deployment docs & final walkthrough | All unit/integration/UI/security tests green; production Docker & signed AAB checklist passed |
| **Future** | AI Cartoon Conversion, 360° VR Creation, Advanced AI Video Enhancement | Starts **only** after Phases 1–4 are complete & verified |

---

## 2. Standard Feature Implementation Loop (Per Feature)
Every single feature inside Phases 1–3 follows this 9-step loop:
1. **Confirm architecture & contract** (`DATABASE_DESIGN.md`, `API_DOCUMENTATION.md`, `NAVIGATION.md`).
2. **Create/update backend DB models & migrations** (if needed).
3. **Implement backend service, validation, entitlements & API/Celery tasks.**
4. **Add backend automated tests** (unit + integration).
5. **Implement Android Kotlin domain models, use cases, DTOs & repository.**
6. **Build Compose UI screen(s) + ViewModel (`StateFlow`) + Navigation wiring.**
7. **Add Android unit/UI tests and run `./gradlew assembleDebug`.**
8. **Manually verify real end-to-end behavior (zero fake progress/results).**
9. **Update `MEMORY.md` and affected docs.**

---

## 3. Detailed Phase Breakdown

### Phase 0 — Documentation & Foundation Blueprint
- Produce all 10 detailed docs inside `docs/` + `MEMORY.md`.
- Complete AI model license/commercial/Kannada compatibility verification.
- *Status:* Completing now.

### Phase 1 — Database, Auth Foundation & Native Kotlin Android Shell
**Backend Milestone 1A:**
- Initialize `backend/` (`pyproject.toml`, `requirements-api.txt`, `core/config.py`, `logging.py`, `exceptions.py`, `security.py`).
- Author Alembic migrations `0001_initial_schema.py`, `0002_rls_policies.py`, `0003_seed_plans_and_languages.py`.
- Implement `/health/live`, `/health/ready`, `/capabilities`, `/profile`, `/plans`, `/subscriptions/me`, `/usage/summary`, `/languages`, `/projects`.

**Android Milestone 1B:**
- Initialize `android/` Gradle Kotlin DSL project (`com.linguavision.ai`, `libs.versions.toml`, Hilt, KSP, Room, DataStore, Retrofit, OkHttp, Kotlinx Serialization, Media3, WorkManager, Coil).
- Build Dark Navy + Purple/Cyan Material 3 design system + Indic `Noto Sans` font resources + reusable components.
- Implement `SecureTokenStore`, `AuthInterceptor`, `TokenAuthenticator`, `AppResult`.
- Build type-safe `Routes.kt`, `AppNavHost.kt`, `BottomNavBar.kt` covering all 21 screens.
- Complete real Auth flow (Splash → Onboarding → Login/Signup → Home Dashboard) wired to Supabase Auth + FastAPI `/profile`.
- Complete interactive **Workflow UI screens** (Video Upload picker, URL Input, Language Selection, Translation Settings, Video Quality Selection w/ upscaling disclaimer, Device Optimization w/ Fit/Crop preview, Subtitle Customization w/ live canvas preview), plus Profile, Subscription (displaying real DB `plan_configs`), and Coming Soon detail screens.
- *Honesty Rule in Phase 1:* Before Phase 2/3 backend workers are wired, "Generate" clearly informs the user which backend module is pending—never fakes a completed job!

### Phase 2 — Media Backend, Uploads, FFmpeg, Audio Extraction & Authorized Downloader
- Create `infra/docker-compose.yml` (`postgres`, `redis`, `minio`, `api`, `worker-media`, `worker-downloads`, `beat`) + `Dockerfile.worker-media` (with `libass` + HarfBuzz + Noto Indic fonts).
- Implement `core/storage.py`, `core/ssrf.py`, `core/rate_limit.py`, `uploads/magic_bytes.py`.
- Build direct-to-storage presigned upload (`init` → Android `VideoUploadWorker` streaming PUT → `complete` → Celery `probe_video_task`).
- Build `media_engine/` (FFprobe metadata, safe arg-list FFmpeg builder with `-c:v copy` / `-c:a copy` skip optimization, quality scale, device fit/crop, `-progress pipe:1` parser).
- Implement `ws/router.py` (first-frame JWT auth + Redis Pub/Sub bridge) + Android `JobWebSocketClient` with reconnect + REST polling fallback.
- Implement Video Quality + Device Optimization jobs end-to-end.
- Implement Original Audio Extraction (`MP3`, `WAV`, `M4A`, `AAC`).
- Implement Social Media Video Downloader (`direct_authorized` + SSRF-safe inspection + official API adapter hooks + `promote-to-upload`).
- Wire Android `ProcessingStatusScreen`, `VideoPreviewScreen` (Media3 ExoPlayer), `DownloadsScreen` (`MediaDownloadWorker` + `MediaStore` + Room), and `ProjectHistoryScreen`.

### Phase 3 — Full AI & NLP Translation, Dubbing & Subtitles Pipeline
- Create `infra/Dockerfile.worker-ai` + `infra/docker-compose.gpu.yml` (CUDA + PyTorch + Indic fonts + HF cache volume).
- Build pluggable AI providers with explicit `PROVIDER_NOT_CONFIGURED` errors when missing:
  - `transcription/`: `faster-whisper` ASR + auto language detection + optional `WhisperX` (using verified `languages.align_model_id`).
  - `translation/`: `nlp_preprocess.py` (`spaCy` + `indic-nlp-library` + `IndicTransToolkit`) + `IndicTrans2` MIT adapter.
  - `subtitles/`: `pysubs2` line-wrapper, CPS guard, `SRT`/`VTT`/`ASS` generator, soft mux & `libass` hardcoded burn-in (verified with Kannada text!).
  - `tts/`: `Indic Parler-TTS` (Apache 2.0) adapter + optional Cloud TTS adapter + optional Piper adapter (permissive voices only) + segment duration reconciliation (`atempo` clamp + silence pad + ducking mix).
  - Optional `Demucs` vocal separation & `pyannote.audio` speaker diarization behind capability flags.
- Wire combined 10-step DAG (`video_jobs/planner.py` + `workers/ai_tasks.py`) sharing **one** ASR run when both dubbing and subtitles are enabled.
- Enforce `usage_records` reserve/commit/release + `priority` Celery queue routing for Premium.
- Complete Audio Extraction `translated` and `separated_vocals` modes.
- Run real Hindi → Kannada verification suite across all 4 independent/combined combinations.

### Phase 4 — Quality Hardening, Security Audit & Release Preparation
- Run full backend pytest suite, Android unit & Compose UI tests, RLS isolation verification, SSRF & command-injection audit, APK secret scan.
- Profile cold start, Compose recompositions, large video upload stability on mobile network switches, ExoPlayer buffering.
- Configure R8 shrinking & release signing instructions, CI pipeline (GitHub Actions for `ruff`/`pytest`/`gradlew assembleDebug testDebugUnitTest`), deployment runbooks.
- Generate final walkthrough & complete `MEMORY.md`.

---

## 4. Critical Dependencies & Decision Checkpoints
| Checkpoint | Needed Before | Fallback If Unavailable |
| :--- | :--- | :--- |
| Supabase project credentials (URL, anon key, JWT secret/JWKS) | Phase 1 live auth | Local Docker Postgres + mocked JWT test issuer for CI only |
| Docker Desktop working locally | Phase 2 local stack | Run Redis/Postgres/FFmpeg natively during dev (documented) |
| NVIDIA GPU (12–24 GB VRAM) or cloud GPU VM | Phase 3 local `Indic Parler-TTS` / `Whisper large-v3` | Use Cloud TTS/ASR adapter via backend env vars or run `worker-ai` on Colab/RunPod/L4 VM |
| Hugging Face Token (`HF_TOKEN`) + accepted model terms | Optional `pyannote.audio` & gated Indic repos | Explicitly disable optional diarization (`PROVIDER_NOT_CONFIGURED`) |
| Official YouTube/Instagram/Facebook API app credentials | Official platform download adapters | Ship `direct_authorized` URL adapter first; show clear notice for unconfigured platform APIs |
