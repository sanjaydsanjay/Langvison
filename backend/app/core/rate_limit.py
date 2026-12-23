import time
from collections.abc import Callable

import redis.asyncio as aioredis
from fastapi import Depends, Request

from app.core.config import get_settings
from app.core.exceptions import AppError
from app.core.security import CurrentUser, get_current_user

_redis_pool: aioredis.Redis | None = None


def get_redis() -> aioredis.Redis:
    global _redis_pool
    if _redis_pool is None:
        settings = get_settings()
        _redis_pool = aioredis.from_url(settings.redis_url, decode_responses=True)
    return _redis_pool


def rate_limit(bucket_name: str, max_requests_per_min: int) -> Callable:
    async def dependency(
        request: Request,
        user: CurrentUser = Depends(get_current_user),
    ) -> None:
        now_window = int(time.time() // 60)
        key = f"rl:{bucket_name}:{user.id}:{now_window}"
        try:
            r = get_redis()
            count = await r.incr(key)
            if count == 1:
                await r.expire(key, 65)
            remaining = max(0, max_requests_per_min - count)
            request.state.rate_limit_limit = max_requests_per_min
            request.state.rate_limit_remaining = remaining
            if count > max_requests_per_min:
                raise AppError(
                    code="RATE_LIMITED",
                    message=f"Rate limit exceeded for {bucket_name}. Retry shortly.",
                    status_code=429,
                    details={"limit_per_min": max_requests_per_min},
                )
        except AppError:
            raise
        except Exception:
            # In dev environments without Redis running, avoid crashing harmless reads;
            # production deployments always enforce Redis availability via /health/ready.
            if get_settings().app_env == "production":
                raise AppError(
                    code="INTERNAL_ERROR",
                    message="Rate limiter unavailable.",
                    status_code=503,
                )

    return dependency
