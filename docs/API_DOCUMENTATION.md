# LinguaVision AI — API Documentation

**Document Version:** 1.0.0  
**Last Updated:** 2026-12-23  
**Base URL:** `/api/v1`  
**Content Type:** `application/json; charset=utf-8` (direct binary uploads/downloads use presigned S3/Supabase PUT/GET URLs)  
**Interactive Docs (Dev/Staging):** `/docs` (Swagger UI), `/redoc`, `/openapi.json`

---

## 1. Conventions, Auth & Error Envelope

### 1.1 Authentication
- **Client Auth Provider:** Supabase Auth issues `access_token` (JWT) + `refresh_token`.
- **REST Authorization Header:** `Authorization: Bearer <access_token>` on all protected routes.
- **WebSocket Authorization:** Send `{ "type": "auth", "token": "<access_token>" }` as the **first JSON frame** after connect (do **not** pass JWT in URL query strings to prevent proxy log leakage).
- **Idempotency:** `POST /api/v1/jobs` supports `Idempotency-Key` header (or body field) to prevent duplicate job creation on mobile retries.

### 1.2 Pagination Format
List endpoints accept `?limit=20&cursor=<opaque_cursor>` (max `limit=100`):
```json
{
  "items": [],
  "next_cursor": "eyJjcmVhdGVkX2F0IjoiLi4uIn0=",
  "has_more": true
}
```

### 1.3 Standard Error Response Envelope
```json
{
  "error": {
    "code": "QUOTA_EXCEEDED",
    "message": "Monthly processing minutes limit reached for your current plan.",
    "details": {
      "metric": "processing_minutes",
      "limit": 30,
      "used": 29.5
    },
    "request_id": "req_01J..."
  }
}
```

### 1.4 Standard Error Codes
| HTTP | `error.code` | Meaning |
| :- | :--- | :--- |
| `400` | `VALIDATION_ERROR` | Invalid payload, bad resolution, zero features enabled, or illegal state |
| `401` | `UNAUTHORIZED` | Missing/expired/invalid JWT |
| `403` | `FORBIDDEN` | Resource belongs to another user or feature locked to Premium |
| `404` | `NOT_FOUND` | Resource does not exist (also returned when hiding cross-user IDs where appropriate) |
| `409` | `CONFLICT` | Idempotency mismatch or job already completed/cancelled |
| `413` | `FILE_TOO_LARGE` | File size exceeds `plan_configs.max_upload_size_mb` |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | Disallowed MIME type or failed magic-byte check |
| `422` | `URL_REJECTED` | SSRF-blocked IP, DRM stream, or unauthorized social platform URL |
| `429` | `RATE_LIMITED` / `QUOTA_EXCEEDED` | Sliding-window RPM limit or monthly subscription limit hit |
| `503` | `PROVIDER_NOT_CONFIGURED` | Requested AI engine / HF token / Cloud TTS API is missing or disabled |
| `500` | `INTERNAL_ERROR` | Unexpected server error (sanitized message; full trace in server logs) |

---

## 2. Endpoint Reference

### 2.1 Health & Configuration
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health/live` | Public | Process liveness check |
| `GET` | `/api/v1/health/ready` | Public | Verifies DB, Redis, Storage, FFmpeg availability |
| `GET` | `/api/v1/capabilities` | Bearer | Reports which optional AI providers are currently configured (`asr`, `align`, `mt`, `tts`, `diarization`, `separation`, `social_apis`) |

```json
// GET /api/v1/capabilities -> 200 OK
{
  "asr": { "configured": true, "provider": "faster_whisper", "model": "large-v3" },
  "alignment": { "configured": false, "reason": "No alignment checkpoint verified for default env" },
  "translation": { "configured": true, "provider": "indictrans2" },
  "tts": { "configured": true, "provider": "indic_parler_tts" },
  "diarization": { "configured": false, "reason": "HF_TOKEN not set" },
  "separation": { "configured": false, "reason": "SEPARATION_ENABLED is false" },
  "social_official_apis": { "youtube": false, "instagram": false, "facebook": false, "direct_authorized": true }
}
```

### 2.2 Auth Session, Users & Profile
*(Signup, login, OAuth, password reset run against Supabase Auth directly; FastAPI mirrors/manages profile data.)*

| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/profile` | Bearer | Fetch current user's profile + active subscription + usage snapshot |
| `PATCH` | `/api/v1/profile` | Bearer | Update `full_name`, `preferred_ui_lang`, `preferred_target_lang`, `onboarding_done` |
| `DELETE` | `/api/v1/profile` | Bearer | Mark account for deletion & trigger storage cleanup job |

