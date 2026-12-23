# LinguaVision AI — Product Requirements Document (PRD)

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Project Name:** LinguaVision AI  
**Platform:** Native Android Mobile Application (**Kotlin**) + Modular Python AI/Media Backend  
**Status:** Baseline Specification (Phase 0 — Pre-Implementation)

---

## 1. Product Vision & Executive Summary

**LinguaVision AI** is an AI-powered multilingual video translation, dubbing, subtitle generation, video conversion, and media extraction Android application built natively in **Kotlin** with Jetpack Compose and backed by a scalable Python/FastAPI AI processing backend.

Users frequently encounter valuable educational, news, technical, and entertainment videos in languages they do not understand—for example, a **Hindi video** that a user wants to watch in **Kannada**. LinguaVision AI eliminates language barriers by combining Automatic Speech Recognition (ASR), NLP preprocessing, Machine Translation (MT), Text-to-Speech (TTS), audio synchronization, subtitle generation, and conditional FFmpeg video processing inside a single guided workflow.

### Core Product Principles
1. **Modular & Optional Processing:** All four core features—AI voice translation, video quality conversion, device optimization, and subtitle generation/translation—are **independent and optional**. Users are never forced to run steps they do not select; unselected properties preserve the original video/audio streams.
2. **Honesty Over Illusion:** No fake AI outputs, no simulated progress bars, no claims that ordinary upscaling creates genuine new image detail, and explicit error reporting when an AI model or external API is unconfigured.
3. **Legal & Authorized Media Only:** The Social Media Video Downloader operates exclusively via official APIs, creator-authorized media, and permitted direct URLs. It never bypasses DRM, paywalls, authentication walls, or platform Terms of Service.
4. **Mobile-First Performance:** Heavy AI inference and transcoding run asynchronously on backend workers—not on the user's phone—so the Android Kotlin app stays responsive, battery-friendly, and free of embedded secrets.
5. **Commercial-Ready Architecture:** Every default AI model is audited for licensing, commercial-use rights, Indic/Kannada accuracy, and hardware footprint.

---

## 2. Problem Statement & Goals

### 2.1 Problem Statement
- Millions of viewers consume regional and global videos (e.g., Hindi, English, Tamil, Telugu, Malayalam) without understanding the spoken language.
- Existing consumer tools either force full cloud dubbing with rigid pipelines, lack strong **Indian regional language quality (such as Kannada)**, omit independent subtitle styling, or require juggling separate desktop tools for conversion, device resizing, and audio extraction.

### 2.2 Product Goals
| Goal ID | Goal | Measurable Success Indicator (v1 Target) |
| :--- | :--- | :--- |
| G-01 | Deliver high-accuracy multilingual video translation & dubbing (focusing first on English + major Indic languages incl. Hindi ↔ Kannada) | End-to-end job completes without errors on reference 1–5 min test videos; sync drift ≤ ±250 ms median per segment |
| G-02 | Keep all four processing features independently toggleable | Skipping video conversion/device opt/burn-in produces stream-copied output (`-c:v copy` / `-c:a copy`) |
| G-03 | Provide rich, independent subtitle generation & styling (`SRT`, `VTT`, soft mux, hardcoded burn-in) | Indic Unicode ligatures (e.g., Kannada ottaksharas) render cleanly with zero missing-glyph boxes |
| G-04 | Deliver a smooth, premium native Android Kotlin UX across 21 screens | Cold start ≤ 2.5s on mid-range device; zero ANRs; live WebSocket stage updates with polling fallback |
| G-05 | Enforce subscription entitlements, ownership, and upload security server-side | 0 cross-user access leaks in automated tests; 100% configurable Free/Premium limits via DB |

### 2.3 Non-Goals (Out of Scope for v1)
- AI Cartoon Video Conversion (*Coming Soon* placeholder only).
- 360° VR Video Creation (*Coming Soon* placeholder only).
- Advanced AI Video Enhancement / Super-Resolution (*Coming Soon* placeholder only).
- Bypassing YouTube/Instagram/Facebook DRM, private-video authentication, or anti-download restrictions.
- Real-time live-stream simultaneous dubbing.
- On-device LLM / Whisper-large / XTTS inference inside the Android APK.
- Hardcoded pricing or promises of "unlimited" processing.
- Live payment gateway charging in Phase 1–3 (schema ready for Google Play Billing later; admin-configurable tiers in v1).

