# LinguaVision AI

AI-powered multilingual video translation, dubbing, subtitle generation, video quality conversion, device optimization, audio extraction, and authorized media downloading — built as a **100% native Android Kotlin application** (`Jetpack Compose` + `Material 3`) with a separate modular **Python FastAPI + Celery + AI** backend.

## Project Status

- **Phase 0 (Done):** Complete engineering specs under [`docs/`](docs/) and persistent log in [`MEMORY.md`](MEMORY.md).
- **Current Stage:** **Frontend-First Android Kotlin Build** — scaffolding the native Kotlin Compose app with Dark Navy + Purple/Cyan Material 3 design system, type-safe navigation across all 21 screens, and clean Repository interfaces backed by clearly labeled **UI Preview Mode** data until the backend APIs and AI workers are connected.

## Documentation Index

1. [`docs/PRD.md`](docs/PRD.md) — Product Requirements Document
2. [`docs/TRD.md`](docs/TRD.md) — Technical Requirements Document
3. [`docs/SYSTEM_ARCHITECTURE.md`](docs/SYSTEM_ARCHITECTURE.md) — Architecture, DAG, sequence flows & state machine
4. [`docs/TECH_STACK.md`](docs/TECH_STACK.md) — Android Kotlin, backend & AI model license/hardware audit
5. [`docs/DATABASE_DESIGN.md`](docs/DATABASE_DESIGN.md) — PostgreSQL DDL (12 core tables + `plan_configs`), ER diagram & RLS
6. [`docs/API_DOCUMENTATION.md`](docs/API_DOCUMENTATION.md) — REST `/api/v1` & WebSocket progress specifications
7. [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md) — Monorepo folder structure
8. [`docs/NAVIGATION.md`](docs/NAVIGATION.md) — Type-safe Compose Navigation graph for all 21 screens
9. [`docs/IMPLEMENTATION_PLAN.md`](docs/IMPLEMENTATION_PLAN.md) — Phased roadmap
10. [`docs/DEVELOPMENT_TASKS.md`](docs/DEVELOPMENT_TASKS.md) — Trackable phase-wise task list

## Opening the Android Project

1. Open `android/` in **Android Studio** (Ladybug / Meerkat or newer with JDK 17/21).
2. Let Gradle sync using the Version Catalog (`android/gradle/libs.versions.toml`).
3. Run the `app` configuration on an Android emulator or device (`minSdk 26`, `targetSdk 35`).

> **Preview Mode Notice:** Before the FastAPI backend & AI workers are connected, unlinked actions (login session, sample projects, job preview) are clearly labeled **UI Preview Mode** and never fabricate real AI translation results.
