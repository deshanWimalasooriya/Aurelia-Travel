"""FastAPI entrypoint for the Aurelia Travel Weather-Aware ML & Dijkstra Routing Service."""

from __future__ import annotations

import hmac
import logging
import os
import uuid
from datetime import date, timedelta

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from app.db import HUB_COORDINATES, fetch_hotels, fetch_places
from app.ml_scorer import scorer
from app.route_optimizer import (
    build_extension_days,
    choose_best_hub_and_plan,
    recalculate_existing_trip,
)
from app.schemas import (
    ExtendTripRequest,
    ExtendTripResponse,
    PlanTripRequest,
    PlanTripResponse,
    RecalculateTripRequest,
    RecalculateTripResponse,
)
from app.weather_client import get_hub_weather, get_multi_hub_weather

app = FastAPI(
    title="Aurelia Travel Weather-Aware ML & Dijkstra Routing Service",
    version="2.0.0",
    default_response_class=JSONResponse,
    description="Ranks Sri Lankan destinations and stays using LightGBM + NLP TF-IDF matching + user persona profiles, and orders stops via Dijkstra shortest path.",
)


logger = logging.getLogger("aurelia.ml")

# NS-19: only the backend may call the planning endpoints. It sends the shared key in this
# header; health checks stay open for load balancers and docker-compose.
API_KEY_HEADER = "X-ML-Api-Key"
PUBLIC_PATHS = frozenset({"/health", "/ml/health", "/api/ml/health"})


def _configured_api_key() -> str:
    return os.environ.get("ML_API_KEY", "").strip()


@app.middleware("http")
async def require_api_key(request: Request, call_next):
    if request.url.path in PUBLIC_PATHS:
        return await call_next(request)
    expected = _configured_api_key()
    if not expected:
        # Fail closed: an unset key must not mean "open to everyone".
        logger.error("ML_API_KEY is not set; refusing %s", request.url.path)
        return JSONResponse(
            status_code=503,
            content={"success": False, "detail": "Service not configured"},
        )
    supplied = request.headers.get(API_KEY_HEADER, "")
    if not hmac.compare_digest(supplied.encode("utf-8"), expected.encode("utf-8")):
        return JSONResponse(status_code=401, content={"success": False, "detail": "Unauthorized"})
    return await call_next(request)


@app.exception_handler(Exception)
async def global_exception_handler(_request: Request, exc: Exception) -> JSONResponse:
    # NS-15: the exception text can contain SQL, file paths or connection details, so it is
    # only logged; the caller gets a generic message and an id to find the log entry.
    error_id = str(uuid.uuid4())
    logger.error("Unhandled error %s", error_id, exc_info=exc)
    return JSONResponse(
        status_code=500,
        content={"success": False, "detail": "Internal server error", "errorId": error_id},
        media_type="application/json",
    )


@app.get("/health")
@app.get("/ml/health")
@app.get("/api/ml/health")
async def health() -> JSONResponse:
    return JSONResponse(
        content={
            "status": "ok",
            "service": "aurelia-ml-model",
            "modelType": scorer.model_type,
            "hubCount": len(HUB_COORDINATES),
        },
        media_type="application/json",
    )


