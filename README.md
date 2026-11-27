# Business OS

Production-oriented, multi-tenant SaaS application built as a modular monolith with an independently buildable SPA frontend.

> **Status:** Project skeleton initialized. Business functionality, domain schemas, and authentication are intentionally not implemented yet.

## Technology Stack

| Layer | Technology |
| --- | --- |
| **Backend** | Java 21, Spring Boot 3, Maven (Modular Monolith) |
| **Frontend** | React, TypeScript, Vite |
| **Database** | PostgreSQL |
| **Local Infrastructure** | Docker Compose |

## Repository Structure

```text
business-os/
├── backend/          # Java 21 / Spring Boot 3 Maven application
├── frontend/         # React / TypeScript / Vite SPA
├── infrastructure/   # Docker Compose & local environment templates
├── docs/             # Architecture and local development documentation
├── .gitignore
└── README.md
```

## Prerequisites

- **Java**: JDK 21
- **Maven**: 3.9+
- **Node.js**: 20+ (LTS) and npm
- **Docker**: Docker Engine & Docker Compose v2

## Quick Start

Frontend, backend, and local database services can be managed independently:

1. **Start PostgreSQL** (via Docker Compose):
   ```bash
   cd infrastructure
   docker compose up -d
   ```

2. **Build & Run Backend** (Maven):
   ```bash
   cd backend
   mvn clean verify
   mvn spring-boot:run
   ```

3. **Build & Run Frontend** (Vite):
   ```bash
   cd frontend
   npm install
   npm run dev
   ```

## Documentation

- [Architecture Overview](docs/architecture.md)
- [Local Development Guide](docs/local-development.md)
