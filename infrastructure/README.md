# Local Infrastructure

Docker Compose definitions for local development dependencies.

## PostgreSQL

Start the local PostgreSQL instance:

```bash
docker compose up -d
```

Optional environment overrides:

```bash
cp .env.example .env
```

Stop and remove containers (preserving database volume):

```bash
docker compose down
```

Stop and remove containers along with stored data:

```bash
docker compose down -v
```
