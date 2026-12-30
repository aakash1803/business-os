# Local Development Guide

## Prerequisites

- JDK 21
- Maven 3.9+
- Node.js 20+ and npm
- Docker & Docker Compose v2

## 1. Start Local PostgreSQL

```bash
cd infrastructure
docker compose up -d
```

Verify the container is healthy:

```bash
docker compose ps
```

## 2. Build and Run the Backend

```bash
cd backend
mvn clean verify
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

The backend listens on `http://localhost:9122` by default.

## 3. Build and Run the Frontend

```bash
cd frontend
npm install
npm run build
npm run dev
```

The frontend dev server listens on `http://localhost:9121` by default.
