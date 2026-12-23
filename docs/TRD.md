# LinguaVision AI — Technical Requirements Document (TRD)

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Purpose:** Translate product requirements (`PRD.md`) into concrete, verifiable engineering, AI pipeline, security, testing, deployment, and compliance specifications.

---

## 1. Engineering Constraints & Mandates

1. **Android Client:** 100% Native **Kotlin 2.x** (no Java sources, no Flutter, no React Native). Minimum SDK `26` (Android 8.0), Target/Compile SDK `35`.
2. **Backend:** Python `3.11+` modular **FastAPI** monolith with decoupled **Celery** workers (`media_cpu`, `ai_gpu`, `priority`, `downloads`) and **Redis** broker/Pub-Sub.
3. **Zero Synchronous Heavy Work:** FastAPI request handlers **must never** execute FFmpeg transcoding, FFprobe on huge remote files, Whisper inference, MT, TTS, or large file proxying directly in the HTTP thread.
4. **Command Safety:** All FFmpeg/FFprobe calls **must** use argument arrays (`subprocess.run([...], shell=False)` or `asyncio.create_subprocess_exec(*args)`). Shell interpolation (`shell=True`) is strictly forbidden.
5. **No Fake Execution:** Missing API keys, missing Hugging Face tokens, disabled providers, or unavailable GPUs **must** produce explicit `503 PROVIDER_NOT_CONFIGURED` responses or structured `failed` job records with `error_code = "PROVIDER_NOT_CONFIGURED"`.
6. **Honest Progress:** Progress percentages come strictly from completed pipeline steps, chunk counters (`done_chunks / total_chunks`), or FFmpeg `-progress pipe:1` (`out_time_us / duration_us`).

---

## 2. Detailed AI & NLP Pipeline Technical Specification

### 2.1 Pipeline Stages & Provider Interfaces

Every AI capability sits behind an abstract Python Protocol/ABC in `backend/app/modules/` so models can be swapped via configuration without altering orchestration code.

```text
Input Video
  │
  ├─► [Stage 1] FFprobe Metadata Probe (width, height, fps, duration, codecs, rotation, audio channels)
  │
  ├─► [Stage 2] Audio Extraction (16 kHz mono PCM WAV for ASR; 44.1/48 kHz stereo retained for mixing/Demucs)
  │
  ├─► [Stage 3] Optional Vocal Separation (Demucs) — only if user enables preserve_bg_audio / separated audio export
  │       └─ outputs: vocals.wav, accompaniment.wav
  │
  ├─► [Stage 4] ASR & Language Detection (faster-whisper) — RUNS ONCE per job, shared by Dubbing + Subtitles
  │       └─ outputs: detected_lang, confidence, raw_segments[{start, end, text}]
  │
  ├─► [Stage 5] Optional Forced Word Alignment (WhisperX + explicit HF wav2vec2 checkpoint for target source lang)
  │       └─ fallback: Whisper segment timestamps if no verified align model exists for lang
  │
  ├─► [Stage 6] Optional Speaker Diarization (pyannote.audio) — requires HF_TOKEN + gated model acceptance
  │       └─ assigns speaker_id to aligned segments
  │
  ├─► [Stage 7] NLP Preprocessing
  │       ├─ Unicode NFKC normalization, filler/artifact cleanup, hallucination loop deduplication
  │       ├─ Non-Indic: spaCy sentence segmentation & punctuation repair
  │       └─ Indic (hi, kn, ta, te, ml, mr, bn): indic-nlp-library + IndicTransToolkit preprocessor (spaCy only has spacy.blank("kn") tokenizer)
  │
  ├─► [Stage 8] Machine Translation (independent branches if voice_lang != subtitle_lang)
  │       ├─ Branch A (Voice MT): sentence-aware translation optimized for spoken length parity
  │       └─ Branch B (Subtitle MT): readable phrasing constrained for line-length / CPS (chars per second)
  │       └─ Engine: IndicTrans2 (MIT) for EN↔Indic & Indic↔Indic; configurable provider for global pairs
  │
  ├─► [Stage 9A] Subtitle Generation (pysubs2)
  │       ├─ Enforce timing rules (min 0.8s, max 6.5s, gap ≥ 0.04s, CPS ≤ 17 Latin / ≤ 12 Indic target)
  │       ├─ Line wrap (≤ 42 chars/line, max 2 lines)
  │       └─ Export UTF-8 SRT, WebVTT, and styled ASS (for hardcoded burn-in)
  │
  ├─► [Stage 9B] TTS Synthesis & Audio Sync (only if voice translation enabled)
  │       ├─ Engine: Indic Parler-TTS (Apache 2.0) / configured Cloud TTS / approved Piper voice
  │       ├─ Per-segment synthesis → RMS loudness normalization (LUFS target -16)
  │       ├─ Duration reconciliation against source segment window (target_dur = end - start)
  │       │    • If tts_dur > target_dur: pitch-preserving FFmpeg atempo clamped [1.0, 1.30]
  │       │    • If tts_dur > 1.30 * target_dur: borrow adjacent trailing silence gap first; log sync warning if still overflowing
  │       │    • If tts_dur < target_dur: pad with trailing silence to align start of next segment
  │       └─ Optional mixing: overlay dubbed voice on ducked accompaniment.wav (-12 dB to -18 dB ducking)
  │
  └─► [Stage 10] Conditional FFmpeg Render & Mux
          ├─ No quality change + no device opt + no hardcoded subs  ──► -c:v copy
          ├─ Quality and/or device opt and/or hardcoded subs       ──► single filtergraph + H.264/AAC encode
          ├─ No voice translation + compatible target container    ──► -c:a copy
          ├─ Soft subtitles requested                              ──► mux mov_text (MP4) / srt or webvtt (MKV/WebM)
          └─ Output validation via FFprobe + upload to object storage + emit completed event
```

