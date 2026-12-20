# Aurelia Travel — Polyglot Microservice Migration Guide

Aurelia Travel has been refactored into a polyglot 3-service architecture backed by **Supabase (PostgreSQL + PostGIS + Storage)**. The browser talks only to the Spring Boot API, never to Supabase directly.

```text
/
├── frontend/                  # React 19 + Vite 7 + Tailwind CSS v4 + React-Leaflet
├── backend/                   # Spring Boot 4.1 (Java 25 LTS, Maven) Core Hospitality Gateway & Flyway
├── ml-model/                  # Python 3.11+ FastAPI Weather-Aware ML Trip Planning Service
├── evaluator/                 # Playwright QA Suite
└── docker-compose.yml         # Local multi-service orchestration
```

---

## 1. Environment Setup (Supabase + Keys)

Copy each `.env.example` into `.env` inside its own folder (NEVER copy `SUPABASE_SERVICE_ROLE_KEY` or database passwords into `frontend/.env`):

1. **`backend/.env`** (from `backend/.env.example`):
   - Set `DATABASE_URL` to your Supabase Pooler JDBC string (`jdbc:postgresql://<host>:<port>/postgres?sslmode=require&prepareThreshold=0`).
   - Set `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `JWT_SECRET` (32+ chars), `GOOGLE_CLIENT_ID`, `ML_SERVICE_URL=http://localhost:8000`, `SUPABASE_URL`, and `SUPABASE_SERVICE_ROLE_KEY`.
   - Set `ML_API_KEY` to a long random value (for example `openssl rand -hex 32`). Without it, trip plans use the built-in planner instead of the ML model.
   - Image uploads need `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY`. Without them the API **does not store the file** and returns a stock photo URL, which is only suitable for local development.
   - Behind a proxy or load balancer, set `TRUSTED_PROXY_HOPS`. Add extra image hosts with `ALLOWED_IMAGE_HOSTS`. Set `COOKIE_SAME_SITE` as described in `.env.example` if the frontend and API are on different sites.
   - The trip assistant is off by default. To try it locally, install [Ollama](https://ollama.com), run `ollama create aurelia-assistant -f backend/assistant/Modelfile` from the project folder, and set `ASSISTANT_ENABLED=true`. A hosted provider needs `ASSISTANT_BASE_URL`, `ASSISTANT_MODEL` and `ASSISTANT_API_KEY`. For a paid one, also set both prices and `ASSISTANT_MONTHLY_BUDGET_USD`, or spending is not limited.
2. **`ml-model/.env`** (from `ml-model/.env.example`):
   - Set `SUPABASE_DB_URL` (PostgreSQL URI `postgresql://...`), `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`.
   - Set `ML_API_KEY` to the same value as in `backend/.env`.
3. **`frontend/.env`** (from `frontend/.env.example`):
   - Set `VITE_API_URL=http://localhost:8080/api`, `VITE_GOOGLE_CLIENT_ID`, and `VITE_ENABLE_OFFLINE_FALLBACK=true`. No Supabase keys belong here.

In Supabase Dashboard -> Storage, create a public bucket named `aurelia-media` (or set `SUPABASE_STORAGE_BUCKET`). Realtime is not used: chat and notifications are fetched from the API every few seconds. Leave Realtime replication **off** for `notifications` and `chat_messages`.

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
- `V7__fix_hotel_images_and_settings.sql`
- `V8__smart_trip_lifecycle_and_personalization.sql`
- `V9__user_token_version_and_role_check.sql`
- `V10__booking_guest_token_and_expiry.sql`
- `V11__enable_row_level_security.sql`
- `V12__one_review_per_booking.sql`
- `V13__profile_fields_and_private_trips.sql`
- `V14__room_management_fields.sql`
- `V15__hotel_contact_and_policies.sql`
- `V16__review_title.sql`
- `V17__booking_cancellation_deadline.sql`
- `V18__trip_proposals.sql`
- `V19__trip_assistant.sql`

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