### 2.3 Subscriptions, Plans & Usage
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/plans` | Bearer | List active `plan_configs` (`free`, `premium`) — **no hardcoded client limits** |
| `GET` | `/api/v1/subscriptions/me` | Bearer | Active subscription + current billing period |
| `GET` | `/api/v1/usage/summary` | Bearer | Current period consumption vs limits (`jobs`, `processing_minutes`, `storage_bytes`) |

```json
// GET /api/v1/usage/summary -> 200 OK
{
  "plan_code": "free",
  "period_start": "2026-12-01T00:00:00Z",
  "period_end": "2026-12-31T23:59:59Z",
  "jobs": { "used": 2, "limit": 10 },
  "processing_minutes": { "used": 4.5, "limit": 30.0 },
  "max_upload_size_mb": 200,
  "allowed_resolutions": ["360p", "480p", "720p"],
  "allowed_audio_formats": ["mp3", "m4a"],
  "queue_priority": "standard"
}
```

### 2.4 Languages Catalog
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/languages` | Bearer | Enabled languages filtered optionally by `?capability=asr\|mt\|tts` |

```json
// GET /api/v1/languages -> 200 OK
{
  "items": [
    {
      "code": "hi",
      "bcp47_code": "hi-IN",
      "name_english": "Hindi",
      "name_native": "हिन्दी",
      "script": "Deva",
      "is_indic": true,
      "asr_supported": true,
      "mt_supported": true,
      "tts_supported": true,
      "font_family": "Noto Sans Devanagari",
      "is_premium_only": false
    },
    {
      "code": "kn",
      "bcp47_code": "kn-IN",
      "name_english": "Kannada",
      "name_native": "ಕನ್ನಡ",
      "script": "Knda",
      "is_indic": true,
      "asr_supported": true,
      "mt_supported": true,
      "tts_supported": true,
      "font_family": "Noto Sans Kannada",
      "is_premium_only": false
    }
  ]
}
```

### 2.5 Projects
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/projects` | Bearer | Paginated projects list (`?search=&archived=false`) |
| `POST` | `/api/v1/projects` | Bearer | Create project (`title`, optional `description`) |
| `GET` | `/api/v1/projects/{project_id}` | Bearer | Project details with linked uploads & jobs summary |
| `PATCH` | `/api/v1/projects/{project_id}` | Bearer | Rename / update description / archive |
| `DELETE` | `/api/v1/projects/{project_id}` | Bearer | Delete project (and optionally orphan/delete artifacts) |

### 2.6 Video Uploads (Direct-to-Storage)
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/uploads/init` | Bearer | Validate MIME/size/quota & return 15-min presigned PUT URL |
| `POST` | `/api/v1/uploads/{upload_id}/complete` | Bearer | Verify object exists + leading magic bytes, enqueue FFprobe metadata probe |
| `POST` | `/api/v1/uploads/from-url` | Bearer | Submit authorized direct video URL for SSRF-checked ingest into `uploaded_videos` |
| `GET` | `/api/v1/uploads/{upload_id}` | Bearer | Upload status + FFprobe metadata + detected language |
| `POST` | `/api/v1/uploads/from-url` | Bearer | Ingest direct authorized video URL (SSRF + redirect + MIME/size checks; async `downloads` worker) |
| `DELETE` | `/api/v1/uploads/{upload_id}` | Bearer | Delete upload & owner-validated private storage object (`409` while `probing`) |

