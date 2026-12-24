import os
import subprocess
import tempfile
from datetime import UTC, datetime, timedelta
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import select

from app.core.config import get_settings
from app.core.exceptions import ProviderNotConfiguredError
from app.core.storage import delete_object, download_file_to_path, upload_file_from_path
from app.db.models import (
    AudioExport,
    GeneratedVideo,
    Subtitle,
    TranslationJob,
    UploadedVideo,
    UsageRecord,
    VideoJob,
)
from app.db.session import SyncSessionLocal
from app.modules.ai_providers.interfaces import (
    get_asr_provider,
    get_translation_provider,
    get_tts_provider,
)
from app.modules.ai_providers.pipeline import PipelineJobConfig, run_conditional_ai_pipeline
from app.modules.media_engine.ffmpeg_builder import (
    build_audio_extract_command,
    parse_ffmpeg_progress_line,
)
from app.modules.media_engine.ffprobe import probe_media_file
from app.modules.subtitles.generator import SubtitleStyle
from app.workers.celery_app import celery_app
from app.workers.events import ThrottledJobEventPublisher


@celery_app.task(name="app.workers.tasks.probe_video_task", bind=True)
def probe_video_task(self, upload_id: str, user_id: str) -> dict:
    with SyncSessionLocal() as db:
        row = db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == UUID(upload_id), UploadedVideo.user_id == UUID(user_id)
            )
        ).scalar_one_or_none()
        if row is None:
            return {"status": "missing"}

        with tempfile.TemporaryDirectory(prefix="lv_probe_") as tmpdir:
            local_in = os.path.join(tmpdir, "source")
            try:
                download_file_to_path(row.storage_key, local_in)
                info = probe_media_file(local_in)
                row.duration_sec = Decimal(str(info.duration_sec))
                row.width = info.width
                row.height = info.height
                row.fps = Decimal(str(info.fps)) if info.fps is not None else None
                row.video_codec = info.video_codec
                row.audio_codec = info.audio_codec
                row.has_audio = info.has_audio
                row.rotation_deg = info.rotation_deg
                row.bitrate_bps = info.bitrate_bps
                row.metadata_json = info.raw_json
                row.upload_status = "ready"
                db.commit()
                return {"status": "ready", "width": info.width, "height": info.height}
            except Exception as exc:
                row.upload_status = "failed"
                row.error_message = f"FFprobe failed: {exc}"
                db.commit()
                raise


