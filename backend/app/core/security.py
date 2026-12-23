from dataclasses import dataclass
from typing import Annotated, Any
from uuid import UUID

import jwt
from fastapi import Depends, Header
from jwt import PyJWKClient

from app.core.config import get_settings
from app.core.exceptions import AppError

_jwks_client: PyJWKClient | None = None


@dataclass(frozen=True)
class CurrentUser:
    id: UUID
    email: str | None
    role: str


def _get_jwks_client(url: str) -> PyJWKClient:
    global _jwks_client
    if _jwks_client is None or _jwks_client.uri != url:
        _jwks_client = PyJWKClient(url)
    return _jwks_client


def decode_supabase_jwt(token: str) -> dict[str, Any]:
    """Validate Supabase JWT via JWKS (RS256/ES256) or shared HS256 secret."""
    settings = get_settings()
    try:
        if settings.supabase_jwks_url:
            client = _get_jwks_client(settings.supabase_jwks_url)
            signing_key = client.get_signing_key_from_jwt(token)
            return jwt.decode(
                token,
                signing_key.key,
                algorithms=["RS256", "ES256"],
                audience=settings.supabase_jwt_audience,
            )
        if settings.supabase_jwt_secret:
            return jwt.decode(
                token,
                settings.supabase_jwt_secret,
                algorithms=["HS256"],
                audience=settings.supabase_jwt_audience,
            )
    except jwt.ExpiredSignatureError as exc:
        raise AppError(
            "UNAUTHORIZED", "Authentication token has expired.", status_code=401
        ) from exc
    except jwt.InvalidTokenError as exc:
        raise AppError("UNAUTHORIZED", "Invalid authentication token.", status_code=401) from exc

    raise AppError(
        code="PROVIDER_NOT_CONFIGURED",
        message=(
            "Supabase JWT validation is not configured "
            "(set SUPABASE_JWKS_URL or SUPABASE_JWT_SECRET)."
        ),
        status_code=503,
    )


def current_user_from_token(token: str) -> CurrentUser:
    payload = decode_supabase_jwt(token)
    sub = payload.get("sub")
    if not sub:
        raise AppError("UNAUTHORIZED", "Token is missing subject claim.", status_code=401)
    try:
        user_id = UUID(str(sub))
    except ValueError as exc:
        raise AppError(
            "UNAUTHORIZED", "Token subject is not a valid UUID.", status_code=401
        ) from exc
    return CurrentUser(
        id=user_id,
        email=payload.get("email"),
        role=str(payload.get("role", "authenticated")),
    )


async def get_current_user(authorization: str | None = Header(default=None)) -> CurrentUser:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise AppError("UNAUTHORIZED", "Missing Bearer authorization token.", status_code=401)
    token = authorization.split(" ", 1)[1].strip()
    if not token:
        raise AppError("UNAUTHORIZED", "Empty Bearer authorization token.", status_code=401)
    return current_user_from_token(token)


CurrentUserDep = Annotated[CurrentUser, Depends(get_current_user)]
