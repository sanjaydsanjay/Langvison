import ipaddress
import socket
from urllib.parse import ParseResult, urljoin, urlparse

import httpx

from app.core.exceptions import AppError

ALLOWED_SCHEMES = {"http", "https"}
BLOCKED_HOSTNAMES = {"localhost", "metadata.google.internal", "metadata"}
MAX_REDIRECTS = 3


def _assert_public_ip(ip_str: str) -> None:
    ip = ipaddress.ip_address(ip_str)
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    if (
        not ip.is_global
        or ip.is_private
        or ip.is_loopback
        or ip.is_link_local
        or ip.is_multicast
        or ip.is_reserved
        or ip.is_unspecified
    ):
        raise AppError(
            code="URL_REJECTED",
            message="Target URL resolves to a blocked non-public IP address.",
            status_code=422,
        )


def validate_safe_external_url(url: str) -> ParseResult:
    """Validate URL scheme, hostname, and DNS resolution against SSRF attacks."""
    raw = url.strip()
    parsed = urlparse(raw)
    if parsed.scheme.lower() not in ALLOWED_SCHEMES:
        raise AppError(
            code="URL_REJECTED",
            message="Only HTTP and HTTPS URLs are permitted.",
            status_code=422,
        )
    if not parsed.hostname:
        raise AppError(
            code="URL_REJECTED",
            message="URL must include a valid hostname.",
            status_code=422,
        )
    host = parsed.hostname.lower().rstrip(".")
    if host in BLOCKED_HOSTNAMES or host.endswith(".local") or host.endswith(".internal"):
        raise AppError(
            code="URL_REJECTED",
            message="Internal hostnames are not permitted.",
            status_code=422,
        )
    if parsed.username or parsed.password:
        raise AppError(
            code="URL_REJECTED",
            message="URLs containing embedded credentials are not permitted.",
            status_code=422,
        )

    # Literal IP check first (fast path & avoids DNS bypass tricks).
    try:
        _assert_public_ip(host)
    except ValueError:
        # Hostname — resolve all A/AAAA addresses and reject any non-public IP.
        try:
            infos = socket.getaddrinfo(
                host, parsed.port or (443 if parsed.scheme == "https" else 80)
            )
        except socket.gaierror as exc:
            raise AppError(
                code="URL_REJECTED",
                message="Could not resolve hostname.",
                status_code=422,
                details={"reason": str(exc)},
            ) from exc
        for info in infos:
            _assert_public_ip(info[4][0])

    return parsed


def is_ip_blocked_value(ip_str: str) -> bool:
    """Pure helper for unit tests."""
    try:
        _assert_public_ip(ip_str)
        return False
    except AppError:
        return True


async def safe_head_with_redirects(
    url: str, timeout_sec: float = 15.0
) -> tuple[str, httpx.Response]:
    """Perform HEAD request while re-validating every redirect hop for SSRF."""
    current = url
    async with httpx.AsyncClient(follow_redirects=False, timeout=timeout_sec) as client:
        for _ in range(MAX_REDIRECTS + 1):
            validate_safe_external_url(current)
            resp = await client.head(current)
            if resp.is_redirect and "location" in resp.headers:
                current = urljoin(current, resp.headers["location"])
                continue
            return current, resp
    raise AppError(
        code="URL_REJECTED",
        message="Too many redirects while validating URL.",
        status_code=422,
    )


def safe_stream_get_to_file(
    url: str,
    dest_path: str,
    max_bytes: int,
    timeout_sec: float = 60.0,
    on_bytes_progress=None,
) -> tuple[str, int, str]:
    """Stream GET to disk while re-validating every redirect hop for SSRF & enforcing size cap."""
    current = url
    with httpx.Client(follow_redirects=False, timeout=timeout_sec) as client:
        for _ in range(MAX_REDIRECTS + 1):
            validate_safe_external_url(current)
            with client.stream("GET", current) as resp:
                if resp.is_redirect and "location" in resp.headers:
                    current = urljoin(current, resp.headers["location"])
                    continue
                resp.raise_for_status()
                total = int(resp.headers.get("content-length") or 0)
                content_type = resp.headers.get("content-type", "").split(";", 1)[0].strip().lower()
                written = 0
                with open(dest_path, "wb") as fp:
                    for chunk in resp.iter_bytes(chunk_size=65536):
                        written += len(chunk)
                        if written > max_bytes:
                            raise AppError(
                                "FILE_TOO_LARGE",
                                "Remote file exceeded the maximum allowed size limit.",
                                status_code=413,
                            )
                        fp.write(chunk)
                        if on_bytes_progress and total > 0:
                            on_bytes_progress(written, total)
                return current, written, content_type
    raise AppError(
        code="URL_REJECTED",
        message="Too many redirects while downloading URL.",
        status_code=422,
    )