```json
// POST /api/v1/uploads/init -> Request
{
  "project_id": "2c8d...",
  "original_filename": "hindi_lecture.mp4",
  "mime_type": "video/mp4",
  "file_size_bytes": 48234496
}

// Response -> 201 Created
{
  "upload_id": "a7f2...",
  "storage_key": "uploads/{user_id}/a7f2.../source.mp4",
  "put_url": "https://storage.example.com/presigned-put...",
  "required_headers": { "Content-Type": "video/mp4" },
  "expires_at": "2026-12-23T11:15:00Z"
}
```

### 2.7 Combined Video Jobs (Core 4 Features)
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/jobs/estimate` | Bearer | Dry-run preview: returns exact stages that will execute, `is_upscale` warning, copy vs re-encode flags, and quota impact |
| `POST` | `/api/v1/jobs` | Bearer | Validate, reserve quota, enqueue conditional DAG job (`202 Accepted`) |
| `GET` | `/api/v1/jobs` | Bearer | Paginated job history (`?status=&project_id=&search=`) |
| `GET` | `/api/v1/jobs/{job_id}` | Bearer | Full job state, stage progress, `translation_jobs` diagnostics, signed output URLs |
| `POST` | `/api/v1/jobs/{job_id}/cancel` | Bearer | Request cooperative cancellation & terminate running subprocess |
| `POST` | `/api/v1/jobs/{job_id}/retry` | Bearer | Row-locked retry of eligible `failed`/`cancelled` job (max `3` retries; checks AI provider config) |
| `DELETE` | `/api/v1/jobs/{job_id}` | Bearer | Delete terminal job record (`completed`/`failed`/`cancelled`) & owner-validated output objects |

```json
// POST /api/v1/jobs -> Request (all 4 features optional; at least 1 required!)
{
  "project_id": "2c8d...",
  "uploaded_video_id": "a7f2...",
  "enable_voice_translation": true,
  "target_voice_lang": "kn",
  "enable_subtitles": true,
  "target_subtitle_lang": "kn",
  "subtitle_mode": "both",
  "subtitle_formats": ["srt", "vtt"],
  "subtitle_style": {
    "font_family": "Noto Sans Kannada",
    "font_size": 24,
    "text_color": "#FFFFFF",
    "outline_color": "#000000",
    "outline_width": 2,
    "bg_opacity": 0.45,
    "position": "bottom",
    "margin_v": 40
  },
  "enable_quality_conversion": true,
  "target_quality": "720p",
  "enable_device_optimization": true,
  "device_preset": "mobile",
  "fit_mode": "fit",
  "pipeline_options": {
    "source_lang_override": null,
    "preserve_background_audio": false,
    "enable_diarization": false,
    "voice_style": "default_neutral"
  }
}

// Response -> 202 Accepted
{
  "job_id": "j91b...",
  "status": "queued",
  "queue_name": "ai_gpu",
  "is_upscale": false,
  "upscale_warning": null,
  "planned_stages": [
    "probing", "extracting_audio", "transcribing", "preprocessing_nlp",
    "translating", "synthesizing_tts", "syncing_audio", "generating_subtitles",
    "rendering", "uploading_output"
  ],
  "video_stream_action": "reencode",
  "audio_stream_action": "replace_translated",
  "ws_path": "/api/v1/ws/jobs/j91b...",
  "created_at": "2026-12-23T11:00:00Z"
}
```

### 2.8 Generated Videos & Subtitles (Signed Downloads)
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/outputs/videos` | Bearer | List user's generated videos with expiring preview/download signed URLs |
| `GET` | `/api/v1/outputs/videos/{id}/signed-url` | Bearer | Issue fresh 60-min signed GET URL (`?disposition=inline\|attachment`) |
| `GET` | `/api/v1/outputs/subtitles/{id}/signed-url` | Bearer | Issue fresh signed GET URL for `SRT` or `VTT` export |
| `GET` | `/api/v1/jobs/{job_id}/subtitles` | Bearer | List subtitle files linked to a job (optional `?lang_code=&format=`) |