### 2.2 Technical Caveats Addressed Up Front
| Component | Known Caveat | Mandatory Engineering Handling |
| :--- | :--- | :--- |
| **WhisperX (`kn`)** | `DEFAULT_ALIGN_MODELS_HF` has **no built-in Kannada default** | Look up `ALIGN_MODEL_MAP[lang]` in config; verify license card; if absent, gracefully fall back to Whisper segment timestamps and log `alignment_mode = "segment_fallback"` |
| **spaCy (`kn`)** | No official pretrained statistical Kannada pipeline | Use `spacy.blank("kn")` only for basic rules; rely on `indic-nlp-library` + `IndicTransToolkit` for Indic sentence splitting and normalization |
| **IndicTrans2** | Batch memory grows with sequence length | Chunk text into batches (default 16–32 sentences), respect `max_length=256` tokens, preserve sentence IDs to maintain timestamp mapping |
| **XTTS-v2 / NLLB / SeamlessM4T** | Non-commercial licenses (`CPML` / `CC-BY-NC 4.0`); XTTS-v2 lacks Kannada | Blocked by default (`ALLOW_NON_COMMERCIAL_MODELS=false`); architecture never assumes them |
| **Indic Parler-TTS** | High GPU compute vs Piper; prosody prompt driven | Use deterministic description prompts per gender/style; warm model weights in `worker-ai` process memory; enforce per-segment timeout |
| **Hardcoded Kannada Subtitles** | Default FFmpeg builds or missing Indic fonts render broken glyphs (`□□□`) | Docker `worker-media` installs `libass` built with HarfBuzz + FriBidi + `fonts-noto-core` / `Noto Sans Kannada`, `Noto Sans Devanagari`, `Noto Sans Tamil`, `Noto Sans Telugu` |
| **FFmpeg Codec Licensing** | `--enable-gpl` (`libx264`, `libx265`) invokes GPL terms | Document distribution boundary in `TECH_STACK.md`; backend worker runs as isolated service (no linking into APK) |
| **Demucs Weights** | Code is MIT; some default checkpoints derive from MUSDB18 academic sets | Gated behind `SEPARATION_ENABLED` feature flag with license audit flag |

---

## 3. Media Engine Technical Requirements (FFmpeg / FFprobe)

### 3.1 Supported Input & Output Formats
- **Video Inputs:** MP4 (`.mp4`), WebM (`.webm`), QuickTime (`.mov`), Matroska (`.mkv`). Codecs: H.264, H.265/HEVC, VP8, VP9, AV1. Audio: AAC, MP3, Opus, Vorbis, PCM.
- **Video Outputs:** MP4 (`libx264` + `aac` + `mov_text` soft subs + `+faststart` for instant mobile streaming) or MKV when required for wider subtitle codec compatibility.
- **Audio Exports:** `MP3` (`libmp3lame`, 192 kbps), `WAV` (`pcm_s16le`, 44.1 kHz), `M4A` (`aac`, 192 kbps, IPod/MP4 container), `AAC` (`adts`).
- **Subtitle Exports:** `SRT` (UTF-8), `VTT` (UTF-8, WebVTT header), `ASS` (internal burn-in representation via `pysubs2`).

### 3.2 Exact FFmpeg Filter Rules
- **Quality-Only Scale (e.g., `720p`, preserving aspect ratio):**
  `scale=-2:720:flags=lanczos` (landscape) or `scale='if(gt(iw,ih),-2,720)':'if(gt(iw,ih),720,-2)':flags=lanczos`
- **Device Optimization — Fit (Pad/Letterbox):**
  `scale={W}:{H}:force_original_aspect_ratio=decrease:flags=lanczos,pad={W}:{H}:(ow-iw)/2:(oh-ih)/2:color=black,setsar=1`
