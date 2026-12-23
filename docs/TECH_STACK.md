# LinguaVision AI — Technology Stack & AI Model Audit

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Note:** Every AI/NLP model below includes an explicit **license, commercial-use, Kannada/Indic support, and hardware evaluation** before production adoption.

---

## 1. Android Mobile Stack (100% Native Kotlin)

| Category | Technology / Library | Target Version Baseline | Purpose & Rationale |
| :--- | :--- | :--- | :--- |
| Language | **Kotlin** | `2.0.x` / `2.1.x` | 100% native Kotlin; null safety, coroutines, type-safe Compose navigation |
| Build System | **Gradle Kotlin DSL** + Version Catalog | AGP `8.7+`, `libs.versions.toml` | Reproducible, typed multi-dependency builds in Android Studio |
| UI Framework | **Jetpack Compose** + **Material 3** | Compose BOM `2024.12+` / latest stable | Declarative UI, smooth animations, dark navy + purple/cyan design system |
| Navigation | **Navigation Compose** | `2.8.x+` | Type-safe `@Serializable` Kotlin routes, deep links, nested graphs |
| State / Arch | **Lifecycle ViewModel** + `StateFlow` | `2.8.x+` | Unidirectional data flow + `collectAsStateWithLifecycle()` |
| Concurrency | **Kotlin Coroutines & Flow** | `1.9.x+` | Structured concurrency across API, Room, WS, file streaming |
| DI | **Hilt** (`dagger.hilt.android` + KSP) | `2.52+` | Standard Android DI with ViewModel & WorkManager injection |
| Networking | **Retrofit** + **OkHttp** + **Kotlinx Serialization** | Retrofit `2.11+`, OkHttp `4.12+` | REST client, streaming upload, JWT authenticator, native WebSocket |
| Local DB | **Room** (with KSP) | `2.6.x+` | Offline cache for projects, languages, download records |
| Preferences | **DataStore Preferences** | `1.1.x+` | Lightweight settings (onboarding completed, theme, defaults) |
| Secure Storage | **Android Keystore / Encrypted Storage** | Jetpack Security Crypto or direct Keystore AEAD | Encrypted storage for auth tokens (never plaintext!) |
| Background Work | **WorkManager** (+ HiltWorker) | `2.10.x+` | Reliable resumable uploads, downloads, notifications |
| Video/Audio Playback | **Media3 ExoPlayer** | `1.5.x+` | Preview video/audio streams + selectable soft subtitle tracks (`SRT`/`VTT`) |
| Client Media Ops | **Media3 Transformer** | `1.5.x+` | Optional lightweight on-device pre-trim/validation (heavy transcoding stays server-side) |
| Image Loading | **Coil 3** | `3.x` | Async thumbnails & avatars in Compose |
| Unit / UI Testing | **JUnit**, **MockK**, **Turbine**, **Compose UI Test** | Latest stable | ViewModel, Flow, repository, and UI verification |

---

## 2. Backend & Infrastructure Stack (Python)

| Category | Technology | Target Version Baseline | Purpose & Rationale |
| :--- | :--- | :--- | :--- |
| Runtime | **Python** | `3.11` / `3.12` | Broadest compatibility with PyTorch, WhisperX, and Indic ML wheels |
| Web Framework | **FastAPI** | `0.115+` | Async REST + WebSockets + automatic OpenAPI docs |
| Server | **Uvicorn** (standard, uvloop) | `0.32+` | High-performance ASGI server |
| Validation / Config | **Pydantic v2** + `pydantic-settings` | `2.9+` | Strict payload schemas & typed environment configuration |
| ORM | **SQLAlchemy 2.0 (async)** | `2.0.36+` | Modern typed async ORM + raw RLS-compatible SQL support |
| DB Driver | **asyncpg** (async) / **psycopg 3** (Alembic/sync workers) | Latest stable | Fast PostgreSQL connectivity |
| Migrations | **Alembic** | `1.14+` | Versioned DDL + PostgreSQL RLS policy migrations |
| Task Queue | **Celery** | `5.4+` | Distributed queues (`media_cpu`, `ai_gpu`, `priority`, `downloads`) + Celery Beat |
| Broker / Cache | **Redis** | `7.x` | Celery broker, Pub/Sub for WS progress, sliding-window rate limiter |
| Auth | **Supabase Auth** + `PyJWT` / `cryptography` | Latest | Managed signup/login/OAuth; FastAPI validates JWKS locally |
| Database | **Supabase PostgreSQL** (local: `postgres:16`) | `16` | Relational metadata, JSONB config, Row-Level Security |
| Object Storage | **Supabase Storage / S3-compatible** (local: **MinIO**) via `boto3` | Latest | Private buckets + presigned PUT/GET URLs |
| HTTP Client | **httpx** | `0.27+` | Async external API calls & tests |
| Logging | **structlog** | `24.x` | Structured JSON logs with correlation IDs |
| Containerization | **Docker** + **Docker Compose** | v2 | Reproducible API, media worker (FFmpeg+fonts), GPU AI worker |
| Testing | **pytest**, **pytest-asyncio**, **ruff**, **mypy** | Latest | Testing, linting, formatting, static type checking |