---

## 3. Target Users & Personas

| Persona | Background | Primary Needs | Key Journey |
| :--- | :--- | :--- | :--- |
| **Regional Student (Primary)** | Native Kannada speaker in India watching Hindi/English lectures on Android | Translate spoken Hindi to Kannada or add crisp Kannada subtitles; save audio for commute | Upload video → Auto-detect `hi` → Subtitles `kn` + Optional dubbing `kn` → Mobile `720p` → Download |
| **Independent Content Creator** | Small creator repurposing their own videos into multiple regional languages | Dub + generate styled `SRT`/`VTT`, resize `16:9` → `9:16` Mobile, extract clean voice track | Upload owned video → Voice `ta`/`kn`/`en` → Hardcoded subtitles → Device `Mobile` → Export |
| **Everyday Viewer** | Non-technical mobile user on variable cellular connections | Simple workflow, transparent real progress, downloadable offline MP4/MP3 | Select permitted URL/file → Keep original video quality → Generate subtitles only → Preview & save |
| **Admin / Operator** | Project maintainer / platform operator | Adjust Free vs Premium limits, monitor failed jobs, toggle AI providers safely | Edit `plan_configs` & backend provider env flags without rebuilding the Android APK |

---

## 4. Subscription Model & Entitlements (Free vs. Premium)

> **Rule:** Limits are **100% configurable in the backend database (`plan_configs`)**. No pricing is invented here, and no tier promises unlimited processing.

| Entitlement Dimension | Free Tier (Configurable Baseline) | Premium Tier (Configurable Baseline) |
| :--- | :--- | :--- |
| Processing quota / billing cycle | Limited minutes & monthly job count | Higher configurable minutes & monthly job count |
| Max upload file size | Standard cap (e.g., configurable MB) | Expanded cap (configurable MB/GB) |
| Max video duration per job | Standard cap | Expanded cap |
| Voice translation languages | Core starter language set | Expanded language set |
| Output video quality | Standard options (`360p`, `480p`, `720p`) | Full range (`360p`, `480p`, `720p`, `1080p`, `1440p`, `2160p`) |
| Device optimization | Standard presets (Mobile, Desktop) | All presets (Mobile, Tablet, Laptop, Desktop, Custom `W×H`) |
| Subtitle features | Basic auto-subtitles, `SRT` export, default font | Translation, `SRT`/`VTT`, custom font/size/color/position, soft & hardcoded |
| Optional AI add-ons | Standard ASR + MT + TTS | Optional speaker diarization & audio vocal separation (when enabled) |
| Audio extraction formats | `MP3`, `M4A` (original audio) | `MP3`, `WAV`, `M4A`, `AAC` + translated & separated vocals |
| Processing queue priority | `standard` (`ai_gpu` / `media_cpu`) | `priority` Celery queue |
| Watermark / branding policy | Configurable backend flag | Configurable backend flag |
| Future modules | Displayed as *Coming Soon* | Displayed as *Coming Soon* (early access marker when built) |

---

## 5. Detailed Functional Requirements