@celery_app.task(name="app.workers.tasks.run_video_job_task", bind=True)
def run_video_job_task(self, job_id: str, user_id: str) -> dict:
    publisher = ThrottledJobEventPublisher(job_id)
    with SyncSessionLocal() as db:
        job = db.execute(
            select(VideoJob).where(VideoJob.id == UUID(job_id), VideoJob.user_id == UUID(user_id))
        ).scalar_one_or_none()
        if job is None:
            return {"status": "missing"}
        if job.cancel_requested:
            job.status = "cancelled"
            job.completed_at = datetime.now(UTC)
            db.commit()
            publisher.publish("cancelled", {"job_id": job_id, "status": "cancelled"}, force=True)
            return {"status": "cancelled"}

        video = db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == job.uploaded_video_id, UploadedVideo.user_id == UUID(user_id)
            )
        ).scalar_one()

        job.status = "probing"
        job.started_at = datetime.now(UTC)
        job.current_stage_message = "Preparing conditional pipeline"
        db.commit()
        publisher.publish(
            "progress",
            {"job_id": job_id, "status": "probing", "progress_percent": 0.0},
            force=True,
        )

        settings = get_settings()
        with tempfile.TemporaryDirectory(prefix="lv_render_") as tmpdir:
            local_in = os.path.join(tmpdir, "input.mp4")
            local_out = os.path.join(tmpdir, "output.mp4")
            try:
                asr_provider = None
                mt_provider = None
                tts_provider = None
                if job.enable_voice_translation or job.enable_subtitles:
                    asr_provider = get_asr_provider()
                    if job.enable_voice_translation:
                        mt_provider = get_translation_provider()
                        tts_provider = get_tts_provider()
                    elif job.enable_subtitles and job.target_subtitle_lang:
                        mt_provider = get_translation_provider()

                download_file_to_path(video.storage_key, local_in)
                probe_in = probe_media_file(local_in)

                def _run_cmd(cmd: list[str]) -> None:
                    if "-progress" in cmd:
                        proc = subprocess.Popen(
                            cmd,
                            stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE,
                            text=True,
                            shell=False,
                        )
                        assert proc.stdout is not None
                        for line in proc.stdout:
                            pct = parse_ffmpeg_progress_line(line.strip(), probe_in.duration_sec)
                            if pct is not None:
                                mapped = round(90.0 + (pct * 0.09), 2)
                                publisher.publish(
                                    "progress",
                                    {
                                        "job_id": job_id,
                                        "status": "rendering",
                                        "progress_percent": mapped,
                                        "stage_message": f"FFmpeg rendering ({pct:.1f}%)",
                                    },
                                )
                        stderr_out = proc.stderr.read() if proc.stderr else ""
                        ret = proc.wait()
                        if ret != 0:
                            raise RuntimeError(f"FFmpeg exited {ret}: {stderr_out[-400:]}")
                    else:
                        subprocess.run(cmd, check=True, shell=False, capture_output=True)

                def _on_progress(stage: str, pct: float, msg: str) -> None:
                    if stage != "completed":
                        job.status = stage
                        job.progress_percent = Decimal(str(pct))
                        job.current_stage_message = msg
                        db.commit()
                    publisher.publish(
                        "progress",
                        {
                            "job_id": job_id,
                            "status": stage,
                            "progress_percent": pct,
                            "stage_message": msg,
                        },
                        force=True,
                    )

                style_raw = job.subtitle_style_json or {}
                sub_style = SubtitleStyle(
                    font_family=str(style_raw.get("font_family", "Noto Sans Kannada")),
                    font_size=int(style_raw.get("font_size", 24)),
                    text_color_hex=str(style_raw.get("text_color", "#FFFFFF")),
                    bg_opacity=float(style_raw.get("bg_opacity", 0.55)),
                    position=str(style_raw.get("position", "bottom")),
                )

                result = run_conditional_ai_pipeline(
                    cfg=PipelineJobConfig(
                        input_video_path=local_in,
                        output_video_path=local_out,
                        work_dir=tmpdir,
                        enable_voice_translation=job.enable_voice_translation,
                        target_voice_lang=job.target_voice_lang,
                        enable_subtitles=job.enable_subtitles,
                        target_subtitle_lang=job.target_subtitle_lang,
                        subtitle_mode=job.subtitle_mode or "soft",
                        subtitle_style=sub_style,
                        target_quality=job.target_quality
                        if job.enable_quality_conversion
                        else None,
                        device_preset=job.device_preset if job.enable_device_optimization else None,
                        custom_width=job.target_width,
                        custom_height=job.target_height,
                        fit_mode=job.fit_mode or "fit",
                    ),
                    command_runner=_run_cmd,
                    asr_provider=asr_provider,
                    translation_provider=mt_provider,
                    tts_provider=tts_provider,
                    duration_probe_fn=lambda p: probe_media_file(p).duration_sec,
                    on_progress=_on_progress,
                )

                probe_out = probe_media_file(local_out)
                gen_id = uuid4()
                out_key = f"outputs/{user_id}/{job_id}/video_{gen_id}.mp4"
                upload_file_from_path(local_out, out_key, "video/mp4")

                sub_ids: list[str] = []
                for fmt, local_sub in result.subtitle_paths.items():
                    sub_id = uuid4()
                    lang = job.target_subtitle_lang or result.detected_language
                    sub_key = f"outputs/{user_id}/{job_id}/subtitles_{sub_id}_{lang}.{fmt}"
                    mime = "text/vtt" if fmt == "vtt" else "text/plain"
                    upload_file_from_path(local_sub, sub_key, mime)
                    db.add(
                        Subtitle(
                            id=sub_id,
                            user_id=UUID(user_id),
                            video_job_id=job.id,
                            lang_code=lang if lang != "und" else "en",
                            format=fmt,
                            is_original_lang=(lang == result.detected_language),
                            embed_mode="export_only"
                            if job.subtitle_mode == "none"
                            else ("hardcoded" if fmt == "ass" else "soft"),
                            storage_bucket=settings.s3_bucket,
                            storage_key=sub_key,
                            file_size_bytes=os.path.getsize(local_sub),
                            cue_count=result.segment_count,
                        )
                    )
                    sub_ids.append(str(sub_id))

                if result.asr_run_count > 0:
                    db.add(
                        TranslationJob(
                            user_id=UUID(user_id),
                            video_job_id=job.id,
                            purpose="shared_asr",
                            source_lang_code=result.detected_language
                            if result.detected_language != "und"
                            else None,
                            target_lang_code=job.target_voice_lang or job.target_subtitle_lang,
                            asr_provider=settings.asr_provider,
                            alignment_mode=result.alignment_mode,
                            translation_provider=settings.translation_provider
                            if mt_provider
                            else None,
                            tts_provider=settings.tts_provider if tts_provider else None,
                            segment_count=result.segment_count,
                            warnings_json=result.warnings,
                            status="completed",
                        )
                    )

                now = datetime.now(UTC)
                p_start = now.replace(day=1, hour=0, minute=0, second=0, microsecond=0)
                p_end = p_start + timedelta(days=30)
                db.add(
                    UsageRecord(
                        user_id=UUID(user_id),
                        video_job_id=job.id,
                        metric_type="job_count",
                        quantity=Decimal("1"),
                        unit="job",
                        period_start=p_start,
                        period_end=p_end,
                        status="committed",
                    )
                )
                db.add(
                    UsageRecord(
                        user_id=UUID(user_id),
                        video_job_id=job.id,
                        metric_type="processing_minutes",
                        quantity=Decimal(str(round(probe_in.duration_sec / 60.0, 4))),
                        unit="minute",
                        period_start=p_start,
                        period_end=p_end,
                        status="committed",
                    )
                )

                gen = GeneratedVideo(
                    id=gen_id,
                    user_id=UUID(user_id),
                    video_job_id=job.id,
                    storage_bucket=settings.s3_bucket,
                    storage_key=out_key,
                    container_format="mp4",
                    mime_type="video/mp4",
                    file_size_bytes=os.path.getsize(local_out),
                    duration_sec=Decimal(str(probe_out.duration_sec)),
                    width=probe_out.width or 0,
                    height=probe_out.height or 0,
                    fps=Decimal(str(probe_out.fps)) if probe_out.fps else None,
                    video_codec=probe_out.video_codec or "h264",
                    audio_codec=probe_out.audio_codec,
                    has_soft_subtitles=result.render_command.has_soft_subtitles,
                    has_hard_subtitles=result.render_command.has_hard_subtitles,
                    video_was_copied=result.render_command.video_copied,
                    audio_was_copied=result.render_command.audio_copied,
                    voice_lang_code=job.target_voice_lang,
                )
                db.add(gen)
                job.status = "completed"
                job.progress_percent = Decimal("100.00")
                job.current_stage_message = "Completed"
                job.completed_at = now
                db.commit()
                publisher.publish(
                    "completed",
                    {
                        "job_id": job_id,
                        "status": "completed",
                        "progress_percent": 100.0,
                        "generated_video_id": str(gen_id),
                        "subtitle_ids": sub_ids,
                        "warnings": result.warnings,
                    },
                    force=True,
                )
                return {
                    "status": "completed",
                    "generated_video_id": str(gen_id),
                    "subtitle_ids": sub_ids,
                }
            except ProviderNotConfiguredError as exc:
                job.status = "failed"
                job.error_code = exc.code
                job.error_message = exc.message
                db.commit()
                publisher.publish(
                    "failed",
                    {
                        "job_id": job_id,
                        "status": "failed",
                        "error_code": exc.code,
                        "error_message": exc.message,
                    },
                    force=True,
                )
                return {"status": "failed", "error_code": exc.code}
            except Exception as exc:
                job.status = "failed"
                job.error_code = "RENDER_FAILED"
                job.error_message = str(exc)[:500]
                db.commit()
                publisher.publish(
                    "failed",
                    {
                        "job_id": job_id,
                        "status": "failed",
                        "error_code": "RENDER_FAILED",
                        "error_message": job.error_message,
                    },
                    force=True,
                )
                raise


