# LinguaVision AI — System Architecture

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23

---

## 1. High-Level Architecture Overview

LinguaVision AI uses a **decoupled client-server, event-driven worker architecture**:
- **Client:** Native Android **Kotlin** app (Jetpack Compose, Material 3, Clean Architecture + MVVM/MVI).
- **API Gateway:** Modular **FastAPI** monolith exposing versioned REST (`/api/v1`) and WebSocket (`/api/v1/ws/jobs/{job_id}`) endpoints.
- **Identity, Database & Storage:** **Supabase Auth** (JWT), **PostgreSQL** with Row-Level Security (RLS), and **Supabase Storage / S3-compatible object storage** (MinIO for local dev).
- **Async Processing Fabric:** **Redis** (Celery broker + Pub/Sub + rate-limiting store) dispatching jobs to specialized Celery worker pools: `media_cpu`, `ai_gpu`, `priority`, and `downloads`.

```mermaid
flowchart LR
    subgraph Android["Native Android App (Kotlin + Jetpack Compose)"]
        UI["21 Material 3 Screens"]
        VM["ViewModels + StateFlow"]
        UC["Domain Use Cases"]
        REPO["Repositories (Offline-First)"]
        ROOM["Room DB + DataStore"]
        EXO["Media3 ExoPlayer & Transformer"]
        WM["WorkManager (Upload / Download)"]
        NET["Retrofit + OkHttp REST/WS"]
    end

    subgraph CloudData["Auth, Metadata & Storage"]
        AUTH["Supabase Auth (JWT / JWKS)"]
        PG["PostgreSQL + RLS (12+1 Tables)"]
        S3["Private Object Storage / S3 / MinIO"]
    end

    subgraph Backend["FastAPI Backend Cluster (Docker)"]
        GW["FastAPI REST + WS Gateway"]
        REDIS["Redis (Broker + Pub/Sub + Rate Limit)"]
        BEAT["Celery Beat (Cleanup / TTL)"]
        subgraph Workers["Celery Worker Pools"]
            W_CPU["media_cpu (FFmpeg / FFprobe / pysubs2)"]
            W_AI["ai_gpu (WhisperX / IndicTrans2 / Parler-TTS / Demucs)"]
            W_PRIO["priority (Premium Lane)"]
            W_DL["downloads (Authorized URL Fetcher)"]
        end
    end

    UI --> VM --> UC --> REPO
    UI --> EXO
    REPO --> ROOM
    REPO --> NET
    REPO --> WM

    NET -- "Sign-In / Refresh" --> AUTH
    NET -- "REST + Bearer JWT" --> GW
    NET -- "WSS Progress Events" --> GW
    WM -- "Presigned PUT / GET" --> S3

    GW --> AUTH
    GW --> PG
    GW --> S3
    GW --> REDIS

    REDIS --> W_CPU
    REDIS --> W_AI
    REDIS --> W_PRIO
    REDIS --> W_DL
    BEAT --> REDIS

    W_CPU --> PG
    W_CPU --> S3
    W_CPU -- "Job Events" --> REDIS
    W_AI --> PG
    W_AI --> S3
    W_AI -- "Job Events" --> REDIS
    W_PRIO --> PG
    W_PRIO --> S3
    W_PRIO -- "Job Events" --> REDIS
    W_DL --> PG
    W_DL --> S3
    W_DL -- "Job Events" --> REDIS
```

---

## 2. Component Architecture

### 2.1 Android Kotlin Layering (Clean Architecture)
```text
┌──────────────────────────────────────────────────────────┐
│ Presentation Layer (feature/* + core/designsystem)       │
│  Jetpack Compose Screens · State Holders · NavHost       │
│  ViewModels exposing StateFlow<UiState> & SharedFlow     │
└───────────────────────────┬──────────────────────────────┘
                            │ invokes
┌───────────────────────────▼──────────────────────────────┐
│ Domain Layer (domain/)                                   │
│  Pure Kotlin Models · Repository Interfaces · Use Cases  │
│  (ValidateJobConfig, BuildJobSummary, CheckEntitlements) │
└───────────────────────────┬──────────────────────────────┘
                            │ implemented by
┌───────────────────────────▼──────────────────────────────┐
│ Data Layer (data/ + core/network + core/database)        │
│  Retrofit Services · OkHttp Auth/WS · Kotlinx DTOs       │
│  Room DAOs · DataStore · WorkManager Workers · Mappers   │
└──────────────────────────────────────────────────────────┘
```
*Rule:* `domain/` has zero Android framework imports (pure Kotlin) so business logic is fast and unit-testable on the JVM.