### 5.1 Feature 1 — AI Language Translation (Voice Dubbing)
| Req ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| FR-TR-01 | Upload video from Android local storage (`ActivityResultContracts.OpenDocument` / Photo Picker) | Must | Accepts permitted MIME types (`video/mp4`, `video/webm`, `video/quicktime`, `video/x-matroska`); validates extension, size, and server magic bytes |
| FR-TR-02 | Accept supported and authorized video URL | Must | Validates HTTP/HTTPS URL, SSRF checks, content type, and authorization before ingest |
| FR-TR-03 | Automatically detect original spoken language | Must | Returns ISO 639-1 code + confidence score from ASR probe/transcription; user can manually override if low confidence |
| FR-TR-04 | Select preferred target translated speech language | Must | Populated dynamically from `GET /api/v1/languages` filtered by `tts_supported` and user entitlement |
| FR-TR-05 | Generate translated dubbed voice | Must | Executes full pipeline: Audio Extract → ASR → Align (optional) → NLP Preprocess → MT → TTS → Time-Sync → Mix → Mux |
| FR-TR-06 | Retain original voice when translation is disabled | Must | When `enable_voice_translation = false`, audio stream is preserved untouched (`-c:a copy`) |
| FR-TR-07 | Optional background audio preservation (ducking / Demucs vocal separation) | Should | When enabled and configured, separates vocals/accompaniment so background music/SFX are mixed beneath dubbed speech |
| FR-TR-08 | Optional speaker diarization | Could | When `enable_diarization = true` and `HF_TOKEN` is configured, tags speaker turns; otherwise returns clear unconfigured warning |
| FR-TR-09 | Preview & download final translated video | Must | Streams via signed GET URL in Media3 ExoPlayer; downloads locally via WorkManager with notification |

### 5.2 Feature 2 — Video Quality Conversion
| Req ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| FR-QV-01 | Offer target quality options: `360p`, `480p`, `720p`, `1080p`, `1440p`, `2160p` (plus `Original / Keep`) | Must | Options gated dynamically by `plan_configs.allowed_resolutions` |
| FR-QV-02 | Extract accurate source metadata via FFprobe | Must | Returns width, height, FPS, bitrate, video/audio codecs, duration, rotation, and file size |
| FR-QV-03 | Transcode via FFmpeg only when user selects a target quality | Must | Unselected option skips transcode (`-c:v copy` if no device opt or burn-in) |
| FR-QV-04 | Transparent upscaling disclaimer | Must | Whenever target height > source height, UI shows explicit notice: *"Upscaling enlarges pixel dimensions and does not create genuine new image detail."* |
| FR-QV-05 | Preserve aspect ratio & avoid distortion during quality scaling | Must | Uses even-dimension rounding (`-2`) so H.264/HEVC encoding never fails |

### 5.3 Feature 3 — Device Optimization
| Req ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| FR-DO-01 | Provide presets: `Original`, `Mobile` (9:16), `Tablet` (4:3 / 16:10), `Laptop` (16:10 / 16:9), `Desktop` (16:9), `Custom` (`W×H`) | Must | Each preset displays exact target dimensions and aspect ratio |
| FR-DO-02 | Support Fit (letterbox/pillarbox pad) and Crop (center fill) modes | Must | Generates verified FFmpeg `scale` + `pad` or `crop` + `setsar=1` filtergraph |
| FR-DO-03 | Validate custom width/height | Must | Enforces positive even integers within backend bounds (e.g., `240` to `3840` px) |
| FR-DO-04 | Compose cleanly with Quality Conversion | Must | Single FFmpeg video filter pass (never double-transcoding) |

### 5.4 Feature 4 — Subtitle Generation & Translation
| Req ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| FR-SB-01 | Automatic subtitle generation from video audio | Must | Works with **voice translation disabled** (independent feature) |
| FR-SB-02 | Reuse ASR output when combined with voice translation | Must | Single job runs Whisper ASR **once** even if both dubbing and subtitles are enabled |
| FR-SB-03 | Original language detection + independent subtitle target language selection | Must | Subtitle language can differ from translated voice language (e.g., English audio, Hindi voice, Kannada subtitles) |
| FR-SB-04 | Accurate timestamp synchronization & readable line wrapping | Must | Uses WhisperX word alignment when configured (else Whisper segments); max chars/line & duration bounds enforced |
| FR-SB-05 | Subtitle styling customization | Must | Font family (incl. Noto Sans Kannada/Devanagari/Latin), font size, text color, outline/shadow, background box opacity, position (`bottom`, `center`, `top` + vertical margin) |
| FR-SB-06 | Export standalone `SRT` and `VTT` files | Must | Stored in object storage with signed download URLs; valid UTF-8 without BOM |
| FR-SB-07 | Soft subtitles (muxed track) | Must | Embeds `mov_text` (MP4) or `webvtt`/`srt` (MKV/WebM) selectable in ExoPlayer without video re-encode |
| FR-SB-08 | Hardcoded (burned-in) subtitles | Must | Converts styled captions to ASS via `pysubs2` and renders using FFmpeg `libass` + HarfBuzz + Noto Indic fonts |