@celery_app.task(name="app.workers.tasks.audio_extract_task", bind=True)
def audio_extract_task(self, export_id: str, user_id: str) -> dict:
    with SyncSessionLocal() as db:
        exp = db.execute(
            select(AudioExport).where(
                AudioExport.id == UUID(export_id), AudioExport.user_id == UUID(user_id)
            )
        ).scalar_one_or_none()
        if exp is None:
            return {"status": "missing"}
        if exp.track_type != "original":
            exp.status = "failed"
            exp.error_message = "Only original audio extraction is active in Phase 2."
            db.commit()
            return {"status": "failed"}

        video = db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == exp.uploaded_video_id, UploadedVideo.user_id == UUID(user_id)
            )
        ).scalar_one()
        exp.status = "processing"
        db.commit()

        with tempfile.TemporaryDirectory(prefix="lv_aud_") as tmpdir:
            local_in = os.path.join(tmpdir, "input")
            local_out = os.path.join(tmpdir, f"audio.{exp.format}")
            try:
                download_file_to_path(video.storage_key, local_in)
                cmd = build_audio_extract_command(local_in, local_out, exp.format)
                subprocess.run(cmd, check=True, shell=False, capture_output=True)
                info = probe_media_file(local_out)
                audio_mime_map = {
                    "mp3": "audio/mpeg",
                    "wav": "audio/wav",
                    "m4a": "audio/mp4",
                    "aac": "audio/aac",
                }
                upload_file_from_path(
                    local_out,
                    exp.storage_key,
                    audio_mime_map.get(exp.format, f"audio/{exp.format}"),
                )
                exp.file_size_bytes = os.path.getsize(local_out)
                exp.duration_sec = Decimal(str(info.duration_sec))
                exp.status = "completed"
                db.commit()
                return {"status": "completed"}
            except Exception as exc:
                exp.status = "failed"
                exp.error_message = str(exc)[:500]
                db.commit()
                raise