### 2.2 Modular FastAPI Backend Boundaries
Each domain module lives inside `backend/app/modules/<name>/` with clean separation (`router.py`, `schemas.py`, `service.py`, `repository.py`, plus `provider.py` for AI modules):

| Module | Responsibility |
| :--- | :--- |
| `auth` | Supabase JWT/JWKS validation, `CurrentUser` dependency, token claims parsing |
| `users` | Profile read/update, account deletion orchestration |
| `subscriptions` | Reads `plan_configs` + `subscriptions`, computes remaining quotas, enforces entitlement checks |
| `projects` | Project CRUD, filtering, cascading soft/hard delete |
| `uploads` | `init` presigned PUT URL, validation, `complete` trigger, FFprobe metadata ingestion |
| `video_jobs` | Conditional job DAG planning, quota reservation/release, cancel, retry, history |
| `transcription` | `ASRProvider` (`faster-whisper`) + `AlignmentProvider` (`WhisperX` + explicit `wav2vec2` map) |
| `translation` | NLP preprocessing (`spaCy` + `indic-nlp-library`) + `TranslationProvider` (`IndicTrans2` / adapter) |
| `tts` | `TTSProvider` (`Indic Parler-TTS` / Cloud / Piper) + segment time-sync & ducking mixer |
| `subtitles` | `pysubs2` line wrapping, styling, `SRT`/`VTT`/`ASS` generation & storage |
| `audio` | Audio extraction, optional `SeparationProvider` (`Demucs`), MP3/WAV/M4A/AAC encoding |
| `downloads` | Authorized social/direct URL validation, SSRF guard, official API adapters, download job management |
| `media_engine` | Safe FFmpeg/FFprobe argument-list builders, `-progress` parser, upscaling check |
| `ws` | WebSocket auth frame handler, ownership check, Redis Pub/Sub fan-out |

---

## 3. Core Sequence Flows

### 3.1 Direct-to-Storage Video Upload & Metadata Probe
```mermaid
sequenceDiagram
    actor User
    participant App as Android App (WorkManager)
    participant API as FastAPI API
    participant DB as PostgreSQL
    participant S3 as Object Storage (S3/MinIO)
    participant W as media_cpu Worker

    User->>App: Select video file
    App->>App: Local MIME & size check
    App->>API: POST /api/v1/uploads/init (filename, mime, size_bytes, project_id)
    API->>DB: Verify entitlement quota & create uploaded_videos (status=pending_upload)
    API->>S3: Generate 15-min presigned PUT URL (UUID object key)
    API-->>App: 201 {upload_id, put_url, object_key, expires_at}

    App->>S3: Streaming PUT chunks (ContentResolver InputStream)
    S3-->>App: 200 OK

    App->>API: POST /api/v1/uploads/{upload_id}/complete
    API->>S3: HEAD object + read leading magic bytes
    API->>DB: Update status=probing
    API->>W: Enqueue probe_video_task(upload_id, user_id)
    API-->>App: 202 {upload_id, status: "probing"}

    W->>S3: Range/stream fetch for FFprobe
    W->>DB: Save width, height, fps, duration, codecs, rotation; status=ready
    W-->>App: WS event upload.ready (or polling read)
```

