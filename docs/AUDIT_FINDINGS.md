# Aurelia Travel: Code Audit Findings

**Audit date:** 2026-12-14
**Branch audited:** `feature/agent-integration` (commit `ad870ad`)
**Scope:** `aurelia-travel-backend/` (all routes, controllers, models, middleware, migrations, seeders), `aurelia-travel-frontend/` (lint + build + targeted review), repo tooling and CI.

Every finding has an ID. [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) refers to these IDs, and commits and PRs should reference them too, for example `fix(auth): ignore role on register (SEC-01)`.

**Severity scale**

| Level | Meaning |
|---|---|
| **Critical** | Exploitable now: account takeover, privilege escalation, free bookings. Fix before any public deployment. |
| **High** | Serious security weakness, or a core feature that is broken for real users. |
| **Medium** | Wrong behaviour in edge cases, data integrity risk, or a weak default. |
| **Low** | Code quality, maintainability, or cleanup. |

**Health snapshot**

| Check | Result |
|---|---|
| Backend syntax (`node --check`, all files) | Pass |
| Backend tests | **None existed** → Phase 0: Jest + Supertest, 15 tests |
| Backend lint | **Not configured** → Phase 0: ESLint, 0 errors (found 3 crash bugs) |
| Frontend `vite build` | Pass, but a single 1.5 MB JS chunk (429 kB gzip) |
| Frontend `eslint .` | **107 errors** in 43 files (80 unused vars, 9 set-state-in-effect, 2 rules-of-hooks, 5 use-before-declare) |
| CI on pull requests | **None** → Phase 0: `.github/workflows/ci.yml` |

---

## 0. Credential hygiene

| ID | Sev | Finding | Where |
|---|---|---|---|
| SEC-00 | **Critical** | Credentials and API keys were committed to git history in the past (environment files and hardcoded service passwords), in this repo and in the agent repo. Deleting a file does not remove it from history, so **every credential that ever appeared in a commit must be treated as compromised and rotated** at its provider. Rotation is tracked privately by the maintainers. Never discuss specific values or commits in public issues. | git history |

**Standing rule:** rotate first, then (optionally) purge history with `git filter-repo`. CI now runs gitleaks on every push and PR so new leaks are blocked.

## 1. Security