- **Device Optimization — Crop (Center Fill):**
  `scale={W}:{H}:force_original_aspect_ratio=increase:flags=lanczos,crop={W}:{H},setsar=1`
- **Hardcoded Styled Subtitles:**
  Append `ass='{escaped_ass_path}'` **after** scale/pad/crop so captions render cleanly at final output resolution (not stretched or blurred).
- **Upscaling Detection:** Flag `is_upscale = (target_height > source_height)` in both FFprobe response preview and job metadata.
- **FFmpeg Progress Parsing:** Pass `-progress pipe:1 -nostats`, parse `out_time_us`, compute `clamp(out_time_us / (duration_s * 1e6), 0, 1)`, throttle Redis Pub/Sub emission to max **2 updates/second** per job to prevent flooding mobile WebSockets.
- **Resource Safeguards:** Per-process execution timeout (scaled by duration + factor), `-threads` cap inside container, temp directory cleanup in `finally` blocks.

---

## 4. Android Kotlin Technical Requirements

### 4.1 Architecture & Concurrency
- **Pattern:** Clean Architecture + Unidirectional Data Flow (MVVM/MVI): `Compose UI` → `ViewModel` (`StateFlow<UiState>`, `Channel<UiEffect>`) → `Domain UseCases` → `Repository` (Single Source of Truth coordinating `Room` + `Retrofit`).
- **Threading:** All network, file I/O, hashing, and Room queries execute on `Dispatchers.IO`; heavy JSON/mapping on `Dispatchers.Default`; UI mutations on `Dispatchers.Main.immediate`.
- **Lifecycle Awareness:** Collect flows via `collectAsStateWithLifecycle()`. Cancel WebSocket collectors safely when `ProcessingStatusScreen` leaves foreground while keeping `WorkManager` upload/download tasks alive.
- **Offline Caching:** `Room` caches user profile metadata, language catalog, project history, and downloaded media paths (`local_uri`). `DataStore` stores onboarding flag, theme/UI preferences, and last selected settings.

### 4.2 Networking & Auth Token Lifecycle
- **Retrofit + OkHttp:** Typed `ApiResponse<T>` / sealed `AppResult<T>` error mapping (`Network`, `Unauthorized`, `Forbidden`, `QuotaExceeded`, `ProviderNotConfigured`, `Validation`, `Server`).
- **Token Storage:** Supabase `access_token` and `refresh_token` stored in Android **Keystore-backed encrypted storage** (never plain `SharedPreferences` or `DataStore`).
- **OkHttp `Authenticator`:** Single-flight mutex refresh on `401 Unauthorized`; if refresh fails, emit global auth-expired event returning user cleanly to `LoginScreen`.
- **WebSocket:** `OkHttp WebSocket` connects to `wss://<host>/api/v1/ws/jobs/{job_id}`, sends `{ "type": "auth", "token": "<jwt>" }` as the **first JSON message** (preventing JWT leakage in URL query logs), auto-reconnects with exponential backoff (`1s → 2s → 4s → 8s → 15s`, max 5 attempts), then falls back seamlessly to `GET /api/v1/jobs/{job_id}` polling every 3s.

### 4.3 Large File Upload & Download Handling
- **Upload:** Never load whole video files into JVM RAM (`ByteArray`). Stream via custom OkHttp `RequestBody` reading `ContentResolver.openInputStream(uri)` in chunks (`64 KB`), reporting exact bytes uploaded to `WorkManager` notification & UI progress bar.
- **Direct-to-Storage:** PUT bytes directly to the backend-issued presigned storage URL (avoiding FastAPI timeouts/RAM pressure).
- **Download:** `WorkManager` worker streams signed GET URL directly into `MediaStore` (`Movies/LinguaVision AI` / `Music/LinguaVision AI` / `Documents/LinguaVision AI` for SRT/VTT) using scoped storage (no legacy `WRITE_EXTERNAL_STORAGE` on API 29+).

---

## 5. Security Technical Requirements

