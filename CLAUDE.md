# CLAUDE.md

Guidance for Claude Code (and humans) working in this repository.

## Project

**Aurelia Travel** is a hotel booking and AI trip-planning platform for Sri Lanka. It has three user areas:
- **Travellers:** search, book, wishlist, reviews, and the AI trip planner
- **Hotel managers:** `/admin/*`, covering their hotels, rooms, bookings and finance
- **Platform super admin:** `/superAdmin/*`

A separate Python service, **travel-Agent-2.0** (CrewAI + FastAPI, its own repo at `E:\travel-Agent-2.0\agent`), generates multi-day itineraries. The Node backend is the only thing that talks to it.

## Repository layout

```
aurelia-travel-backend/   Node.js + Express 5 REST API, Socket.io, Knex → MySQL/TiDB
  app.js                  Express app: middleware, /health, route registration, error handler
  server.js               HTTP + Socket.io start, graceful shutdown
  config/env.js           ONLY place that reads process.env; validates at boot
  knexfile.js             DB config (development / test / production)
  config/db.js            shared Knex instance  (require('../../config/db'))
  tests/                  Jest + Supertest; helpers/factory.js creates users/hotels + auth cookies
  API/routes/             one router per resource, mounted under /api/<resource>
  API/controllers/        request handling + business logic
  API/models/             Knex queries (no ORM; plain functions)
  API/middleware/         verifyToken, checkRole, verifyAgentKey, rate limiters
  API/services/           aiService (Gemini/OpenAI/heuristic), emailService, logService
  API/socket.js           Socket.io init
  DB/migrations, DB/seeders
aurelia-travel-frontend/  React 19 + Vite 7, React Router 7, Tailwind 4 (no preflight), Leaflet, Recharts
  src/services/api.js     the ONLY axios instance to use (baseURL from VITE_API_URL, withCredentials)
  src/context/            Auth, Theme, Wishlist, Notification (+ Currency LKR/USD on feature/agent-integration)
  src/pages/              traveller pages; admin/ = manager area; aurelia_admin/ = super admin
  (TripWizard 4-step planner + route map live on feature/agent-integration, not yet merged to dev)
evaluator/                Playwright/Puppeteer crawlers that produced Screenshots/ and the HCI report
docs/                     AUDIT_FINDINGS.md, DEVELOPMENT_PLAN.md
```

## Commands

```bash
# Backend (port 5000)
cd aurelia-travel-backend
npm install
npm run dev                        # nodemon; `npm start` = plain node (production)
npm run migrate                    # knex migrate:latest
npm run seed                       # DEV ONLY – seeds password123 accounts
npm run lint
npm test                           # needs .env.test (see .env.test.example): local DB named *test*

# Frontend (port 5173)
cd aurelia-travel-frontend
npm install --legacy-peer-deps     # react-quill needs this
npm run dev
npm run lint
npm run build

# Agent (optional, port 8000), in the travel-Agent-2.0/agent repo
uvicorn app.api.main:app --port 8000
```

Copy `aurelia-travel-backend/.env.example` to `.env`. **Never commit `.env`**, and never print or paste its values. Both repos are **public**, and secrets have leaked through history before (audit SEC-00). Never hardcode a credential, even temporarily.

## Current state: read before changing code

- The audit in [docs/AUDIT_FINDINGS.md](docs/AUDIT_FINDINGS.md) lists known security holes and bugs by ID (`SEC-xx`, `BUG-xx`, `FE-xx`, `DB-xx`, `OPS-xx`).
- [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md) sets the order of work. Follow the phase order. Don't start agent features (Phase 7) before Phases 0–3.
- Backend tests (Jest + Supertest) and CI (`.github/workflows/ci.yml`) exist. Every fix needs a regression test that fails on the old code.
- Read settings through `require('../../config/env')`, never `process.env` directly.

## Conventions

- **Branches:** `feature/*`, `fix/<finding-id>-*` and `chore/*` branch from `dev` and go back by PR. Never commit directly to `dev` or `main`.
- **Commits:** Conventional Commits, naming the finding ID, e.g. `fix(auth): ignore client role on register (SEC-01)`.
- **Auth:** the JWT lives in an httpOnly cookie named `token`. `req.user` is `{ userId, email, role }`. Roles are exactly `'user'`, `'hotel_manager'` and `'admin'`. Do not invent variants like `'HotelManager'`.
- **Authorization:** every mutation of a hotel, room, booking or review must check ownership on the server (`hotel.manager_id === req.user.userId` or admin). Frontend role checks are UX only.
- **Never trust client-controlled** `role`, `status`, `payment_status`, `hotel_id` on updates, or prices. Compute them on the server and use allow-lists for updatable fields.
- **Express routes:** declare static paths (`/mine`, `/amenities`) **before** `/:id`.
- **DB changes:** always add a new migration (`npx knex migrate:make <name>`). Never edit a migration that has already run. Write a working `down()`. Multi-table writes go in `knex.transaction`.
- **Inventory:** `room_availability` (one row per room per date) is the source of truth for bookable stock.
- **Money:** `DECIMAL` columns are cast to JS numbers by `knexfile.js` `typeCast`. Room prices are stored in `HOTEL_PRICE_CURRENCY` (USD by default). The frontend converts for display through `CurrencyContext`.
- **Frontend HTTP:** always import `api` from `src/services/api.js`. No hardcoded `http://localhost:5000`, no `localStorage` tokens.
- **Config:** no hardcoded URLs or secrets. Add new env vars to `.env.example` with a comment.
- **Errors:** log details on the server and return a generic message. Don't send `err.message` or `err.stack` to clients in new code.
- **Responses:** new endpoints return `{ success: true, data }` or `{ success: false, message }`.

## Gotchas

- `app.js` applies `verifyToken` to the whole `/api/bookings` router, so the guest booking routes are unreachable (BUG-02).
- `socket.js` exports only `init` and `getIO`. The `notifyUser` and `emitToUser` imports elsewhere are undefined (BUG-01).
- Some timestamped migrations are intentional no-op stubs (DB-01). Never delete or rename an applied migration, and **never reset `knex_migrations` on a live DB** (DB-06).
- The test suite rebuilds the schema. `tests/helpers/guardTestDb.js` blocks non-local or non-`*test*` databases. Don't weaken it.
- The DB may be TiDB Serverless. The pool `min` must stay 0, and MySQL `EVENT`s are not available, so schedule jobs from Node.
