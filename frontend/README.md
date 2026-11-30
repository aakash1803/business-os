# Business OS Frontend

React + TypeScript + Vite single-page application styled with Tailwind CSS and shadcn/ui.

## Prerequisites

- **Node.js**: 20+ (LTS) and npm

## Environment Configuration

Copy `.env.example` to `.env.local` if you need to override the backend API URL:

```bash
cp .env.example .env.local
```

Default variables:

- `VITE_API_BASE_URL=http://localhost:8080`
- `VITE_FRONTEND_BASE_URL=http://localhost:5173` (set to the deployed HTTPS origin in production)

## Install & Run

Run independently from the `frontend/` directory:

```bash
npm install
npm run dev
```

The development server runs at `http://localhost:5173`.

## Scripts

- `npm run dev` — Start Vite development server
- `npm run build` — Run TypeScript project build (`tsc -b`) and Vite production bundle
- `npm run lint` — Run ESLint across the workspace
- `npm run typecheck` — Type-check without emitting build artifacts
- `npm run preview` — Preview the production build locally
