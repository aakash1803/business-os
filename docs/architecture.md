# Architecture Overview

Business OS is structured as a **modular monolith** backed by PostgreSQL and paired with a decoupled single-page frontend.

## Design Principles

- **Modular Monolith (No Microservices):** All backend capabilities live inside a single deployable Spring Boot application (`backend/`) organized by clear domain boundaries as modules are added.
- **Independent Build Pipelines:** `backend/` (Maven) and `frontend/` (npm/Vite) are self-contained and build independently without shared build tooling.
- **Multi-Tenant Readiness:** The repository is structured to introduce tenant isolation, authentication, and database migrations cleanly in upcoming milestones without premature coupling.

## Components

1. **Backend (`backend/`)**
   - Java 21, Spring Boot 3, Maven
   - Spring Web, Spring Data JPA, Bean Validation, Spring Boot Actuator
   - Connects to PostgreSQL via environment-configurable datasource settings

2. **Frontend (`frontend/`)**
   - React, TypeScript, Vite
   - Strictly typed SPA consuming backend APIs

3. **Database & Local Infrastructure (`infrastructure/`)**
   - PostgreSQL 16 managed locally via Docker Compose