---

## 3. Video, Audio & Subtitle Processing Stack

| Tool | License | Role | Critical Notes |
| :--- | :--- | :--- | :--- |
| **FFmpeg / FFprobe** | LGPL-2.1+ (**GPL-2.0+** when built with `libx264`/`libx265`) | Metadata extraction, audio extract, transcode (`360p–2160p`), crop/pad/scale, `atempo` sync, soft/hardcoded subtitle muxing | Server-side isolated worker (never linked into APK). Review commercial GPL obligations if distributing containers externally. |
| **`libass` + HarfBuzz + FriBidi** | ISC / MIT / LGPL | Complex-script subtitle rendering for burn-in | **Mandatory** for accurate Kannada/Devanagari/Tamil/Telugu conjuncts & ligatures! |
| **Noto Sans Fonts** (`Noto Sans`, `Noto Sans Kannada`, `Noto Sans Devanagari`, `Noto Sans Tamil`, `Noto Sans Telugu`, `Noto Sans Malayalam`, `Noto Sans Bengali`) | **SIL Open Font License 1.1 (OFL)** | Hardcoded subtitle typography & Android preview fallback | Commercially safe; bake directly into `Dockerfile.worker-media` |
| **`pysubs2`** | **MIT** | Programmatic `SRT`, `VTT`, and styled `ASS` creation/editing | Supports fonts, margins, alignment, colors, outline, shadows cleanly |
| **`librosa`** / **`soundfile`** | **ISC** / **BSD-3-Clause** | Audio duration, sample-rate checks, silence detection, RMS/loudness diagnostics | Use `ffmpeg atempo`/rubberband for final pitch-preserving time stretch |
| **Media3 Transformer** | **Apache 2.0** | Optional lightweight client-side pre-trim/validation on Android | Keeps simple operations fast without server round-trip |

---

## 4. AI & NLP Toolkit — Complete License, Commercial & Hardware Audit

> [!IMPORTANT]
> **Evaluation Policy:** Models with **Non-Commercial (`CC-BY-NC 4.0`, `CPML`)** licenses or missing Kannada support are **flagged and disabled by default** (`ALLOW_NON_COMMERCIAL_MODELS=false`). Commercial deployment uses the **Recommended Production** column.

