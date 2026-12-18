# Aurelia Travel: Development Plan

**Created:** 2026-12-14
**Based on:** [AUDIT_FINDINGS.md](AUDIT_FINDINGS.md). IDs like `SEC-01` refer to that file.

This plan fixes the problems found in the audit in a safe order, sets up a professional workflow (branches, PRs, tests, CI), and only then returns to feature work (the travel agent).

**Order of work:**
1. Build the safety net: CI, a test harness, and a clean migration chain.
2. Close the critical security holes.
3. Fix broken features.
4. Make bookings and inventory correct.
5. Harden the backend.
6. Clean up the frontend.
7. Deploy.
8. Build the agent integration.

> **Before anything else: SEC-00 (credential rotation).** This is maintainer action, not code. Rotate every credential that has ever been committed (database, JWT secret, cache and third-party API keys), restrict database network access, and review it for unexpected changes. Track the details privately.

---

## Working agreement (applies to every phase)

### Branches
| Branch | Purpose | Rules |
|---|---|---|
| `main` | Production. Deploys automatically. | Only updated by a release PR from `dev`. Protected. |
| `dev` | Integration and the default branch. | Only updated through PRs. Protected. CI must pass. |
| `feature/<short-name>` | New features | Branch from `dev`, PR back to `dev` |
| `fix/<id>-<short-name>` | Bug or security fixes, e.g. `fix/sec-01-register-role` | Branch from `dev`, PR back to `dev` |
| `chore/<short-name>` | Tooling, CI, deps, docs | Branch from `dev`, PR back to `dev` |

- Keep each PR small: **one finding, or one closely related group, per PR**.
- Merge by squash, so each PR becomes one commit on `dev`.
- Delete branches after merge. The repo currently has about 15 stale branches; archive or delete the ones that are fully merged.

### Commits: [Conventional Commits](https://www.conventionalcommits.org/)
```
fix(auth): ignore client-supplied role on register (SEC-01)
feat(booking): release inventory on cancellation (BUG-07)
chore(ci): add pull-request CI workflow
test(users): cover profile read authorization (SEC-02)
```
Types: `feat`, `fix`, `test`, `refactor`, `chore`, `docs`, `ci`, `perf`.

### Definition of Done (every PR)
- [ ] The finding ID is in the PR title and the description says what changed and why.
- [ ] Bug or security fix: a **regression test** that fails before the fix and passes after.
- [ ] CI is green (lint, tests, build).
- [ ] No new hardcoded URLs or secrets. New config goes in `.env.example`.
- [ ] Schema change: a **new** migration (never edit one that has already run) with a working `down()`.
- [ ] Reviewed by at least one teammate.
- [ ] The audit file is updated: mark the finding `✅ Fixed in #<PR>`.

---

## Phase 0: Foundation and safety net

**Goal:** every later change is tested and checked automatically. No behaviour changes in this phase.

