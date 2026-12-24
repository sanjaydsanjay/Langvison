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
from app.modules.ws.states import to_canonical_job_state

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
                "state": to_canonical_job_state(job.status),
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
            # Handle optional client heartbeat ping without blocking Redis Pub/Sub events.
            try:
                raw_client = await asyncio.wait_for(websocket.receive_text(), timeout=0.05)
                if raw_client:
                    cmsg = json.loads(raw_client)
                    if cmsg.get("type") == "ping":
                        await websocket.send_json({"type": "pong"})
            except (TimeoutError, json.JSONDecodeError):
                pass

            event = await pubsub.get_message(ignore_subscribe_messages=True, timeout=0.8)
            if event and event.get("data"):
                payload = json.loads(event["data"])
                raw_status = str(payload.get("status") or payload.get("type") or "")
                payload.setdefault("state", to_canonical_job_state(raw_status))
                await websocket.send_json(payload)
                if payload.get("type") in ("completed", "failed", "cancelled"):
                    break
            await asyncio.sleep(0.05)
    except WebSocketDisconnect:
        pass
    finally:
        await pubsub.unsubscribe(channel)
        await pubsub.aclose()