| Stage | Model / Tool | License | Commercial Use? | Kannada (`kn`) Support | Hardware / VRAM | Status in LinguaVision AI |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **ASR** | **`faster-whisper`** (CTranslate2 + OpenAI Whisper `large-v3` / `medium` / `small`) | **MIT** | **Yes** | Good zero-shot on `large-v3` (~16–30% baseline WER on benchmarks; fine-tuned `kn` checkpoints lower WER) | CPU (`small`/`medium` slow); GPU **6–10 GB VRAM** (`fp16`/`int8`) for `large-v3` | **Primary Default** |
| **Forced Alignment** | **`WhisperX`** | **BSD-2-Clause** (pipeline; check align model card separately!) | **Yes** (with permissive align weights) | **No built-in default `kn` align model.** Must supply HF `wav2vec2` CTC Kannada checkpoint explicitly (`--align_model`). | **2–4 GB VRAM** | **Optional / Pluggable** (falls back to Whisper segments if absent) |
| **NLP Preprocessing** | **`spaCy`** | **MIT** | **Yes** | Basic `spacy.blank("kn")` tokenization only (**no official pretrained `kn` pipeline**) | Minimal CPU | **Use for English/Latin** |
| **Indic NLP** | **`indic-nlp-library`** + **`IndicTransToolkit`** | **MIT** | **Yes** | Native sentence splitting, Unicode normalization, script handling for Indic languages incl. `kn`, `hi`, `ta`, `te`, `ml`, `mr`, `bn` | Minimal CPU | **Recommended Companion to spaCy** |
| **Translation (Indic)** | **`IndicTrans2`** (AI4Bharat) | **MIT** | **Yes** | **Excellent:** direct Indic↔Indic (e.g., Hindi→Kannada) & EN↔22 scheduled Indian languages | GPU **2–6 GB VRAM** (`fp16`); CPU viable for short batches | **Primary Default (Indic pairs)** |
| **Translation (Global Alt)** | **`NLLB-200`** (Meta) | Code MIT; **Weights CC-BY-NC 4.0** | **No** | Good (200+ langs incl. `kn`) | **2–10 GB VRAM** | **Research/Academic Only** — disabled in prod by default |
| **Multimodal S2ST** | **`SeamlessM4T v2`** (Meta) | **CC-BY-NC 4.0** | **No** | Multimodal speech/text incl. `kn` | **10–16+ GB VRAM** | **Research/Academic Only** — disabled in prod by default |
| **TTS (Legacy Opt A)** | **`XTTS-v2`** (Coqui) | **CPML** (Coqui shut down) | **No** | **NO native Kannada** (17 langs incl. Hindi, NOT `kn`) | **4–6 GB VRAM** | **Do Not Use for Commercial Kannada** |
| **TTS (Legacy Opt B)** | **`Piper TTS`** | Engine **GPL-3.0-or-later**; per-voice licenses | Voice-dependent (+ GPL service isolation) | Community `kn` voices (e.g., SYSPIN Male) inherit Lessac/Blizzard-2013 research base → **non-commercial** | Lightweight **CPU real-time** | **Optional for Permissive Non-Indic Voices Only** |
| **TTS (Primary Open)** | **`Indic Parler-TTS`** (AI4Bharat + HF) | **Apache 2.0** (accept HF repo terms) | **Yes** | **Officially supports Kannada** + 20 Indic langs & English | GPU **6–8 GB VRAM** | **Primary Open-Source Default (Indic + EN)** |
| **TTS (Cloud Adapter)** | Azure AI Speech / Google Cloud TTS / Sarvam / Bhashini (optional plug-in) | Commercial API / Govt terms | **Yes** (per vendor plan) | High-quality Kannada & Hindi neural voices | Zero local GPU | **Recommended CPU-Only Dev / SLA Fallback Adapter** |
| **Speaker Diarization** | **`pyannote.audio`** | **MIT** code (gated HF weights; check model terms or `pyannoteAI` paid API) | **Yes** (under accepted terms / commercial tier) | Language-agnostic | **2–4 GB VRAM** | **Optional** (requires `HF_TOKEN`) |
| **Vocal Separation** | **`Demucs`** (Meta) | **MIT** code (**audit pretrained weight dataset origins — e.g., MUSDB18**) | **Verify weights before commercial prod** | Language-agnostic | **4–8 GB VRAM** (slow on CPU) | **Optional** (behind feature flag) |

---

## 5. NLP Toolkit Breakdown (How Each NLP Task Works)

| NLP Task | Tooling Used | Purpose in Pipeline |
| :--- | :--- | :--- |
| Spoken Language ID | `faster-whisper` lang-detect probe (first 30s audio window) | Auto-detect `hi`, `kn`, `en`, etc. with probability score |
| Text Cleaning & Dedup | Python regex + Unicode `NFKC` + repetition filter | Remove Whisper silence hallucinations, music markers, repeated loops |
| Sentence Segmentation | `spaCy` (Latin langs) + `indic-nlp-library` (Indic langs) | Split continuous ASR text into complete semantic translation units |
| Script & Punctuation Normalization | `IndicTransToolkit` + custom rules | Handle danda (`।` → proper pauses), Hindi/Kannada numerals, code-mixed English tokens (e.g., technical terms) |
| Subtitle Segmentation & Readability | Custom chunker + `pysubs2` | Balance 2-line width (≤ 42 chars), CPS targets, avoid orphan single words |
| Dubbing Length Control | Segment word-ratio estimator | Flag translations likely to exceed TTS `1.30x` speed-up threshold |

---

## 6. Recommended Development & Production Hardware Profiles

| Profile | CPU | RAM | GPU / VRAM | Disk | Capabilities |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Android Developer Laptop (No GPU)** | 8 cores | 16 GB | None | 40 GB free | Android Studio + Docker `api`/`postgres`/`redis`/`minio`/`worker-media` (FFmpeg) + Cloud TTS/ASR adapter testing |
| **Academic GPU / Colab / Local RTX** | 8 cores | 16–32 GB | 1× RTX 3060/4060/T4 (12–16 GB VRAM) | 100 GB SSD | Runs `faster-whisper large-v3 (int8/fp16)` + `IndicTrans2` + `Indic Parler-TTS` sequentially in solo worker |
| **Production Single AI Node** | 8–16 vCPU | 32–64 GB | 1× NVIDIA L4 / A10G (24 GB VRAM) | 200 GB NVMe | Warm-loaded AI models with solid throughput for concurrent Free/Premium queues |
