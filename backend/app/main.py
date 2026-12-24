from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.core.config import get_settings
from app.core.exceptions import register_exception_handlers
from app.core.logging import RequestContextMiddleware, configure_logging
from app.modules.audio.router import router as audio_router
from app.modules.downloads.router import router as downloads_router
from app.modules.health.router import router as health_router
from app.modules.outputs.router import router as outputs_router
from app.modules.projects.router import router as projects_router
from app.modules.uploads.router import router as uploads_router
from app.modules.users.router import router as users_router
from app.modules.video_jobs.router import router as jobs_router
from app.modules.ws.router import router as ws_router


def create_app() -> FastAPI:
    configure_logging()
    settings = get_settings()

    app = FastAPI(
        title=settings.app_name,
        version="0.1.0",
        docs_url="/docs" if settings.app_env != "production" else None,
        redoc_url="/redoc" if settings.app_env != "production" else None,
    )

    app.add_middleware(RequestContextMiddleware)
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.cors_origin_list,
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    register_exception_handlers(app)

    prefix = settings.api_prefix
    app.include_router(health_router, prefix=prefix)
    app.include_router(users_router, prefix=prefix)
    app.include_router(projects_router, prefix=prefix)
    app.include_router(uploads_router, prefix=prefix)
    app.include_router(jobs_router, prefix=prefix)
    app.include_router(outputs_router, prefix=prefix)
    app.include_router(audio_router, prefix=prefix)
    app.include_router(downloads_router, prefix=prefix)
    app.include_router(ws_router, prefix=prefix)

    return app


app = create_app()
