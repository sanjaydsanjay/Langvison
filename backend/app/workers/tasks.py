import os
import subprocess
import tempfile
from datetime import UTC, datetime, timedelta
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import select

from app.core.config import get_settings
from app.core.storage import download_file_to_path, upload_file_from_path
from app.db.models import AudioExport, GeneratedVideo, UploadedVideo, VideoJob
from app.db.session import SyncSessionLocal
from app.modules.media_engine.ffmpeg_builder import (
    RenderSpec,
    build_audio_extract_command,
    build_video_render_command,
    parse_ffmpeg_progress_line,
)
from app.modules.media_engine.ffprobe import probe_media_file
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

        # Phase 3 AI steps explicitly fail with honest code if worker AI modules aren't wired yet.
        if job.enable_voice_translation or job.enable_subtitles:
            job.status = "failed"
            job.error_code = "PROVIDER_NOT_CONFIGURED"
            job.error_message = (
                "AI ASR/MT/TTS/subtitle worker pipeline (Phase 3) is not configured yet. "
                "Quality conversion and device optimization run immediately in Phase 2."
            )
            db.commit()
            publisher.publish(
                "failed",
                {
                    "job_id": job_id,
                    "status": "failed",
                    "error_code": job.error_code,
                    "error_message": job.error_message,
                },
                force=True,
            )
            return {"status": "failed", "error_code": job.error_code}

        video = db.execute(
            select(UploadedVideo).where(
                UploadedVideo.id == job.uploaded_video_id, UploadedVideo.user_id == UUID(user_id)
            )
        ).scalar_one()

        job.status = "rendering"
        job.started_at = datetime.now(UTC)
        job.current_stage_message = "Running conditional FFmpeg render"
        db.commit()
        publisher.publish(
            "progress",
            {"job_id": job_id, "status": "rendering", "progress_percent": 0.0},
            force=True,
        )

        settings = get_settings()
        with tempfile.TemporaryDirectory(prefix="lv_render_") as tmpdir:
            local_in = os.path.join(tmpdir, "input.mp4")
            local_out = os.path.join(tmpdir, "output.mp4")
            try:
                download_file_to_path(video.storage_key, local_in)
                probe_in = probe_media_file(local_in)

                built = build_video_render_command(
                    RenderSpec(
                        input_video_path=local_in,
                        output_video_path=local_out,
                        target_quality=job.target_quality
                        if job.enable_quality_conversion
                        else None,
                        device_preset=job.device_preset if job.enable_device_optimization else None,
                        custom_width=job.target_width,
                        custom_height=job.target_height,
                        fit_mode=job.fit_mode or "fit",
                    )
                )

                proc = subprocess.Popen(
                    built.args,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    shell=False,
                )
                assert proc.stdout is not None
                for line in proc.stdout:
                    pct = parse_ffmpeg_progress_line(line.strip(), probe_in.duration_sec)
                    if pct is not None:
                        publisher.publish(
                            "progress",
                            {
                                "job_id": job_id,
                                "status": "rendering",
                                "progress_percent": pct,
                                "stage_message": f"FFmpeg rendering ({pct:.1f}%)",
                            },
                        )
                stderr_out = proc.stderr.read() if proc.stderr else ""
                ret = proc.wait()
                if ret != 0:
                    raise RuntimeError(f"FFmpeg exited {ret}: {stderr_out[-400:]}")

                probe_out = probe_media_file(local_out)
                gen_id = uuid4()
                out_key = f"outputs/{user_id}/{job_id}/video_{gen_id}.mp4"
                upload_file_from_path(local_out, out_key, "video/mp4")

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
                    video_was_copied=built.video_copied,
                    audio_was_copied=built.audio_copied,
                )
                db.add(gen)
                job.status = "completed"
                job.progress_percent = Decimal("100.00")
                job.current_stage_message = "Completed"
                job.completed_at = datetime.now(UTC)
                db.commit()
                publisher.publish(
                    "completed",
                    {
                        "job_id": job_id,
                        "status": "completed",
                        "progress_percent": 100.0,
                        "generated_video_id": str(gen_id),
                    },
                    force=True,
                )
                return {"status": "completed", "generated_video_id": str(gen_id)}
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
                upload_file_from_path(local_out, exp.storage_key, f"audio/{exp.format}")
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
    import httpx

    from app.core.ssrf import validate_safe_external_url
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
                validate_safe_external_url(job.source_url)
                written = 0
                with httpx.stream(
                    "GET", job.source_url, follow_redirects=False, timeout=60.0
                ) as resp:
                    resp.raise_for_status()
                    total = int(resp.headers.get("content-length") or 0)
                    with open(local_out, "wb") as fp:
                        for chunk in resp.iter_bytes(chunk_size=65536):
                            written += len(chunk)
                            if written > max_bytes:
                                raise RuntimeError(
                                    f"Download exceeded {settings.max_direct_download_mb} MB limit."
                                )
                            fp.write(chunk)
                            if total > 0:
                                pct = round(min(100.0, (written / total) * 100.0), 2)
                                publisher.publish(
                                    "progress",
                                    {"download_job_id": download_id, "progress_percent": pct},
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
            db.delete(row)
            removed += 1
        db.commit()
    return {"removed_orphaned_uploads": removed}