@celery_app.task(name="app.workers.tasks.download_authorized_media_task", bind=True)
def download_authorized_media_task(self, download_id: str, user_id: str) -> dict:
    from app.core.ssrf import safe_stream_get_to_file
    from app.db.models import DownloadJob

    settings = get_settings()
    max_bytes = settings.max_direct_download_mb * 1024 * 1024
    publisher = ThrottledJobEventPublisher(download_id)

    with SyncSessionLocal() as db:
        job = db.execute(
            select(DownloadJob).where(
                DownloadJob.id == UUID(download_id), DownloadJob.user_id == UUID(user_id)
            )
        ).scalar_one_or_none()
        if job is None:
            return {"status": "missing"}
        job.status = "downloading"
        db.commit()

        ext = "mp4"
        if job.mime_type and "/" in job.mime_type:
            raw_ext = job.mime_type.split("/", 1)[1].lower()
            ext = {"quicktime": "mov", "x-matroska": "mkv"}.get(raw_ext, raw_ext)

        with tempfile.TemporaryDirectory(prefix="lv_dl_") as tmpdir:
            local_out = os.path.join(tmpdir, f"media.{ext}")
            try:

                def _on_bytes(done: int, total: int) -> None:
                    pct = round(min(100.0, (done / total) * 100.0), 2)
                    publisher.publish(
                        "progress",
                        {"download_job_id": download_id, "progress_percent": pct},
                    )

                _, written, _ = safe_stream_get_to_file(
                    job.source_url,
                    local_out,
                    max_bytes=max_bytes,
                    timeout_sec=60.0,
                    on_bytes_progress=_on_bytes,
                )

                out_key = f"downloads/{user_id}/{download_id}/media.{ext}"
                upload_file_from_path(local_out, out_key, job.mime_type or "video/mp4")
                job.storage_bucket = settings.s3_bucket
                job.storage_key = out_key
                job.file_size_bytes = written
                job.progress_percent = Decimal("100.00")
                job.status = "completed"
                job.expires_at = datetime.now(UTC) + timedelta(days=7)
                db.commit()
                publisher.publish(
                    "completed", {"download_job_id": download_id, "status": "completed"}, force=True
                )
                return {"status": "completed", "bytes": written}
            except Exception as exc:
                job.status = "failed"
                job.error_code = "DOWNLOAD_FAILED"
                job.error_message = str(exc)[:500]
                db.commit()
                publisher.publish(
                    "failed",
                    {
                        "download_job_id": download_id,
                        "status": "failed",
                        "error_message": job.error_message,
                    },
                    force=True,
                )
                raise