### 5.5 Combined 10-Step Video Generation Workflow
| Step | User / System Action | Optional? |
| :--- | :--- | :--- |
| 1 | Upload local video or provide supported authorized URL | Required input |
| 2 | Backend runs FFprobe + displays detected metadata & spoken language (auto or manual override) | Automatic (override optional) |
| 3 | Enable/disable voice translation and pick target speech language | **Optional** |
| 4 | Enable/disable subtitles and pick subtitle language | **Optional** |
| 5 | Select video quality (`Original`, `360p`–`2160p`) | **Optional** |
| 6 | Select device optimization preset (`Original`, Mobile, Tablet, Laptop, Desktop, Custom) & fit/crop | **Optional** |
| 7 | Configure subtitle mode (`soft`/`hardcoded`), export (`SRT`/`VTT`), font, size, color, position | **Optional** (only if Step 4 enabled) |
| 8 | Review summary (exact pipeline stages & estimated quota impact) and submit job | Required confirmation |
| 9 | View real-time stage progress via WebSocket (with REST polling fallback); cancel allowed | Automatic |
| 10 | Preview final video & subtitle tracks in Media3 ExoPlayer and download MP4 / SRT / VTT | Required output |

> **Zero-Selection Guard:** If the user submits a job with **no** transformations selected (no dubbing, no subtitles, no quality change, no device opt), the UI politely prompts them to enable at least one processing option rather than wasting queue resources.

### 5.6 Additional Feature — Social Media Video Downloader (Separate Module)
| Req ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| FR-SM-01 | Platform selector: YouTube, Instagram, Facebook, Permitted / Direct URL | Must | Distinct UI cards clearly explaining authorized-media-only rules |
| FR-SM-02 | URL validation & platform compliance check | Must | Blocks malformed URLs, private IPs (SSRF), DRM/protected links, and unauthorized sources with clear reason |
| FR-SM-03 | Retrieve available authorized formats | Must | Uses official APIs / creator OAuth tokens (where configured) or HTTP HEAD/range inspection for direct permitted media URLs |
| FR-SM-04 | Select quality & download | Must | Runs asynchronously on `downloads` Celery queue; saves to object storage + Android local downloads |
| FR-SM-05 | Optional handoff to Translation Workflow | Should | Downloaded authorized asset can be sent straight into Step 2 (`uploaded_videos`) |

### 5.7 Additional Feature — Audio Extraction
| Req ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| FR-AE-01 | Upload or pick existing authorized project video | Must | Reuses uploaded media asset |
| FR-AE-02 | Extract original audio track | Must | Uses FFmpeg stream extract/transcode |
| FR-AE-03 | Optionally translate speech before export | Should | Reuses ASR → MT → TTS pipeline |
| FR-AE-04 | Track selection: `Original`, `Translated Voice`, `Separated Voice` (Demucs) | Must / Should | `Separated Voice` gated on Demucs availability & entitlement; clear error if unconfigured |
| FR-AE-05 | Format selection: `MP3`, `WAV`, `M4A`, `AAC` | Must | Validated codec flags & entitlement check |
| FR-AE-06 | Preview & download audio | Must | ExoPlayer audio playback + WorkManager download |

### 5.8 Future Premium Features (*Coming Soon* Pages Only)
1. **AI Cartoon Video Conversion** — Info card, visual preview description, *Coming Soon* badge, optional "Notify Me" toggle (local pref / future waitlist). No backend job execution in v1.
2. **360-Degree VR Video Creation** — Info card, *Coming Soon* badge. No implementation in v1.
3. **Advanced AI Video Enhancement** — Info card explaining difference from standard scaling, *Coming Soon* badge. No implementation in v1.