### 3.2 Combined Conditional Video Generation Job (DAG)
```mermaid
flowchart TD
    Submit["POST /api/v1/jobs (flags + settings)"] --> Validate["Validate Ownership, Entitlements & At-Least-One Flag"]
    Validate --> Reserve["Reserve Quota + Insert video_jobs (queued)"]
    Reserve --> Route{"Tier Priority?"}
    Route -- Premium --> PQ["Queue: priority"]
    Route -- Free --> CQ["Queue: media_cpu / ai_gpu"]

    PQ --> Plan["Build Execution Plan (DAG)"]
    CQ --> Plan

    Plan --> NeedASR{"Voice Translation OR Subtitles?"}
    NeedASR -- Yes --> Extract["FFmpeg Extract 16kHz WAV"]
    Extract --> Sep{"Vocal Separation Requested?"}
    Sep -- Yes --> Demucs["Demucs (vocals + accompaniment)"]
    Sep -- No --> ASR["Whisper ASR + Lang Detect (Runs ONCE)"]
    Demucs --> ASR
    ASR --> Align["Optional WhisperX Align + Pyannote Diarization"]
    Align --> NLP["NLP Preprocess (spaCy / indic-nlp-library)"]

    NLP --> BranchV{"Voice Translation?"}
    NLP --> BranchS{"Subtitles?"}

    BranchV -- Yes --> MTV["IndicTrans2 MT (Voice)"]
    MTV --> TTS["Indic Parler-TTS / Cloud TTS"]
    TTS --> Sync["Time-Sync + Ducking Mix"]

    BranchS -- Yes --> MTS{"Subtitle Lang != Source?"}
    MTS -- Yes --> MTS_Run["IndicTrans2 MT (Subtitles)"]
    MTS -- No --> SubGen["pysubs2 Build SRT/VTT/ASS"]
    MTS_Run --> SubGen

    NeedASR -- No --> FinalMux["Conditional FFmpeg Render / Mux"]
    BranchV -- No --> FinalMux
    BranchS -- No --> FinalMux
    Sync --> FinalMux
    SubGen --> FinalMux

    FinalMux --> UploadOut["Upload Outputs (MP4 / SRT / VTT) to Private S3"]
    UploadOut --> Record["Insert generated_videos / subtitles / usage_records"]
    Record --> Notify["Publish Redis job.completed → WebSocket → Android"]
```

### 3.3 Real-Time WebSocket Progress Architecture
```mermaid
sequenceDiagram
    participant W as Celery Worker
    participant R as Redis Pub/Sub (job_events:{job_id})
    participant WS as FastAPI WS Gateway
    participant App as Android OkHttp WS

    App->>WS: Connect wss://host/api/v1/ws/jobs/{job_id}
    App->>WS: Send {"type":"auth","token":"<jwt>"}
    WS->>WS: Verify JWT + DB ownership of job_id
    WS-->>App: {"type":"snapshot", ...current DB state...}
    WS->>R: SUBSCRIBE job_events:{job_id}

    loop Each real stage / FFmpeg progress tick (<= 2 Hz)
        W->>R: PUBLISH {"type":"progress","stage":"rendering","percent":62.4,...}
        R-->>WS: Message delivered
        WS-->>App: Forward JSON frame
    end

    W->>R: PUBLISH {"type":"completed","outputs":{...}}
    R-->>WS: Message delivered
    WS-->>App: Forward completed frame & close cleanly
```
*Resilience:* If WebSocket drops (screen lock / elevator / cellular switch), Android reconnects with backoff and receives an immediate fresh `snapshot` from PostgreSQL so no events are ever missed; after 5 failed reconnects it falls back cleanly to `GET /api/v1/jobs/{job_id}` polling.

---

## 4. State Machine — `video_jobs.status`

```mermaid
stateDiagram-v2
    [*] --> queued
    queued --> probing
    queued --> cancelled
    probing --> extracting_audio : needs_asr_or_audio
    probing --> rendering : video_only_transform
    probing --> failed

    extracting_audio --> separating_audio : separation_enabled
    extracting_audio --> transcribing
    separating_audio --> transcribing
    transcribing --> aligning : align_enabled
    transcribing --> preprocessing_nlp
    aligning --> diarizing : diarization_enabled
    aligning --> preprocessing_nlp
    diarizing --> preprocessing_nlp
    preprocessing_nlp --> translating
    preprocessing_nlp --> generating_subtitles : source_subs_only

    translating --> synthesizing_tts : voice_enabled
    translating --> generating_subtitles : subs_only
    synthesizing_tts --> syncing_audio
    syncing_audio --> generating_subtitles : subs_enabled
    syncing_audio --> rendering : voice_only
    generating_subtitles --> rendering

    rendering --> uploading_output
    uploading_output --> completed
    uploading_output --> failed

    extracting_audio --> cancelled
    transcribing --> cancelled
    translating --> cancelled
    synthesizing_tts --> cancelled
    rendering --> cancelled

    extracting_audio --> failed
    separating_audio --> failed
    transcribing --> failed
    translating --> failed
    synthesizing_tts --> failed
    rendering --> failed

    completed --> [*]
    failed --> [*]
    cancelled --> [*]
```