@app.post("/ml/plan-trip", response_model=PlanTripResponse)
@app.post("/api/ml/generate-plan", response_model=PlanTripResponse)
async def plan_trip(req: PlanTripRequest) -> PlanTripResponse:
    vibes = list(req.vibes or [])
    if req.vibe and req.vibe not in vibes:
        vibes.append(req.vibe)
    if not vibes:
        vibes = ["Chill"]

    end_loc = req.endLocation.strip() if req.endLocation and req.endLocation.strip() else req.startLocation
    requested_city = req.destinationCity or req.city
    accom_desc = req.accommodationDescription or req.accommodation_description or req.description or ""
    user_profile = req.userPreferenceProfile or req.user_preference_profile

    places = fetch_places()
    hotels = fetch_hotels()

    target_date = date.today() + timedelta(days=1)
    if req.travelDates:
        try:
            target_date = date.fromisoformat(req.travelDates[0][:10])
        except ValueError:
            pass

    hub_names = sorted({p["city"] for p in places} | {"Ella", "Galle", "Kandy", "Sigiriya", "Mirissa", "Nuwara Eliya", "Colombo"})
    weather_by_hub = await get_multi_hub_weather(hub_names, target_date)

    best_city, surprise_reason, weather_snap, planned_days, total_cost, total_km, total_mins = choose_best_hub_and_plan(
        places=places,
        hotels=hotels,
        weather_by_hub=weather_by_hub,
        start_location=req.startLocation,
        end_location=end_loc,
        requested_city=requested_city,
        budget=req.budget,
        days=req.days,
        partners=req.partners,
        has_vehicle=req.hasVehicle,
        vibes=vibes,
        description=req.description or "",
        accommodation_description=accom_desc,
        user_profile=user_profile,
    )

    return PlanTripResponse(
        destination=best_city,
        startLocation=req.startLocation,
        endLocation=end_loc,
        surpriseReason=surprise_reason,
        weatherSummary=weather_snap,
        totalEstimatedCost=total_cost,
        targetBudget=req.budget,
        totalRouteDistanceKm=total_km,
        totalDriveMinutes=total_mins,
        accommodationDescription=accom_desc or None,
        days=planned_days,
    )


@app.post("/ml/extend-trip", response_model=ExtendTripResponse)
@app.post("/api/ml/extend-trip", response_model=ExtendTripResponse)
async def extend_trip(req: ExtendTripRequest) -> ExtendTripResponse:
    destination = req.destination or req.destinationCity or "Ella"
    places = fetch_places()
    hotels = fetch_hotels()

    target_date = date.today() + timedelta(days=req.currentDayCount + 1)
    weather_snap = await get_hub_weather(destination, target_date=target_date)

    added_days = build_extension_days(
        places=places,
        hotels=hotels,
        weather=weather_snap,
        destination=destination,
        start_day_num=req.currentDayCount + 1,
        extra_days=req.extraDays,
        extra_budget=req.extraBudget,
        partners=req.partners,
        has_vehicle=req.hasVehicle,
        vibes=req.vibes or ["Chill"],
        description=req.description or "",
        exclude_place_ids=req.excludePlaceIds,
        accommodation_description=req.accommodationDescription or "",
        user_profile=req.userPreferenceProfile,
    )

    return ExtendTripResponse(
        destination=destination,
        weatherSummary=weather_snap,
        addedDays=added_days,
    )


@app.post("/ml/recalculate-trip", response_model=RecalculateTripResponse)
@app.post("/api/ml/recalculate-trip", response_model=RecalculateTripResponse)
async def recalculate_trip(req: RecalculateTripRequest) -> RecalculateTripResponse:
    destination = req.destination or "Ella"
    end_loc = req.endLocation.strip() if req.endLocation and req.endLocation.strip() else req.startLocation
    target_date = date.today() + timedelta(days=1)
    if req.travelDates:
        try:
            target_date = date.fromisoformat(req.travelDates[0][:10])
        except ValueError:
            pass

    weather_snap = await get_hub_weather(destination, target_date=target_date)

    recalculated_days, total_cost, total_km, total_mins = recalculate_existing_trip(
        days_payload=req.days,
        destination=destination,
        start_location=req.startLocation,
        end_location=end_loc,
        budget=req.budget,
        weather=weather_snap,
        visiting_places=req.visitingPlaces,
        accommodations=req.accommodations,
    )

    return RecalculateTripResponse(
        destination=destination,
        startLocation=req.startLocation,
        endLocation=end_loc,
        weatherSummary=weather_snap,
        totalEstimatedCost=total_cost,
        targetBudget=req.budget,
        totalRouteDistanceKm=total_km,
        totalDriveMinutes=total_mins,
        days=recalculated_days,
    )
