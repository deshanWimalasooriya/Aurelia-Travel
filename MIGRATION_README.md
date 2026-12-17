# Aurelia Travel — Polyglot Microservice Migration Guide

Aurelia Travel has been refactored into a polyglot 3-service architecture backed by **Supabase (PostgreSQL + PostGIS + Storage + Realtime)** while preserving `_legacy_node_backend/` until full runtime parity is signed off.

```text
/
├── frontend/                  # React 19 + Vite 7 + Tailwind CSS v4 + React-Leaflet
├── backend/                   # Spring Boot 4.1 (Java 25 LTS, Maven) Core Hospitality Gateway & Flyway
├── ml-model/                  # Python 3.11+ FastAPI Weather-Aware ML Trip Planning Service
├── evaluator/                 # Playwright QA Suite
├── _legacy_node_backend/      # Archived Express/MySQL/Knex codebase (retained for parity reference)
└── docker-compose.yml         # Local multi-service orchestration
```

---

## 1. Environment Setup (Supabase + Keys)

Copy each `.env.example` into `.env` inside its own folder (NEVER copy `SUPABASE_SERVICE_ROLE_KEY` or database passwords into `frontend/.env`):

1. **`backend/.env`** (from `backend/.env.example`):
   - Set `DATABASE_URL` to your Supabase Pooler JDBC string (`jdbc:postgresql://<host>:<port>/postgres?sslmode=require&prepareThreshold=0`).
   - Set `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `JWT_SECRET` (32+ chars), `GOOGLE_CLIENT_ID`, `ML_SERVICE_URL=http://localhost:8000`, `SUPABASE_URL`, and `SUPABASE_SERVICE_ROLE_KEY`.
2. **`ml-model/.env`** (from `ml-model/.env.example`):
   - Set `SUPABASE_DB_URL` (PostgreSQL URI `postgresql://...`), `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`.
3. **`frontend/.env`** (from `frontend/.env.example`):
   - Set `VITE_API_URL=http://localhost:8080/api`, `VITE_GOOGLE_CLIENT_ID`, `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`, and `VITE_ENABLE_OFFLINE_FALLBACK=true`.

In Supabase Dashboard -> Storage, create a public bucket named `aurelia-media` (or set `SUPABASE_STORAGE_BUCKET`). In Database -> Replication, enable Realtime on `notifications` and `chat_messages`.

---

## 2. Run Spring Boot Backend & Flyway Migrations (`backend/`)

> Requires **Java 25 LTS** and **Maven 3.10+**.

```bash
cd backend
mvn test-compile
mvn spring-boot:run
```

On startup, Flyway automatically executes:
- `V1__init_extensions.sql` (`uuid-ossp`, `postgis`)
- `V2__identity_and_governance.sql`
- `V3__hospitality_and_bookings.sql`
- `V4__support_and_chat.sql`
- `V5__smart_plan_and_ml.sql`
- `V6__seed_srilanka_sample_data.sql`

Verify health at `http://localhost:8080/actuator/health`.

---

## 3. Train ML Ranker & Run Python FastAPI ML Service (`ml-model/`)

> Requires **Python 3.11+**.

```bash
cd ml-model
python -m venv .venv
# Windows: .venv\Scripts\activate  |  macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt

# 1. Generate synthetic weather + Sri Lanka trip training data & train trip_ranker.joblib
python training/train_model.py

# 2. Start the FastAPI ML microservice
uvicorn app.main:app --reload --port 8000
```

Verify health at `http://localhost:8000/ml/health`.

---

## 4. Run React Frontend (`frontend/`)

```bash
cd frontend
npm install
npm run dev
```

Or run `backend` and `ml-model` together via Docker:

```bash
docker compose up --build
```