---

## 6. Screen Inventory (All 21 Required Android Screens)

| # | Screen Name | Purpose |
| :- | :--- | :--- |
| 1 | **Splash** | Brand animation, session token check, version/config fetch |
| 2 | **Onboarding** | 3–4 slide walkthrough of core capabilities & authorized-media notice |
| 3 | **Login** | Email/password & OAuth (Supabase Auth) sign-in |
| 4 | **Signup** | Account registration, email verification prompt, Terms/Privacy consent |
| 5 | **Home Dashboard** | Quick actions (New Translation, Audio Extract, Social Downloader), active jobs, recent projects, quota ring, Coming Soon teaser strip |
| 6 | **Video Upload** | Local video picker, selected file preview/metadata, size/type validation, upload progress |
| 7 | **URL Input** | Authorized video URL paste, validation status, platform compliance notice |
| 8 | **Language Selection** | Searchable source (with Auto-Detect) & target language list with Indic scripts & capability badges (ASR/MT/TTS) |
| 9 | **Translation Settings** | Toggle voice dubbing on/off, target language, speaker/voice choice, background ducking/separation, diarization toggle |
| 10 | **Video Quality Selection** | `Original`, `360p`–`2160p` cards, Premium lock badges, upscaling disclaimer banner |
| 11 | **Device Optimization** | `Original`, `Mobile`, `Tablet`, `Laptop`, `Desktop`, `Custom` `W×H`, Fit vs Crop live aspect-ratio preview |
| 12 | **Subtitle Customization** | Toggle subtitles independent of voice, language picker, mode (soft/hardcoded), export (`SRT`/`VTT`), font/size/color/position live canvas preview |
| 13 | **Processing Status** | Real-time step checklist, truthful progress %, stage timing, cancel action, explicit failure diagnostics & retry |
| 14 | **Video Preview** | Media3 ExoPlayer with play/pause/seek, audio track switcher, subtitle toggle, job summary, share & download triggers |
| 15 | **Downloads** | Completed MP4/audio/SRT/VTT downloads cached in Room, offline status, open/share/delete |
| 16 | **Project History** | Searchable/filterable list of all projects & jobs (`All`, `Completed`, `Processing`, `Failed`) |
| 17 | **Audio Extraction** | Video selector, track mode (`Original`/`Translated`/`Separated`), format (`MP3`/`WAV`/`M4A`/`AAC`), export trigger & player |
| 18 | **Social Media Downloader** | Platform tabs (YouTube, Instagram, Facebook, Direct URL), URL validator, authorized formats list, download button |
| 19 | **Premium Subscription** | Free vs Premium feature comparison hydrated from backend `plan_configs`, current quota usage, upgrade CTA placeholder (no fake billing) |
| 20 | **User Profile** | Avatar, name, email, active plan badge, usage summary, default app language/theme settings, privacy/terms, logout & delete account |
| 21 | **Coming Soon Feature Pages** | Dedicated detail view for AI Cartoon, 360° VR, and Advanced AI Video Enhancement |

---

## 7. UI/UX Design Requirements Summary

- **Color Palette (Dark Navy + Purple/Cyan Accent):**
  - Background Primary: `#070B16` (Deep Navy)
  - Surface / Card: `#11182C` / `#17203A` (Elevated Navy)
  - Primary Accent Gradient: Purple `#7C3AED` → Cyan `#06B6D4`
  - Secondary Accent: Cyan `#22D3EE`
  - Success: `#10B981` · Warning: `#F59E0B` · Error: `#EF4444`
  - Text Primary: `#F8FAFC` · Text Secondary: `#94A3B8` · Divider: `#1E293B`
