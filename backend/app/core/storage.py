import os
import re
from datetime import UTC, datetime, timedelta
from functools import lru_cache

import boto3
from botocore.client import Config
from botocore.exceptions import ClientError

from app.core.config import get_settings
from app.core.exceptions import AppError

_UNSAFE_FILENAME_RE = re.compile(r"[^A-Za-z0-9._-]+")
_ALLOWED_OWNER_PREFIXES = ("uploads", "outputs", "audio_exports", "downloads")


def sanitize_filename(raw_name: str, fallback: str = "media.mp4") -> str:
    """Strip directory components, null bytes, and path-traversal characters."""
    cleaned = raw_name.replace("\x00", "").replace("\\", "/")
    basename = os.path.basename(cleaned).strip().lstrip(".")
    basename = _UNSAFE_FILENAME_RE.sub("_", basename)
    if not basename:
        return fallback
    return basename[:180]


def validate_storage_key_owner(storage_key: str, user_id: str) -> None:
    """Verify object key matches '<allowed_prefix>/<user_id>/...' with zero traversal."""
    if ".." in storage_key or storage_key.startswith("/") or "\\" in storage_key:
        raise AppError("FORBIDDEN", "Invalid storage key format.", status_code=403)
    parts = storage_key.split("/")
    if len(parts) < 3 or parts[0] not in _ALLOWED_OWNER_PREFIXES or parts[1] != str(user_id):
        raise AppError("FORBIDDEN", "Storage object does not belong to this user.", status_code=403)


@lru_cache(maxsize=1)
def get_s3_client():
    s = get_settings()
    return boto3.client(
        "s3",
        endpoint_url=s.s3_endpoint_url or None,
        aws_access_key_id=s.s3_access_key or None,
        aws_secret_access_key=s.s3_secret_key or None,
        region_name=s.s3_region,
        config=Config(signature_version="s3v4", s3={"addressing_style": "path"}),
    )


def create_presigned_put(storage_key: str, mime_type: str) -> tuple[str, datetime]:
    if ".." in storage_key or "\\" in storage_key or not storage_key.startswith("uploads/"):
        raise AppError("FORBIDDEN", "Invalid upload storage key.", status_code=403)
    s = get_settings()
    expires_at = datetime.now(UTC) + timedelta(seconds=s.signed_put_ttl_sec)
    url = get_s3_client().generate_presigned_url(
        ClientMethod="put_object",
        Params={"Bucket": s.s3_bucket, "Key": storage_key, "ContentType": mime_type},
        ExpiresIn=s.signed_put_ttl_sec,
    )
    return url, expires_at


def create_presigned_get(
    storage_key: str,
    download_filename: str | None = None,
    disposition: str = "inline",
    ttl_sec: int | None = None,
) -> tuple[str, datetime]:
    s = get_settings()
    effective_ttl = min(ttl_sec or s.signed_get_ttl_sec, s.signed_get_ttl_sec)
    effective_ttl = max(60, effective_ttl)
    safe_disp = "attachment" if disposition == "attachment" else "inline"
    params: dict[str, str] = {"Bucket": s.s3_bucket, "Key": storage_key}
    if download_filename:
        safe_name = sanitize_filename(download_filename)
        params["ResponseContentDisposition"] = f'{safe_disp}; filename="{safe_name}"'
    expires_at = datetime.now(UTC) + timedelta(seconds=effective_ttl)
    url = get_s3_client().generate_presigned_url(
        ClientMethod="get_object",
        Params=params,
        ExpiresIn=effective_ttl,
    )
    return url, expires_at


def head_object(storage_key: str) -> dict:
    s = get_settings()
    try:
        return get_s3_client().head_object(Bucket=s.s3_bucket, Key=storage_key)
    except ClientError as exc:
        raise AppError(
            "NOT_FOUND", "Uploaded object not found in private storage.", status_code=404
        ) from exc


def read_leading_bytes(storage_key: str, length: int = 64) -> bytes:
    s = get_settings()
    try:
        resp = get_s3_client().get_object(
            Bucket=s.s3_bucket,
            Key=storage_key,
            Range=f"bytes=0-{length - 1}",
        )
        return resp["Body"].read()
    except ClientError as exc:
        raise AppError(
            "NOT_FOUND", "Cannot read object header from storage.", status_code=404
        ) from exc


def download_file_to_path(storage_key: str, dest_path: str) -> None:
    s = get_settings()
    get_s3_client().download_file(s.s3_bucket, storage_key, dest_path)


def upload_file_from_path(local_path: str, storage_key: str, content_type: str) -> None:
    s = get_settings()
    get_s3_client().upload_file(
        local_path,
        s.s3_bucket,
        storage_key,
        ExtraArgs={"ContentType": content_type},
    )


def delete_object(storage_key: str) -> None:
    s = get_settings()
    try:
        get_s3_client().delete_object(Bucket=s.s3_bucket, Key=storage_key)
    except ClientError:
        pass