*Cancellation Rule:* Setting `video_jobs.cancel_requested = true` checks between stages and sends `SIGTERM` to active FFmpeg subprocesses via a tracked PID registry, transitioning cleanly to `cancelled` and releasing unspent quota reservation.

---

## 5. Worker Pool & Hardware Scaling Strategy

| Worker Pool | Queue Name | Container Base | Recommended Hardware | Concurrency Model |
| :--- | :--- | :--- | :--- | :--- |
| `worker-media` | `media_cpu` | Debian Slim + FFmpeg (`libass`, HarfBuzz, Noto Indic fonts) | 4–8 vCPU, 8–16 GB RAM | Prefork (`concurrency=2–4`) |
| `worker-ai` | `ai_gpu` | NVIDIA CUDA PyTorch image + cached HF models | 1 GPU (L4/T4/A10G, 16–24 GB VRAM), 32 GB RAM | Solo / 1 task per GPU (`--concurrency=1` to avoid OOM) |
| `worker-priority` | `priority` | Dedicated lane (same image as media/ai per sub-queue) | Reserved capacity for Premium jobs | Isolated from Free backlog |
| `worker-downloads` | `downloads` | Lightweight Python HTTP + SSRF guard | 2 vCPU, 2–4 GB RAM | Event/threads (`concurrency=4–8`) |
| `celery-beat` | — | Minimal Python image | 0.5 vCPU, 512 MB RAM | Single replica (singleton) |

> **Local Dev / CPU-Only Mode:** `worker-ai` is optional in `docker-compose.yml`. When omitted or missing models/tokens, API returns honest `503 PROVIDER_NOT_CONFIGURED` for AI-dependent jobs while Phase 1–2 media workflows (`FFmpeg`, quality conversion, device optimization, original audio extraction, direct authorized downloads) run fully on CPU.

---

## 6. Storage Layout Convention (Private Bucket)

Never use user-supplied filenames as storage keys. Every object uses deterministic UUID paths:
```text
uploads/{user_id}/{upload_id}/source.{ext}
intermediate/{job_id}/audio_16k.wav
intermediate/{job_id}/vocals.wav
intermediate/{job_id}/accompaniment.wav
intermediate/{job_id}/dubbed_track.wav
intermediate/{job_id}/styled.ass
outputs/{user_id}/{job_id}/video_{generated_id}.mp4
outputs/{user_id}/{job_id}/subtitles_{subtitle_id}_{lang}.srt
outputs/{user_id}/{job_id}/subtitles_{subtitle_id}_{lang}.vtt
audio_exports/{user_id}/{export_id}/audio.{ext}
downloads/{user_id}/{download_id}/media.{ext}
```
*Lifecycle Rule:* Prefix `intermediate/` auto-expires in 24 hours via S3/MinIO lifecycle policy **in addition to** immediate worker deletion on job completion/failure.

---

## 7. Security Boundaries & Trust Zones

- **Zone 1 (Untrusted Client — Android APK):** Contains only public API base URL & public anon auth key. All user inputs, MIME claims, and plan tier displays are treated as untrusted hints.
- **Zone 2 (DMZ / API Gateway — FastAPI):** Enforces TLS, CORS allowlist, rate limits, JWT signature verification, Pydantic validation, ownership checks, and entitlement checks.
- **Zone 3 (Private Internal Network — Redis, Workers, PostgreSQL):** Never exposed to the public internet. Workers hold narrow secrets (AI/HF keys, S3 write creds, DB service role).
- **Zone 4 (External Internet — Authorized URL Sources):** Reached **only** through `worker-downloads` with strict SSRF IP-filtering proxy logic and no internal network routing.