### 2.9 Audio Extraction Module
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/audio-exports` | Bearer | Create audio export job (`uploaded_video_id`, `track_type`: `original\|translated\|separated_vocals`, optional `target_lang_code`, `format`: `mp3\|wav\|m4a\|aac`) |
| `GET` | `/api/v1/audio-exports` | Bearer | List audio exports |
| `GET` | `/api/v1/audio-exports/{export_id}` | Bearer | Export status + signed GET URL when `completed` |
| `DELETE` | `/api/v1/audio-exports/{export_id}` | Bearer | Delete export metadata & storage object |

### 2.10 Social Media Video Downloader (Authorized Sources Only)
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/downloads/inspect` | Bearer | Validate URL (SSRF + platform authorization check) and return permitted available formats |
| `POST` | `/api/v1/downloads` | Bearer | Enqueue download on `downloads` Celery queue for chosen `format_id` |
| `GET` | `/api/v1/downloads` | Bearer | List download jobs |
| `GET` | `/api/v1/downloads/{download_id}` | Bearer | Status, progress, signed download URL |
| `POST` | `/api/v1/downloads/{download_id}/promote-to-upload` | Bearer | Link completed authorized download into `uploaded_videos` for translation workflow |
| `DELETE` | `/api/v1/downloads/{download_id}` | Bearer | Cancel/delete download job |

```json
// POST /api/v1/downloads/inspect -> 200 OK (Authorized direct URL example)
{
  "download_job_id": "d41e...",
  "platform": "direct_authorized",
  "authorization_mode": "direct_permitted",
  "title": "sample_creative_commons.mp4",
  "formats": [
    { "format_id": "direct_source", "quality": "720p", "container": "mp4", "file_size_bytes": 12450120 }
  ]
}
```
*Rejection example (`422 URL_REJECTED`):* Protected/DRM or non-permitted YouTube/Instagram/Facebook URLs return explicit guidance stating that only official API / creator-authorized / permitted downloads are supported.

---

## 3. WebSocket Progress Protocol

**Endpoint:** `WS /api/v1/ws/jobs/{job_id}` (and `WS /api/v1/ws/downloads/{download_id}`)

### Client → Server Frames
```json
{ "type": "auth", "token": "<supabase_jwt>" }
{ "type": "ping" }
```

### Server → Client Frames
All server frames also include canonical `state`: `queued | uploading | processing | completed | failed | cancelled` alongside granular `status` (zero artificial progress percentages).

```json
// 1. Initial snapshot immediately after auth
{
  "type": "snapshot",
  "job_id": "j91b...",
  "status": "transcribing",
  "progress_percent": 28.5,
  "stage_message": "Transcribing audio (chunk 3/10)",
  "updated_at": "2026-12-23T11:01:12Z"
}

// 2. Live throttled updates (<= 2 Hz)
{
  "type": "progress",
  "job_id": "j91b...",
  "status": "rendering",
  "progress_percent": 74.2,
  "stage_message": "Encoding video & burning Kannada subtitles",
  "eta_seconds": 18,
  "updated_at": "2026-12-23T11:02:05Z"
}

// 3. Terminal frames
{
  "type": "completed",
  "job_id": "j91b...",
  "status": "completed",
  "progress_percent": 100.0,
  "generated_video_id": "gv88...",
  "subtitle_ids": ["sb01...", "sb02..."],
  "warnings": []
}

{
  "type": "failed",
  "job_id": "j91b...",
  "status": "failed",
  "error_code": "PROVIDER_NOT_CONFIGURED",
  "error_message": "Indic Parler-TTS worker is not configured in this environment."
}
```
*Auth Failure Close Code:* `4401` (Unauthorized) or `4403` (Forbidden — not job owner). Server disconnects if auth frame isn't sent within **5 seconds**.

---

## 4. Rate Limits (Configurable via Env / Redis)
- Global authenticated default: `120 req/min` per user
- `POST /api/v1/uploads/init`: `20 req/min` per user
- `POST /api/v1/jobs`: `10 req/min` per user (plus active concurrent job cap per plan)
- `POST /api/v1/downloads/inspect`: `15 req/min` per user
- Response headers: `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `Retry-After` on `429`.