@celery_app.task(name="app.workers.tasks.ingest_authorized_url_upload_task", bind=True)
def ingest_authorized_url_upload_task(
    self, upload_id: str, user_id: str, max_upload_mb: int
) -> dict:
    from app.core.ssrf import safe_stream_get_to_file
    from app.modules.uploads.magic_bytes import validate_magic_bytes

    max_bytes = max_upload_mb * 1024 * 1024
    with SyncSessionLocal() as db:
        row = db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == UUID(upload_id), UploadedVideo.user_id == UUID(user_id)
            )
        ).scalar_one_or_none()
        if row is None or not row.source_url:
            return {"status": "missing"}
        row.upload_status = "probing"
        db.commit()

        with tempfile.TemporaryDirectory(prefix="lv_url_in_") as tmpdir:
            local_in = os.path.join(tmpdir, "source")
            try:
                final_url, written, _ = safe_stream_get_to_file(
                    row.source_url,
                    local_in,
                    max_bytes=max_bytes,
                    timeout_sec=60.0,
                )
                with open(local_in, "rb") as fp:
                    header = fp.read(64)
                detected_mime = validate_magic_bytes(header, row.mime_type)
                info = probe_media_file(local_in)
                upload_file_from_path(local_in, row.storage_key, detected_mime)

                row.source_url = final_url
                row.mime_type = detected_mime
                row.file_size_bytes = written
                row.duration_sec = Decimal(str(info.duration_sec))
                row.width = info.width
                row.height = info.height
                row.fps = Decimal(str(info.fps)) if info.fps is not None else None
                row.video_codec = info.video_codec
                row.audio_codec = info.audio_codec
                row.has_audio = info.has_audio
                row.rotation_deg = info.rotation_deg
                row.bitrate_bps = info.bitrate_bps
                row.metadata_json = info.raw_json
                row.upload_status = "ready"
                db.commit()
                return {"status": "ready", "bytes": written}
            except Exception as exc:
                row.upload_status = "failed"
                row.error_message = str(exc)[:500]
                db.commit()
                raise


@celery_app.task(name="app.workers.tasks.cleanup_orphaned_uploads_task")
def cleanup_orphaned_uploads_task() -> dict:
    cutoff = datetime.now(UTC) - timedelta(hours=24)
    removed = 0
    with SyncSessionLocal() as db:
        stale = (
            db.execute(
                select(UploadedVideo).where(
                    UploadedVideo.upload_status == "pending_upload",
                    UploadedVideo.created_at < cutoff,
                )
            )
            .scalars()
            .all()
        )
        for row in stale:
            delete_object(row.storage_key)
            db.delete(row)
            removed += 1
        db.commit()
    return {"removed_orphaned_uploads": removed}
