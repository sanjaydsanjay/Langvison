from uuid import UUID

from fastapi import APIRouter, Depends, Query, status
from pydantic import BaseModel, ConfigDict, Field
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.exceptions import AppError
from app.core.security import CurrentUser, get_current_user
from app.db.models import Project
from app.db.session import get_db

router = APIRouter(prefix="/projects", tags=["projects"])


class ProjectCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    title: str = Field(min_length=1, max_length=160)
    description: str | None = Field(default=None, max_length=1000)


class ProjectUpdate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    title: str | None = Field(default=None, min_length=1, max_length=160)
    description: str | None = Field(default=None, max_length=1000)
    is_archived: bool | None = None


def _serialize(p: Project) -> dict:
    return {
        "id": str(p.id),
        "title": p.title,
        "description": p.description,
        "is_archived": p.is_archived,
        "created_at": p.created_at.isoformat() if p.created_at else None,
        "updated_at": p.updated_at.isoformat() if p.updated_at else None,
    }


@router.get("")
async def list_projects(
    archived: bool = False,
    search: str | None = None,
    limit: int = Query(default=20, ge=1, le=100),
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> dict:
    stmt = (
        select(Project)
        .where(Project.user_id == user.id, Project.is_archived.is_(archived))
        .order_by(Project.created_at.desc())
        .limit(limit)
    )
    if search:
        stmt = stmt.where(Project.title.ilike(f"%{search}%"))
    rows = (await db.execute(stmt)).scalars().all()
    return {"items": [_serialize(r) for r in rows], "next_cursor": None, "has_more": False}


@router.post("", status_code=status.HTTP_201_CREATED)
async def create_project(
    body: ProjectCreate,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> dict:
    proj = Project(user_id=user.id, title=body.title.strip(), description=body.description)
    db.add(proj)
    await db.commit()
    await db.refresh(proj)
    return _serialize(proj)


@router.get("/{project_id}")
async def get_project(
    project_id: UUID,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> dict:
    proj = (
        await db.execute(select(Project).where(Project.id == project_id, Project.user_id == user.id))
    ).scalar_one_or_none()
    if proj is None:
        raise AppError("NOT_FOUND", "Project not found.", status_code=404)
    return _serialize(proj)


@router.patch("/{project_id}")
async def update_project(
    project_id: UUID,
    body: ProjectUpdate,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> dict:
    proj = (
        await db.execute(select(Project).where(Project.id == project_id, Project.user_id == user.id))
    ).scalar_one_or_none()
    if proj is None:
        raise AppError("NOT_FOUND", "Project not found.", status_code=404)
    for k, v in body.model_dump(exclude_none=True).items():
        setattr(proj, k, v)
    await db.commit()
    await db.refresh(proj)
    return _serialize(proj)


@router.delete("/{project_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_project(
    project_id: UUID,
    user: CurrentUser = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    proj = (
        await db.execute(select(Project).where(Project.id == project_id, Project.user_id == user.id))
    ).scalar_one_or_none()
    if proj is None:
        raise AppError("NOT_FOUND", "Project not found.", status_code=404)
    await db.delete(proj)
    await db.commit()
