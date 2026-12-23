import asyncio
import json
from uuid import UUID

from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from sqlalchemy import select

from app.core.exceptions import AppError
from app.core.rate_limit import get_redis
from app.core.security import current_user_from_token
from app.db.models import VideoJob
from app.db.session import AsyncSessionLocal

router = APIRouter(tags=["websocket"])


@router.websocket("/ws/jobs/{job_id}")
async def job_progress_ws(websocket: WebSocket, job_id: UUID) -> None:
    """First-frame JWT auth (never pass JWT in query string) + Redis Pub/Sub bridge."""
    await websocket.accept()
    try:
        raw_auth = await asyncio.wait_for(websocket.receive_text(), timeout=5.0)
        msg = json.loads(raw_auth)
        if msg.get("type") != "auth" or not msg.get("token"):
            await websocket.close(code=4401)
            return
        user = current_user_from_token(str(msg["token"]))
    except (TimeoutError, json.JSONDecodeError, AppError):
        await websocket.close(code=4401)
        return

    async with AsyncSessionLocal() as db:
        job = (
            await db.execute(
                select(VideoJob).where(VideoJob.id == job_id, VideoJob.user_id == user.id)
            )
        ).scalar_one_or_none()
        if job is None:
            await websocket.close(code=4403)
            return

        await websocket.send_json(
            {
                "type": "snapshot",
                "job_id": str(job.id),
                "status": job.status,
                "progress_percent": float(job.progress_percent),
                "stage_message": job.current_stage_message,
            }
        )
        if job.status in ("completed", "failed", "cancelled"):
            await websocket.close(code=1000)
            return

    pubsub = get_redis().pubsub()
    channel = f"job_events:{job_id}"
    await pubsub.subscribe(channel)
    try:
        while True:
            event = await pubsub.get_message(ignore_subscribe_messages=True, timeout=1.0)
            if event and event.get("data"):
                payload = json.loads(event["data"])
                await websocket.send_json(payload)
                if payload.get("type") in ("completed", "failed", "cancelled"):
                    break
            await asyncio.sleep(0.1)
    except WebSocketDisconnect:
        pass
    finally:
        await pubsub.unsubscribe(channel)
        await pubsub.aclose()