- **Typography:** Material 3 scale with `Inter` (or `Plus Jakarta Sans`) for Latin + bundled/system `Noto Sans Kannada`, `Noto Sans Devanagari`, `Noto Sans Tamil`, `Noto Sans Telugu` fallbacks for zero broken glyphs.
- **Components:** Rounded Material 3 cards (`16dp`–`24dp`), subtle gradient borders on active selections, pill status chips, skeleton shimmer only while fetching API data (never fake processing progress), haptic feedback on selection confirm.
- **Accessibility:** WCAG AA contrast (≥ 4.5:1 for body text), minimum `48dp` touch targets, TalkBack content descriptions, dynamic font-scaling resilience.
- **Responsiveness:** Adaptive layout support via Compose `WindowSizeClass` (Compact phones, Medium foldables/tablets).

---

## 8. Non-Functional Requirements (NFRs)

| Category | Requirement |
| :--- | :--- |
| **Performance** | API P95 latency ≤ 300 ms for non-upload metadata/CRUD requests; job enqueue ≤ 500 ms; ExoPlayer first-frame playback ≤ 3s over broadband |
| **Reliability** | At-least-once Celery task safety via idempotency keys & atomic job state transitions; transient retry with exponential backoff; zero lost uploads via presigned PUT + `complete` check |
| **Scalability** | Stateless FastAPI pods behind reverse proxy; independently scalable `media_cpu` and `ai_gpu` worker pools; direct-to-object-storage transfers bypass API memory |
| **Security** | JWT auth via Supabase JWKS, PostgreSQL RLS, per-resource ownership checks, magic-byte validation, SSRF defense, rate limiting, zero secrets in APK |
| **Privacy & Retention** | Temporary intermediate audio/video chunks auto-cleaned after job completion; configurable TTL retention for uploads/outputs; user account & media deletion endpoint |
| **Observability** | Structured JSON logs with `request_id` and `job_id`, Prometheus-ready metrics endpoint, health/readiness probes covering DB, Redis, Storage, and FFmpeg |
| **Maintainability** | Strict Clean Architecture in Kotlin & modular service routers in FastAPI; pluggable AI provider interfaces; automated unit/integration test suites |

---

## 9. Assumptions, Dependencies & Risks

| Risk | Likelihood | Impact | Mitigation |
| :--- | :--- | :--- | :--- |
| Non-commercial AI model license conflict (`NLLB-200`, `SeamlessM4T`, `XTTS-v2`) | High | High | Default to commercial-safe stack (`faster-whisper` MIT, `IndicTrans2` MIT, `Indic Parler-TTS` Apache 2.0) + Cloud TTS adapter |
| Kannada TTS quality / latency on CPU | Medium | High | Use GPU workers for `Indic Parler-TTS` or optional Cloud TTS adapter (Azure/Google/Sarvam/Bhashini) |
| Kannada subtitle glyph corruption in burned-in video | High | Medium | Bundle `Noto Sans Kannada` + HarfBuzz-enabled `libass` inside `Dockerfile.worker-media` and verify via automated visual snapshot test |
| Dubbed speech longer than original segment timing | High | Medium | Concise MT post-processing + pitch-preserving `atempo` clamping (e.g., `0.85x–1.30x`) + inter-segment silence redistribution |
| Platform ToS rejection for social URLs | High | Low | Explicitly educate users on authorized media only; reject unsupported links cleanly without circumvention |
| Mobile network drops during long upload/progress watch | High | Medium | `WorkManager` upload constraints/retries + WebSocket auto-reconnect + REST polling fallback |

---

## 10. Key Open Configuration Flags (Operator-Controlled)
- `APP_ENV` (`development` | `staging` | `production`)
- `STORAGE_BACKEND` (`supabase` | `s3`)
- `ASR_PROVIDER`, `ALIGN_PROVIDER`, `TRANSLATION_PROVIDER`, `TTS_PROVIDER`, `DIARIZATION_PROVIDER`, `SEPARATION_PROVIDER`
- `MAX_UPLOAD_MB_FREE` / `MAX_UPLOAD_MB_PREMIUM` (stored in `plan_configs`)
- `ALLOW_NON_COMMERCIAL_MODELS` (default `false` in staging/production)
- `ENABLE_YOUTUBE_OFFICIAL_API` / `ENABLE_DIRECT_AUTHORIZED_URL_DOWNLOAD`