| # | Task | Findings |
|---|---|---|
| 0.1 | Pin the Node version: add `.nvmrc` (`22`, the current LTS) and an `"engines"` field in both `package.json` files. | OPS-07 |
| 0.2 | Complete `.env.example`: add `SMTP_USER`, `SMTP_PASS`, `GOOGLE_CLIENT_ID`, `CLOUDINARY_*`, `JWT_EXPIRES_IN`, `NODE_ENV`, `FRONTEND_URL`, `API_PUBLIC_URL`, with a comment on each. | BUG-15 |
| 0.3 | Add a config module (`config/env.js`). It reads and validates all env vars once at startup and **exits** if a required var like `JWT_SECRET` is missing. Every other file imports from it instead of reading `process.env`. | SEC-08, OPS-03 |
| 0.4 | Backend tooling: ESLint (flat config) and Prettier. Add scripts: `"start": "node server.js"`, `"dev": "nodemon server.js"`, `"lint"`, `"test"`, `"migrate"`, `"seed"`. | OPS-02 |
| 0.5 | Test harness: **Jest + Supertest**. Split `server.js` into `app.js` (builds the Express app) and `server.js` (listens), so tests can import the app without opening a port. Add a `test` environment to `knexfile.js` that uses its own database. | OPS-01 |
| 0.6 | **Repair the migration chain** (carefully, see [Migration repair procedure](#migration-repair-procedure)). Fix the `db/` vs `DB/` path. | DB-01, DB-02, DB-03 |
| 0.7 | Remove unused dependencies (`twilio`, `sequelize`, `sequelize-cli`, `bullmq`, `rate-limit-redis`, `bcryptjs`, `crypto`) and `config/config.json`. Run `npm audit` and fix high-severity issues. | OPS-02, DB-04 |
| 0.8 | **Add CI** (see [CI design](#ci-design)) and turn on branch protection for `dev` and `main`. | OPS-01 |
| 0.9 | Write the first **smoke tests**: `GET /health` (new endpoint), register, then login, then `/auth/me`, and a public hotel list. | OPS-01, OPS-03 |
| 0.9b | Stop tracking `node_modules` (`git rm -r --cached`). The files stay on disk. | OPS-10 |
| 0.10 | Repo hygiene: move course reports to `docs/academic/` (or out of the repo), delete `database.txt`, the root `crawler.js`, `Sourse/`, the `.lnk` shortcut and the outdated `*Structure.txt` files. Rewrite the README with an accurate stack and setup steps. Add `.github/pull_request_template.md`. | OPS-05, OPS-06 |

**Exit criteria:** opening a PR runs CI automatically, a fresh MySQL database migrates cleanly from zero, and smoke tests pass.

**Status (2026-12-14), branch `chore/phase-0-foundation`:** 0.1–0.10 done locally, except 0.8 branch protection, which needs a repo admin on GitHub. All CI steps were verified locally (lint, migrate, rollback, 15 tests, audit). The `no-undef` lint rule found 3 crash bugs (BUG-06, BUG-20), which are fixed with regression tests. Still to do: push the branch, open the PR, and turn on branch protection.

---

## Phase 1: Critical security fixes

**Goal:** no known way to escalate privileges, take over an account, or get free bookings.
Write the attack as a failing test first, then fix it.

| # | Task | Findings |
|---|---|---|
| 1.1 | `register`: always create `role: 'user'`. Only admins create other roles (through `/platform/users`). | SEC-01 |
| 1.2 | User reads: `/users/me` returns the current user. `/users/:id` is admin-only. Every user response goes through a `toPublicUser()` serializer that removes `password`, `reset_otp*`, `two_factor_secret` and `verification_token`. | SEC-02, BUG-05 |
| 1.3 | Remove the `'secret'` fallback everywhere and use the config module (0.3). Use `JWT_EXPIRES_IN`. Move token signing into one helper (`issueSession(res, user)`) so cookie options are set in one place: `secure` in production, `sameSite: 'lax'`. | SEC-08, SEC-15 |
| 1.4 | Password reset: check the expiry in `resetPassword`. Generate the OTP with `crypto.randomInt`. Store a **hash** of the OTP. Allow at most 5 attempts, then invalidate it. Apply a strict rate limit to `/auth/forgot-password`, `/verify-reset-code` and `/reset-password`. Return the same response whether or not the email exists. | SEC-06, SEC-17 |
| 1.5 | 2FA: after the password check, `login` issues a short-lived (5 min) signed **pre-auth token**. `verify-2fa-login` requires that token plus the TOTP, and checks `is_two_factor_enabled`. | SEC-07 |
| 1.6 | Hotel update: owner-or-admin check. Managers can't set `is_active` or `is_featured`; only the platform admin endpoints can. | SEC-04 |
| 1.7 | Room update: allow-list the editable fields. Never allow `hotel_id`. | SEC-10 |
| 1.8 | Bookings: the server decides the status. The client can't send `status` or mark a booking paid. Until a real payment provider exists, only `pay on arrival` is supported, or a clearly labelled **test/mock** mode that is turned off in production. Remove the open `PUT /bookings/guest/:id/confirm`, or replace it with a signed, single-use confirmation token. | SEC-03, SEC-09 |
| 1.9 | Socket.io authentication: verify the JWT cookie in `io.use()` middleware and join the user's own room automatically from the token. Remove the client-driven `register_user`, `send_message` and `send_notification` events (the server emits; clients only listen). Use `FRONTEND_URL` for CORS. | SEC-05 |
| 1.10 | Reviews: take `hotel_id` from the booking. Require the booking to be `completed` and owned by the caller. Validate rating 1–5. `replyToReview` must check that the manager owns the hotel. | SEC-11 |
| 1.11 | `GET /bookings/hotel/:hotelId`: owner-or-admin check. | SEC-12 |
| 1.12 | Uploads: multer `limits.fileSize` (e.g. 5 MB) and a `fileFilter` that only allows `image/jpeg`, `image/png` and `image/webp`. Set `resource_type: 'image'`. | SEC-13 |
| 1.13 | Decide on manager onboarding (SEC-14): either keep self-service but require a verified email, or create a `pending_manager` approval flow handled by the super admin. | SEC-14 |

**Exit criteria:** every Critical and High `SEC-*` finding is fixed, each with a regression test.

**Status (2026-12-15), branch `fix/phase-1-security`:** 1.1–1.12 done, each with a regression test that fails on the old code (83 backend tests). 1.13 (SEC-14) has the interim fix: self-upgrade requires a verified email. A super-admin approval flow is still a product decision. Booking decisions taken here:
- No payment provider exists yet, so every booking is created `pending` and unpaid.
- The guest's or user's "confirm" step moves it to `confirmed`.
- Only the hotel sets `completed`.
- Guest confirmation uses a single-use cookie token.

Open from the audit and moved to later phases:
- BUG-21 (traveller dashboard 500) and inventory release on cancel (BUG-07) → Phase 2/3.
- SEC-21 (constant-time agent key) → Phase 7.
- SEC-00 needs credential rotation by the repo owner.

---

## Phase 2: Fix broken features

| # | Task | Findings |
|---|---|---|
| 2.1 | `socket.js`: export `emitToUser(userId, event, payload)` and `notifyUser(userId, notification)`. Write a test that sending a chat message returns 200 and emits an event. | BUG-01 |
| 2.2 | Move `verifyToken` from `server.js` onto the individual booking routes. Add an `optionalAuth` middleware for the guest booking route. | BUG-02 |
| 2.3 | Route order: declare static paths (`/mine`, `/amenities`) before `/:id`. Add a route test for each. | BUG-03 |
| 2.4 | Use role constants (`ROLES.ADMIN`, `ROLES.MANAGER`, `ROLES.USER`) everywhere instead of string literals. This fixes `'HotelManager'`. | BUG-04 |
| 2.5 | `updateUser` and `deleteUser`: load the old record, write a correct audit log, and let admins change `role` and `is_active` through the platform endpoint only. | BUG-06 |
| 2.6 | Manager bookings: `leftJoin('users')` and fall back to the `guest_*` columns for guest bookings. | BUG-09 |
| 2.7 | `createBooking`: validate `room_count` (1–10) and dates. Send notifications in the background *after* the response, with their own error handling. | BUG-10 |
| 2.8 | Remove the duplicated registration notification block. | BUG-12 |
| 2.9 | Google auth: generate a unique username, check `is_active`, and handle `password = NULL` in `login` (return "Use Google sign-in"). | BUG-13 |
| 2.10 | Replace every hardcoded URL with `FRONTEND_URL` or `API_PUBLIC_URL`. The email verify link should point to a frontend page that calls the API. | BUG-16 |
| 2.11 | Fix the notification links to non-existent routes. Decide whether to finish phone verification with Twilio or remove the columns (with a new migration). | BUG-17, BUG-18 |

**Exit criteria:** guest checkout, manager rooms, support tickets, live chat and live notifications all work end to end, and each is covered by an API test.

**Status (2026-12-15), branch `fix/phase-2-broken-features` (stacked on Phase 1):** 2.1–2.10 done, each with API tests (127 backend tests). The exit criteria are met at API level.

Done in Phase 1: 2.1, 2.2, 2.6 and 2.7.

Changes from the plan:
- **2.9:** the email verify link stays an API link that redirects to `FRONTEND_URL`. A dedicated frontend page wasn't needed.
- **2.11 (BUG-18):** links now point to `/admin`. The manager support page is missing (FE-08, Phase 5).

Found and fixed along the way:
- BUG-22: notification links were never stored.
- Self password changes now need the current password.
- The platform user endpoint no longer writes the raw request body.
- SEC-21.

Open: **BUG-17 needs a decision.** Either finish phone verification with an SMS provider, or remove the unused columns with a new migration.

---

## Phase 3: Booking and inventory integrity

This is the core of the business. Draw the booking state diagram first and get the team to agree on it:

```
pending ──(payment ok / pay-on-arrival accepted)──► confirmed ──► checked_in ──► completed
   │                                                    │
   └──(expires after 30 min / user cancels)──► cancelled ◄┘ (cancel within policy → inventory restored)
```

| # | Task | Findings |
|---|---|---|
| 3.1 | One `bookingService` that owns every status transition. It validates allowed transitions and **restores `room_availability` in the same transaction** whenever a booking leaves an inventory-holding state. | BUG-07 |
| 3.2 | Expire stale `pending` bookings. Add an `expires_at` column (new migration) and a cleanup job every 5 minutes that cancels and releases them. | BUG-07 |
| 3.3 | Rolling inventory: a daily job tops `room_availability` up to 365 days ahead for every active room. Changing `total_quantity` adjusts future rows. `createRoom` runs in a single transaction. | BUG-08 |
| 3.4 | Soft-delete hotels and rooms (`is_active = false`) instead of hard delete. Block it if future confirmed bookings exist. | BUG-11 |
| 3.5 | Make `room_availability` the single source of truth. The agent availability endpoint reads from it. | BUG-14 |
| 3.6 | Delete the dead `handlePaymentSuccess` and `confirmBookingPayment` code, or rewrite it on top of 3.1. | BUG-07 |
| 3.7 | Commission payments: record per hotel. Mark them `paid` only after the payment is verified, or as "manual, confirmed by admin". | SEC-19 |
| 3.8 | Concurrency test: 10 parallel bookings for the last available room should give exactly 1 success. | — |
| 3.9 | *(Optional, larger)* Integrate a real payment provider in test mode (Stripe or PayHere for LKR), confirmed by webhook. | SEC-03 |

**Exit criteria:** inventory always equals capacity minus active bookings, and that is proven by tests that cover create, cancel, expire and concurrent booking.

---

## Phase 4: Backend hardening and consistency

| # | Task | Findings |
|---|---|---|
| 4.1 | Request validation with **zod** (or Joi) for every route body, params and query. Add a `validate(schema)` middleware. | OPS-03 |
| 4.2 | A central error handler with an `AppError` class. Clients get `{ success: false, message }`, and the details go to the logs only. Remove `err.message` and `err.stack` from responses. | SEC-16, OPS-03 |
| 4.3 | One response shape: `{ success: true, data, meta? }`. Migrate endpoints gradually and update the frontend callers in the same PR. | OPS-04 |
| 4.4 | Add `helmet`, `express.json({ limit: '1mb' })`, real rate limits (auth: 10 per 15 min per IP, general: 300 per minute), and require auth (plus a per-user limit) on `/smart-plan/generate`. | SEC-18, SEC-22 |
| 4.5 | Structured logging with **pino** and a request ID. Replace the ad-hoc `console.log` calls. | OPS-03 |
| 4.6 | Graceful shutdown: close the HTTP server, Socket.io and the Knex pool on SIGTERM. | OPS-03 |
| 4.7 | Pagination (`?page=&limit=`) on all list endpoints. Fix the N+1 image queries with one `whereIn` query. | DB-05 |
| 4.8 | Remove the duplicate wallet routes and the unused middleware. Tidy route registration in `app.js`. | OPS-08 |
| 4.9 | Compare the agent key in constant time. | SEC-21 |
| 4.10 | Make the seeders dev-only: refuse to run when `NODE_ENV=production`, and read the admin password from env. | SEC-20 |

---

## Phase 5: Frontend quality

| # | Task | Findings |
|---|---|---|
| 5.1 | Fix the rules-of-hooks violation in `BookingConfirmation.jsx`: hooks first, early return after. | FE-01 |
| 5.2 | Fix the use-before-declare and refs-during-render errors. | FE-02 |
| 5.3 | Route **every** HTTP call through `services/api.js`. Delete the `localStorage` token code. Add an ESLint `no-restricted-syntax` rule that bans `'http://localhost` strings. | FE-03 |
| 5.4 | Bring ESLint to **0 errors**, then make lint blocking in CI. | FE-05 |
| 5.5 | Lazy-load routes with `React.lazy` (at least `/admin/*` and `/superAdmin/*`), aiming for an initial chunk under 500 kB. | FE-06 |
| 5.6 | Add an error boundary, a 404 page, and a global handler for 401 responses (redirect to `/auth`). | — |
| 5.7 | Add Vitest and React Testing Library for key components (wizard steps, booking form). Turn the existing Playwright crawler in `evaluator/` into a small **e2e smoke suite**. | OPS-01 |
| 5.8 | Remove mock data (`AdminDashboard.jsx` mock role, `data/mockHotels.js` if unused). | FE-07 |

---

## Phase 6: Deployment

| # | Task | Findings |
|---|---|---|
| 6.1 | Environments: `development` (local MySQL), `staging`, and `production` (TiDB), each with its own `.env` and secrets in the hosting provider. | — |
| 6.2 | Host the backend on a Node host such as Render, Railway or a VPS with PM2. Run `npm run migrate` as a release step, and point the health check at `/health`. | — |
| 6.3 | Frontend: either keep GitHub Pages (set `VITE_API_URL` from a repo variable and add a `404.html` SPA fallback) or move to Netlify or Vercel, which handle SPA rewrites. Set cookies to `SameSite=None; Secure` if the frontend and API run on different domains. | FE-04 |
| 6.4 | CD: deploy staging on merge to `dev`, and production on merge to `main` (manual approval). | — |
| 6.5 | Back up the database before every production migration. | — |

---

## Phase 7: Agent integration (resumed)

These are the ideas we agreed on earlier, now built on the new foundations.

| # | Task |
|---|---|
| 7.1 | An `agent_trip_jobs` table (job_id, user_id, status, request JSON, result JSON, error, expires_at) that replaces the in-memory `jobs` Map. Status reads are scoped to the owner. Clean up hourly from Node (TiDB has no `CREATE EVENT`). |
| 7.2 | A `geocode_cache` table that replaces the in-memory geocode Maps and respects Nominatim's limit of 1 request per second. |
| 7.3 | An agent → Node callback endpoint `POST /api/smart-plan/agent/callback` (agent-key protected), so results are saved even if the user leaves. Polling stays as a fallback. |
| 7.4 | `saved_trips`: add `source` and `agent_job_id`. `trip_items`: allow more item types, plus lat/lng. |
| 7.5 | The `travel-Agent-2.0` repo gets its own CI (`pytest`, `ruff`). A `docker-compose.yml` runs MySQL, the backend and the agent together for local development. |
| 7.6 | A contract test: a fixed agent response JSON goes through `adaptRoute()` and must produce the `days[].items[]` shape the frontend expects. |

**Architecture rules:** the agent never touches MySQL directly, the browser never calls the agent, and Node is the only gateway.

---

## CI design

The file is `.github/workflows/ci.yml`, added in task 0.8. It runs on every PR to `dev` or `main` and on every push to `dev`. The existing `static.yml` (Pages deploy) stays as-is until Phase 6.

```yaml
name: CI

on:
  pull_request:
    branches: [dev, main]
  push:
    branches: [dev]

concurrency:
  group: ci-${{ github.ref }}
  cancel-in-progress: true

jobs:
  backend:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: aurelia-travel-backend
    services:
      mysql:
        image: mysql:8.0
        env:
          MYSQL_ROOT_PASSWORD: root
          MYSQL_DATABASE: aurelia_test
        ports: ["3306:3306"]
        options: >-
          --health-cmd="mysqladmin ping -proot"
          --health-interval=10s --health-timeout=5s --health-retries=10
    env:
      NODE_ENV: test
      DB_HOST: 127.0.0.1
      DB_PORT: 3306
      DB_USER: root
      DB_PASS: root
      DB_NAME: aurelia_test
      JWT_SECRET: ci-only-not-a-real-secret
      FRONTEND_URL: http://localhost:5173
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version-file: .nvmrc
          cache: npm
          cache-dependency-path: aurelia-travel-backend/package-lock.json
      - run: npm ci
      - run: npm run lint
      - run: npx knex migrate:latest --env test   # proves the migration chain works from zero
      - run: npm test -- --ci --coverage

  frontend:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: aurelia-travel-frontend
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version-file: .nvmrc
          cache: npm
          cache-dependency-path: aurelia-travel-frontend/package-lock.json
      - run: npm ci --legacy-peer-deps
      - run: npm run lint
        continue-on-error: true   # remove in Phase 5.4 when lint reaches 0 errors
      - run: npm run build
        env:
          VITE_API_URL: https://api.example.invalid/api

  security:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - uses: gitleaks/gitleaks-action@v2      # blocks committed secrets
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
      - run: cd aurelia-travel-backend && npm audit --audit-level=high --omit=dev
        continue-on-error: true   # report-only at first
```

Also add:
- **Branch protection** on `dev` and `main`: require the `backend` and `frontend` checks to pass, require 1 approving review, and block force-pushes.
- **Dependabot** (`.github/dependabot.yml`): weekly npm updates for both apps and monthly GitHub Actions updates.

---

## Migration repair procedure

The live database already has rows in `knex_migrations`. If a recorded migration file is deleted or renamed, Knex refuses to run ("corrupt migration directory"). Steps:

1. **Back up** the database (`mysqldump`, or a TiDB export).
2. Run `SELECT name FROM knex_migrations ORDER BY id;` on every database in use (each developer's local DB and TiDB).
3. For each duplicate pair, keep the file that is recorded as run. If both are recorded, keep both names but empty the later one (an `up()` that does nothing, with a comment) so history stays intact.
4. Make the `07_notifications_system` `down()` a no-op, because `03_` owns that table.
5. Rename the extensionless file to `.js` only if it was never recorded.
6. From now on, create every new migration with `npx knex migrate:make <name>` so it gets a timestamp.
7. Prove the result: CI runs `migrate:latest` on an empty MySQL database (see the backend job).

**Status (2026-12-14):** done in Phase 0 with the low-risk path. No recorded migration was renamed or deleted, and a fresh migrate, a full rollback and a re-migrate were verified on an empty MySQL 8.4.

> ⚠️ **Never reset or edit `knex_migrations` on a live database.** Until Phase 0, migration 01 dropped every table in `up()` (DB-06). Any old checkout of the repo still has that code, so with an older branch a reset would wipe all data.

---

## Suggested sprint breakdown

| Sprint (1 week) | Scope |
|---|---|
| 1 | Phase 0 (foundation, CI, migration repair) |
| 2 | Phase 1 (security). Done when every Critical and High SEC finding is closed. |
| 3 | Phase 2 (broken features) and the start of Phase 3 |
| 4 | Phase 3 (booking integrity) |
| 5 | Phases 4 and 5 (hardening and frontend) |
| 6 | Phase 6 (deploy), then Phase 7 (agent) |

Track each task as a GitHub Issue labelled with its finding ID and phase (`phase:0`, `security`, `bug`, …), and group them in a GitHub Project board.