| ID | Sev | Finding | Where |
|---|---|---|---|
| SEC-01 | **Critical** | `register` saves `role` from the request body, so anyone can create an `admin` account with one request. | [authController.js:76](../aurelia-travel-backend/API/controllers/authController.js#L76) |
| SEC-02 | **Critical** | `GET /api/users/:id` returns any user's full row to any logged-in user. That row includes `reset_otp`, `two_factor_secret` and `verification_token` (only `password` is removed), which means account takeover: request a reset, then read the OTP. | [userController.js:8](../aurelia-travel-backend/API/controllers/userController.js#L8), [userRoutes.js](../aurelia-travel-backend/API/routes/userRoutes.js) |
| SEC-03 | **Critical** | Booking status and payment are trusted from the client. `status` defaults to `'confirmed'` from `req.body`, and any non-empty `payment_token` string marks the booking `payment_status: 'paid'` and records a "succeeded" transaction. No payment provider is ever called. | [bookingController.js:48](../aurelia-travel-backend/API/controllers/bookingController.js#L48), [bookingModel.js:59-84](../aurelia-travel-backend/API/models/bookingModel.js#L59-L84) |
| SEC-04 | **Critical** | `PUT /api/hotels/:id` has no ownership check. Any hotel manager can edit any hotel, including `is_active` and `is_featured`, which bypasses admin approval. | [hotelController.js:155](../aurelia-travel-backend/API/controllers/hotelController.js#L155) |
| SEC-05 | **Critical** | Socket.io has no authentication. Any client can `register_user` with any user ID and receive that user's messages and notifications, and can `send_message` or `send_notification` to anyone. CORS is also hardcoded. | [socket.js:17-30](../aurelia-travel-backend/API/socket.js#L17-L30) |
| SEC-06 | **Critical** | Password reset can be brute-forced. `resetPassword` never checks `reset_otp_expiry`, there is no attempt counter, the 6-digit OTP comes from `Math.random()`, and the auth rate limit is 1000 requests per 15 minutes. | [authController.js:393](../aurelia-travel-backend/API/controllers/authController.js#L393), [:428](../aurelia-travel-backend/API/controllers/authController.js#L428), [rateLimiter.js:6](../aurelia-travel-backend/API/middleware/rateLimiter.js#L6) |
| SEC-07 | High | 2FA login (`/verify-2fa-login`) needs only email and TOTP, with no proof that the password step passed. 2FA therefore replaces the password instead of adding to it. It also doesn't check `is_two_factor_enabled`. | [authController.js:331](../aurelia-travel-backend/API/controllers/authController.js#L331) |
| SEC-08 | High | JWT secret falls back to the literal `'secret'` in 5 places. If the env var is missing, anyone can forge tokens. ✅ Fixed in Phase 0 (config/env.js validates the secret at boot; jwt.verify pinned to HS256). | [authMiddleware.js:19](../aurelia-travel-backend/API/middleware/authMiddleware.js#L19), [authController.js:166](../aurelia-travel-backend/API/controllers/authController.js#L166), [:250](../aurelia-travel-backend/API/controllers/authController.js#L250), [:348](../aurelia-travel-backend/API/controllers/authController.js#L348), [userController.js:127](../aurelia-travel-backend/API/controllers/userController.js#L127) |
| SEC-09 | High | `PUT /bookings/guest/:id/confirm` lets any caller mark **any** booking as `completed` by ID. | [bookingController.js:223](../aurelia-travel-backend/API/controllers/bookingController.js#L223) |
| SEC-10 | High | `updateRoom` writes `...req.body` straight into the database (mass assignment). A manager can move a room to another hotel (`hotel_id`) or set any column. | [roomController.js:124](../aurelia-travel-backend/API/controllers/roomController.js#L124) |
| SEC-11 | High | Reviews can be written for any hotel. `hotel_id` comes from the body instead of the booking, the booking's status isn't checked (that check is commented out), and `rating` isn't range-checked. `replyToReview` has no ownership check, so any manager can reply on any hotel. | [reviewController.js:8](../aurelia-travel-backend/API/controllers/reviewController.js#L8), [reviewModel.js:46](../aurelia-travel-backend/API/models/reviewModel.js#L46) |
| SEC-12 | High | `GET /bookings/hotel/:hotelId` lets any manager read any hotel's bookings, including guest PII. | [bookingController.js:218](../aurelia-travel-backend/API/controllers/bookingController.js#L218) |
| SEC-13 | High | Uploads have no size limit and no file-type filter. Multer keeps files in memory, so a large file can exhaust memory, and `resource_type: 'auto'` accepts any file (HTML or SVG hosted on your Cloudinary). | [API/config/cloudinary.js:13](../aurelia-travel-backend/API/config/cloudinary.js#L13) |
| SEC-14 | High | Any user can make themselves a `hotel_manager` with no review (`PUT /users/upgrade-to-manager`). Confirm this is intended. If it is, at least require a verified email. | [userController.js:119](../aurelia-travel-backend/API/controllers/userController.js#L119) |
| SEC-15 | Medium | Session problems: the role is baked into the JWT for 24h or 7 days, so deactivated or demoted users keep access. Cookies use `secure: false` and inconsistent `sameSite` (lax vs strict). `JWT_EXPIRES_IN` is ignored. | [authController.js:170](../aurelia-travel-backend/API/controllers/authController.js#L170), [authMiddleware.js](../aurelia-travel-backend/API/middleware/authMiddleware.js) |
| SEC-16 | Medium | Internal errors leak to clients: `err.message` in almost every handler, and `err.stack` in the wallet handler. | [walletController.js:50](../aurelia-travel-backend/API/controllers/walletController.js#L50) |
| SEC-17 | Medium | `forgot-password` returns 404 for unknown emails, which lets anyone check which emails have accounts. | [authController.js:389](../aurelia-travel-backend/API/controllers/authController.js#L389) |
| SEC-18 | Medium | `POST /smart-plan/generate` needs no login, and it calls paid LLM APIs. That is a cost-abuse risk. | [smartPlanRoutes.js:8](../aurelia-travel-backend/API/routes/smartPlanRoutes.js#L8) |
| SEC-19 | Medium | "Pay commission" marks commissions `paid` with no payment, takes the transaction ID from the client, and records everything against the manager's first hotel only. | [financeModel.js:51](../aurelia-travel-backend/API/models/financeModel.js#L51) |
| SEC-20 | Medium | The seeder creates `admin@aurelia.com` and other accounts with password `password123`. Seeds must never run against a shared or production DB. | [02_seed_users.js:31](../aurelia-travel-backend/DB/seeders/02_seed_users.js#L31) |
| SEC-21 | Low | The agent key comparison is not constant-time (`!==`). Use `crypto.timingSafeEqual`. | [agentKeyMiddleware.js:15](../aurelia-travel-backend/API/middleware/agentKeyMiddleware.js#L15) |
| SEC-22 | Low | No `helmet` security headers. No request body size limit on `express.json()`. | [server.js](../aurelia-travel-backend/server.js) |

## 2. Functional bugs (backend)

| ID | Sev | Finding | Where |
|---|---|---|---|
| BUG-01 | High | **Real-time is broken.** `notificationController` imports `notifyUser` and `chatController` imports `emitToUser`, but `socket.js` exports only `init` and `getIO`. Notifications never arrive live. Every chat send throws (500) after the message is already saved. | [notificationController.js:4](../aurelia-travel-backend/API/controllers/notificationController.js#L4), [chatController.js:3](../aurelia-travel-backend/API/controllers/chatController.js#L3), [socket.js](../aurelia-travel-backend/API/socket.js) |
| BUG-02 | High | **Guest checkout always fails (401).** `server.js` puts `verifyToken` on the whole `/api/bookings` router, so `/bookings/guest` can never be reached without logging in. The frontend relies on it. | [server.js:81](../aurelia-travel-backend/server.js#L81), [BookingConfirmation.jsx:124](../aurelia-travel-frontend/src/pages/BookingConfirmation.jsx#L124) |
| BUG-03 | High | **Shadowed routes.** `GET /rooms/mine` is declared after `/rooms/:id`, so it returns "Room not found", which breaks the manager rooms dashboard. `GET /hotels/amenities` is shadowed by `/hotels/:id` in the same way. | [roomRoutes.js:12](../aurelia-travel-backend/API/routes/roomRoutes.js#L12), [hotelRoutes.js:30](../aurelia-travel-backend/API/routes/hotelRoutes.js#L30), [DashboardRooms.jsx:100](../aurelia-travel-frontend/src/pages/admin/DashboardRooms.jsx#L100) |
| BUG-04 | High | CRM manager routes check role `'HotelManager'`, but the real role is `'hotel_manager'`. Managers get 403 on support tickets. | [crmRoutes.js:11-12](../aurelia-travel-backend/API/routes/crmRoutes.js#L11-L12) |
| BUG-05 | High | `GET /api/users/me` calls `getUserById` with `req.params.id` undefined, so it always fails. | [userRoutes.js](../aurelia-travel-backend/API/routes/userRoutes.js), [userController.js:10](../aurelia-travel-backend/API/controllers/userController.js#L10) |
| BUG-06 | High | `updateUser` refers to an undefined `oldUser`, so the audit log never writes, and an admin can't change `role` or `is_active` (fields are read but ignored). `deleteUser` refers to an undefined `user` after soft-deleting, so it returns 500 even though the delete worked. ✅ Fixed in Phase 0 (undefined variables; regression tests in tests/admin.test.js). Admin role/is_active editing is still Phase 2. | [userController.js:47](../aurelia-travel-backend/API/controllers/userController.js#L47), [:162](../aurelia-travel-backend/API/controllers/userController.js#L162) |
| BUG-07 | High | **Inventory leaks.** Cancelling or deleting a booking never restores `room_availability`. "Incomplete" (pending) bookings hold rooms forever. `confirmBookingPayment` decrements a different column (`rooms.available_quantity`) and is never routed (dead code). | [bookingModel.js:141](../aurelia-travel-backend/API/models/bookingModel.js#L141), [:153](../aurelia-travel-backend/API/models/bookingModel.js#L153) |
| BUG-08 | High | Inventory is generated for only 365 days after a room is created and never extended, so a room becomes unbookable a year later. `createRoom` is not transactional, so a failure partway through leaves a room with no inventory. Changing `total_quantity` doesn't update availability. | [roomModel.js:27-70](../aurelia-travel-backend/API/models/roomModel.js#L27-L70) |
| BUG-09 | Medium | The manager reservations list uses an inner join on `users`, so **guest bookings (null user) never show up** for the hotel. | [bookingModel.js:112](../aurelia-travel-backend/API/models/bookingModel.js#L112) |
| BUG-10 | Medium | `createBooking` sends the 201 response and *then* awaits notifications. If they fail, the catch block calls `res.status()` again ("headers already sent"). `room_count` isn't validated: 0 or a negative number gives a zero or negative price. | [bookingController.js:85-118](../aurelia-travel-backend/API/controllers/bookingController.js#L85-L118) |
| BUG-11 | Medium | Deleting a hotel or room that has bookings fails with an FK error (bookings use `RESTRICT`), which surfaces as a 500. Use soft delete (`is_active = false`). | [hotelModel.js:176](../aurelia-travel-backend/API/models/hotelModel.js#L176), [03_bookings_crm.js:15-16](../aurelia-travel-backend/DB/migrations/03_bookings_crm.js#L15-L16) |
| BUG-12 | Medium | Registration fires the admin and welcome notifications **twice** (the block is duplicated). | [authController.js:87-120](../aurelia-travel-backend/API/controllers/authController.js#L87-L120) |
| BUG-13 | Medium | Google users have `password = NULL`, so a normal login attempt with their email throws in `bcrypt.compare` (500). Google signup uses `given_name` as the username, which collides on common names. Google login skips the `is_active` check. | [authController.js:147](../aurelia-travel-backend/API/controllers/authController.js#L147), [:236](../aurelia-travel-backend/API/controllers/authController.js#L236) |
| BUG-19 | High | **New Google sign-ups always fail.** `users.password` is `NOT NULL` (01 migration, never altered), but `googleLogin` inserts users without a password. The DB error is caught and reported as "Invalid Google Token". Needs a new migration that makes `password` nullable, plus BUG-13. | [01_identity_properties.js](../aurelia-travel-backend/DB/migrations/01_identity_properties.js), [authController.js:234](../aurelia-travel-backend/API/controllers/authController.js#L234) |
| BUG-20 | Medium | `updateHotelStatus` (super admin approve/deactivate) used undefined `id`/`is_active` after responding, so the manager was **never notified** and an unhandled error was logged. ✅ Fixed in Phase 0 (found by ESLint `no-undef`). | [platformController.js](../aurelia-travel-backend/API/controllers/platformController.js) |
| BUG-14 | Medium | Two sources of truth for availability. The booking engine uses `room_availability`, but the agent availability endpoint recomputes from `bookings`. They will disagree. | [agentController.js:347](../aurelia-travel-backend/API/controllers/agentController.js#L347) |
| BUG-15 | Medium | Missing config. `SMTP_USER`, `SMTP_PASS` and `GOOGLE_CLIENT_ID` are read by the code but are in neither `.env` nor `.env.example`, so verification and reset emails and Google login can't work. `CLOUDINARY_*`, `JWT_EXPIRES_IN` and `NODE_ENV` are missing from `.env.example`. | [emailService.js:8](../aurelia-travel-backend/API/services/emailService.js#L8), [.env.example](../aurelia-travel-backend/.env.example) |
| BUG-16 | Medium | Hardcoded `localhost` URLs in the backend: CORS, Socket.io CORS, the email verify link (points at the API port), and post-verification redirects. Nothing works outside a dev machine. | [server.js:25](../aurelia-travel-backend/server.js#L25), [socket.js](../aurelia-travel-backend/API/socket.js), [emailService.js:15](../aurelia-travel-backend/API/services/emailService.js#L15), [authController.js:26-37](../aurelia-travel-backend/API/controllers/authController.js#L26-L37) |
| BUG-17 | Low | Phone verification columns exist, but Twilio is never used. The feature is half-built. | migrations `*_add_phone_verification_to_users*` |
| BUG-18 | Low | Notifications on `createTicket` link to `/admin/support`, which is not a frontend route. | [crmController.js:33](../aurelia-travel-backend/API/controllers/crmController.js#L33) |

## 3. Frontend

| ID | Sev | Finding | Where |
|---|---|---|---|
| FE-01 | High | `useState` and `useEffect` are called **after an early return**. This breaks React's rules of hooks and crashes when `bookingDetails` changes between renders. | [BookingConfirmation.jsx:59](../aurelia-travel-frontend/src/pages/BookingConfirmation.jsx#L59), [:70](../aurelia-travel-frontend/src/pages/BookingConfirmation.jsx#L70) |
| FE-02 | Medium | Functions are used in effects before they are declared: `fetchWishlist`, `fetchActiveChats`, `fetchReviews`, `showPrev` and `showNext`. A ref is read during render. | `WishlistContext.jsx:13`, `SuperLiveChat.jsx:23`, `SuperReviews.jsx:10`, `ImageGallery.jsx:29-30`, `IncompleteBookingTag.jsx:145` |
| FE-03 | Medium | **15 files hardcode `http://localhost:5000`** and bypass `services/api.js` (and `VITE_API_URL`). Several read `localStorage.getItem('token')`, which is always empty because the token is an httpOnly cookie. | `platformService.js`, `cloudinaryUpload.js`, `DashboardOverview.jsx`, `DashboardCustomers.jsx`, `SuperReviews.jsx`, `SuperLiveChat.jsx`, `LoginRegister.jsx:97`, `DisputeResolution.jsx:26`, … |
| FE-04 | Medium | The GitHub Pages deploy builds without `VITE_API_URL`, so the live site calls `localhost`. A browser refresh on any deep link (e.g. `/hotel/5`) returns 404, because Pages has no SPA fallback. | [.github/workflows/static.yml](../.github/workflows/static.yml) |
| FE-05 | Low | 107 ESLint errors (80 unused vars or imports, 9 `set-state-in-effect`). | `npx eslint .` |
| FE-06 | Low | Everything ships in one 1.5 MB bundle. The admin and super-admin areas should be lazy-loaded. | `vite build` output |
| FE-07 | Low | Frontend role checks are the only gate for some screens (fine for UX, but the API must enforce every rule; see SEC-*). `AdminDashboard.jsx` contains a mock `role: "SUPER_ADMIN"`. | [App.jsx](../aurelia-travel-frontend/src/App.jsx), [AdminDashboard.jsx:8](../aurelia-travel-frontend/src/pages/AdminDashboard.jsx#L8) |

## 4. Database and migrations

| ID | Sev | Finding | Where |
|---|---|---|---|
| DB-01 | Medium | **Misleading duplicate migrations** (verified on an empty MySQL 8.4). The timestamped `20260221…`/`20260226…`/`20260227…` files for contact messages, 2FA, email verification and phone verification are **empty stubs**; the real changes are in the non-timestamped files. The extensionless `add_phone_verification_to_users` is **never loaded** by Knex, so the phone columns never exist (and no code uses them). Two files share prefix `07_`, and `07_`'s `down()` dropped the `notifications` table that `03_` owns. ✅ Fixed in Phase 0: stubs are explicit no-ops, the dead file is removed, and 07's down is a no-op. A fresh migrate, a full rollback and a re-migrate now all pass. | [DB/migrations/](../aurelia-travel-backend/DB/migrations/) |
| DB-02 | Medium | `knexfile.js` points to `./db/migrations`, but the folder is `DB/`. This works on Windows but **breaks on Linux** (CI and servers). ✅ Fixed in Phase 0. | [knexfile.js](../aurelia-travel-backend/knexfile.js) |
| DB-03 | Medium | Migrations are ordered alphabetically, so `8_create_activity_logs.js` and `add_*.js` run *after* all `2026…` files. File naming is inconsistent (no padding, no timestamps). | [DB/migrations/](../aurelia-travel-backend/DB/migrations/) |
| DB-04 | Low | Leftover Sequelize config (`config/config.json`) and the `sequelize`/`sequelize-cli` packages, although only Knex is used. | [config/config.json](../aurelia-travel-backend/config/config.json) |
| DB-06 | **High** | `01_identity_properties.js` **dropped every table** at the start of `up()` ("clean slate"). This is harmless only while Knex remembers that 01 has run: resetting `knex_migrations` on a live DB, or running migrations against the wrong DB, would wipe all data. Its `down()` was empty. ✅ Fixed in Phase 0: the drops now live in `down()` only. **Never reset `knex_migrations` on a live database.** | [01_identity_properties.js](../aurelia-travel-backend/DB/migrations/01_identity_properties.js) |
| DB-05 | Low | List endpoints have no pagination (`getAllBookings`, `getAllRooms`, users, hotels). Room and hotel image loading runs one query per row (N+1). | `bookingModel.js:147`, `roomModel.js:106-133` |

## 5. Tooling, structure and process

| ID | Sev | Finding |
|---|---|---|
| OPS-01 | High | No automated tests anywhere in the Node code, and no CI on pull requests. Regressions like BUG-01 to BUG-05 slipped through unnoticed. |
| OPS-02 | Medium | Unused dependencies: `twilio`, `sequelize`, `sequelize-cli`, `bullmq`, `rate-limit-redis`, `bcryptjs` (code uses `bcrypt`), and the `crypto` npm package (Node has `crypto` built in). `npm start` runs `nodemon`, a dev tool. | ✅ Fixed in Phase 0 (unused deps removed; `start` = node, `dev` = nodemon; prod audit: 0 vulnerabilities).
| OPS-03 | Medium | No central error handler, no request validation library, no structured logging, no `/health` endpoint, no graceful shutdown, and env vars are not validated at startup. |
| OPS-04 | Medium | API responses are inconsistent: some return `{ success, data }`, some a bare array, some `{ error }`, some `{ message }`. The frontend has to guess. |
| OPS-05 | Low | Root clutter: course reports (`.docx`, `report_text.txt`), a duplicate `crawler.js`, empty `database.txt`, outdated `backendStructure.txt` and `FrontendStructure.txt`, the `Sourse/` duplicate image, a Windows `.lnk` shortcut, and personal notes in `backend/guidelines/n.txt`. | ✅ Fixed in Phase 0 (reports moved to docs/academic, duplicates removed).
| OPS-06 | Low | The README says the database is MongoDB. It is MySQL/TiDB through Knex. No setup instructions. | ✅ Fixed in Phase 0.
| OPS-07 | Low | No Node version pinned. Local is Node 26, CI uses 20. Pin an LTS version (`.nvmrc` + `engines`). | ✅ Fixed in Phase 0 (.nvmrc 22, engines).
| OPS-08 | Low | Duplicate wallet endpoints (`/api/wallet` and `/api/users/wallet`). Unused `checkOwnership` middleware. `server.js` mixes route imports at the top with inline `require()` calls (chat, upload) and has commented-out imports. |
| OPS-10 | Medium | **`node_modules` is committed:** 5,847 files in `aurelia-travel-backend/node_modules` and 2,839 in `evaluator/node_modules`. This bloats the repo, hides real changes in diffs, and ships platform-specific binaries. A root `.gitignore` exists but the files were added before it. | ✅ Fixed in Phase 0.
| OPS-09 | Low | The agent bridge keeps jobs and geocode caches in memory. This is deferred to the agent phase (see plan Phase 7). |