| Control | Technical Specification |
| :--- | :--- |
| **Authentication** | Supabase Auth issuing JWTs; FastAPI verifies signature (JWKS RS256/ES256 or HS256 secret), `exp`, `aud`, `iss` on every protected request |
| **Authorization & RLS** | Dual-layer defense: FastAPI checks `resource.user_id == current_user.id` AND PostgreSQL RLS enforces `auth.uid() = user_id` |
| **Celery Worker Ownership** | Every task payload passes `job_id` + `user_id`; task reloads DB row and asserts ownership before processing or writing output |
| **File Upload Validation** | Check allowed MIME + extension + file size cap (`plan_configs`) + **magic-byte inspection** (e.g., `ftyp` for MP4/MOV, `1A 45 DF A3` for MKV/WebM) + post-upload FFprobe verification |
| **SSRF Protection (URL Inputs)** | Allow only `http`/`https`; resolve DNS; block RFC1918 private ranges, loopback (`127.0.0.0/8`, `::1`), link-local (`169.254.169.254` cloud metadata), multicast, reserved IPs; re-validate **every redirect hop**; enforce max redirects (3), timeout (15s), and streaming byte cap |
| **Rate Limiting** | Redis sliding-window / token-bucket limiter: stricter on `/auth/*`, `/uploads/init`, `/jobs`, `/downloads` (e.g., configurable RPM per user + IP) |
| **Secrets Management** | `.env` gitignored; production secrets injected via platform secret manager; `BuildConfig` in Android contains **only** public base URL and public Supabase anon key (zero service-role keys, zero S3 secrets, zero AI/HF tokens) |
| **Signed Storage URLs** | Upload PUT URLs expire in 15 min; preview/download GET URLs expire in 60 min; object buckets are **private** (never public read) |
| **Input Validation** | Pydantic v2 strict schemas (`extra="forbid"` on mutation payloads), path traversal protection (UUID-generated object keys, never raw user filenames) |
| **Transport Security** | HTTPS/WSS enforced in staging/production; Android `network_security_config.xml` forbids cleartext outside debug `localhost`/`10.0.2.2` |
| **Authorized Downloader Gate** | Allowlist domain adapters (`official_api` or `direct_permitted_http`); reject DRM/encrypted manifests (`.m3u8` Widevine/FairPlay, cookie-gated private URLs) explicitly |

---

## 6. Testing & Quality Assurance Requirements

| Test Layer | Tooling | Mandatory Coverage |
| :--- | :--- | :--- |
| **Backend Unit** | `pytest`, `pytest-asyncio` | FFmpeg arg-builder (`-c:v copy` skip proof, pad/crop math, escaping), SSRF blocklist, quota calculator, subtitle line-wrap/CPS rules, Kannada Unicode preservation |
| **Backend Integration** | `pytest`, `httpx.AsyncClient`, test Postgres + Redis + MinIO | Full upload init/complete flow, JWT rejection (`401`), cross-user isolation (`403`), unconfigured provider (`503`), WebSocket auth frame + event delivery |
| **AI Quality Benchmarks** | Offline evaluation harness | ASR WER (Kannada/Hindi/English samples), MT chrF/BLEU spot checks, TTS loudness (LUFS) & sync drift (`|tts_end - seg_end|`), visual subtitle frame check |
| **Android Unit** | JUnit5 / JUnit4, MockK, Coroutines Test, Turbine | ViewModels, conditional workflow use cases, token refresh authenticator, Room DAOs, repository error mapping |
| **Android UI & Build** | Compose UI Test, `./gradlew assembleDebug` | Form validation, upscaling disclaimer visibility, independent subtitle toggle without voice translation, navigation transitions across all 21 screens |
| **Security Checks** | Static scan + manual checklist | Secret scan (no keys in APK/repo), SQL/command injection review, RLS policy audit |

**Definition of Done for AI/Media Tests:** Every test asserting job success must check actual FFprobe metadata of the generated artifact (not mocked booleans).

---

## 7. Deployment, Environments & Observability Requirements

### 7.1 Environments
| Environment | Backend Infra | Storage | AI Workers | Android Build Type |
| :--- | :--- | :--- | :--- | :--- |
| **Local Dev** | Docker Compose (`api`, `postgres`, `redis`, `minio`, `worker-media`) | MinIO (S3-compatible) | CPU optional (`worker-ai`) or explicit unconfigured state | `debug` (`10.0.2.2` / LAN HTTPS) |
| **Staging** | Container host + managed Supabase | Supabase Storage / S3 | Single GPU VM (optional scale-to-zero) | `staging` (`BuildConfig` staging URL) |
| **Production** | Autoscaled FastAPI + Redis + separate CPU & GPU worker pools | Private S3 / Supabase Storage + lifecycle TTL rules | NVIDIA GPU nodes (L4/T4/A10G class, 16–24 GB VRAM) | `release` (R8/ProGuard, signed AAB) |

### 7.2 Health Checks, Logging & Retention
- `GET /api/v1/health/live` — Process liveness (`200 OK`).
- `GET /api/v1/health/ready` — Verifies PostgreSQL, Redis, Storage bucket reachability, and FFmpeg binary presence (`200` / `503`).
- **Structured Logging:** JSON logs via `structlog` with `timestamp`, `level`, `request_id`, `user_id` (hashed/UUID only, never emails/tokens), `job_id`, `stage`, `duration_ms`.
- **Automatic Cleanup:** Scheduled Celery Beat task purges orphaned uncompleted uploads (> 24h), expired temp chunks immediately after completion, and expired generated artifacts according to `plan_configs.retention_days`.
