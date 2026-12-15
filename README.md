<div align="center">

# ✈️ Aurelia Travel
### Hotel booking and AI trip planning for short getaways in Sri Lanka

<img src="docs/assets/aurelia-hero.png" width="800px" alt="Aurelia Travel interface">

*"Stop Planning. Start Traveling."*

</div>

## What it is

Aurelia Travel turns a 1–3 day window into a ready-to-go trip. Travellers search and book hotels, or let the **Smart Plan** generate an itinerary: route, stays, activities and a cost estimate. Hotel managers run their properties from a dashboard, and a platform admin oversees everything.

| Area | Who | Highlights |
|---|---|---|
| Traveller app | Guests | Search, hotel details, booking, wishlist, reviews, trip planner with map, shareable trips |
| Manager dashboard (`/admin`) | Hotel partners | Hotels, rooms and inventory, reservations, analytics, reviews, commission payments |
| Super admin (`/superAdmin`) | Platform team | Approve hotels, users, finance, reviews, settings, audit logs, live chat |

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | React 19, Vite 7, React Router 7, Tailwind CSS 4, Leaflet, Recharts, Socket.io client |
| Backend | Node.js 22, Express 5, Knex, Socket.io, JWT (httpOnly cookie), Cloudinary, Nodemailer |
| Database | MySQL 8 locally, TiDB Cloud in production |
| AI | Built-in planner (Gemini / OpenAI / heuristic fallback) + optional **travel-Agent-2.0** service (Python, CrewAI, FastAPI) |
| Quality | Jest + Supertest, ESLint, GitHub Actions CI, Dependabot, gitleaks |

## Getting started

**Prerequisites:** Node.js 22 (`.nvmrc`), MySQL 8 running locally.

```bash
# 1. Backend
cd aurelia-travel-backend
cp .env.example .env          # fill in values; JWT_SECRET must be 32+ random characters
npm install
npm run migrate               # create tables
npm run seed                  # optional demo data (development only)
npm run dev                   # http://localhost:5000  (health: /health)

# 2. Frontend (new terminal)
cd aurelia-travel-frontend
npm install --legacy-peer-deps
npm run dev                   # http://localhost:5173
```

### Running the tests

Tests **drop and rebuild every table** in their database, so they refuse to run unless the target is a local database whose name contains `test`.

```bash
cd aurelia-travel-backend
cp .env.test.example .env.test   # point it at a throwaway local DB, e.g. aurelia_test
npm test
npm run lint
```

## Project documentation

- [CLAUDE.md](CLAUDE.md): architecture, conventions and pitfalls (start here)
- [docs/AUDIT_FINDINGS.md](docs/AUDIT_FINDINGS.md): known security issues and bugs, with IDs
- [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md): phased roadmap and working agreement
- [docs/academic/](docs/academic/): course reports (EC9540, HCI evaluation)

## Contributing

1. Branch from `dev`: `fix/<finding-id>-short-name`, `feature/...` or `chore/...`
2. Use [Conventional Commits](https://www.conventionalcommits.org/), e.g. `fix(auth): ignore client role on register (SEC-01)`
3. Open a PR into `dev`. CI must pass and one teammate must review it.

**Security:** this repository is public. Never commit `.env` files, keys or passwords. To report a vulnerability, contact the maintainers privately rather than opening a public issue.

---
<div align="center">Created by <b>Deshan Wimalasooriya</b> and the Aurelia Travel team</div>
