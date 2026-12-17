"""K-Means day clustering, Nearest-Neighbor TSP route ordering, and budget packing."""

from __future__ import annotations

from typing import Any, Dict, List, Optional, Tuple

import numpy as np
from sklearn.cluster import KMeans

from app.db import HUB_COORDINATES
from app.feature_engineer import extract_place_features, haversine_km
from app.ml_scorer import scorer
from app.schemas import PlannedDay, PlannedItem, WeatherSnapshot


def _nearest_neighbor_order(
    anchor_lat: float,
    anchor_lng: float,
    stops: List[Dict[str, Any]],
) -> List[Dict[str, Any]]:
    remaining = list(stops)
    ordered: List[Dict[str, Any]] = []
    cur_lat, cur_lng = anchor_lat, anchor_lng
    while remaining:
        next_idx = min(
            range(len(remaining)),
            key=lambda i: haversine_km(cur_lat, cur_lng, remaining[i]["latitude"], remaining[i]["longitude"]),
        )
        chosen = remaining.pop(next_idx)
        ordered.append(chosen)
        cur_lat, cur_lng = chosen["latitude"], chosen["longitude"]
    return ordered


def _weather_badge(place: Dict[str, Any], weather: WeatherSnapshot) -> str:
    if weather.rainProbability >= 55:
        if place.get("is_indoor"):
            return "Indoor Rain-Safe Pick"
        return f"Rain Risk ({int(weather.rainProbability)}%)"
    return f"{weather.condition} · {int(round(weather.tempMaxC))}°C"


def choose_best_hub_and_plan(
    places: List[Dict[str, Any]],
    hotels: List[Dict[str, Any]],
    weather_by_hub: Dict[str, WeatherSnapshot],
    start_location: str,
    end_location: str,
    requested_city: Optional[str],
    budget: float,
    days: int,
    partners: str,
    has_vehicle: bool,
    vibes: List[str],
    description: str,
) -> Tuple[str, str, WeatherSnapshot, List[PlannedDay], float]:
    daily_budget = max(35.0, budget / max(1, days))

    # Filter vehicle compatibility cleanly
    accessible_places = [
        p for p in places
        if has_vehicle or (not p.get("requires_own_vehicle") and str(p.get("road_accessibility", "easy")).lower() != "offroad")
    ]
    if not accessible_places:
        accessible_places = places

    # Group by city & score hubs
    places_by_city: Dict[str, List[Dict[str, Any]]] = {}
    for p in accessible_places:
        places_by_city.setdefault(p["city"], []).append(p)

    candidate_cities = (
        [requested_city]
        if requested_city and any(c.lower() == requested_city.lower() for c in places_by_city)
        else list(places_by_city.keys())
    )
    if not candidate_cities:
        candidate_cities = ["Ella"]

    best_city = candidate_cities[0]
    best_city_score = -1.0
    scored_by_city: Dict[str, List[Dict[str, Any]]] = {}

    for city in candidate_cities:
        matched_key = next((k for k in places_by_city if k.lower() == city.lower()), city)
        city_places = places_by_city.get(matched_key, accessible_places)
        w = weather_by_hub.get(matched_key, next(iter(weather_by_hub.values())))
        feat_rows = [
            extract_place_features(p, vibes, partners, daily_budget, has_vehicle, w, description)
            for p in city_places
        ]
        scores = scorer.score_features(feat_rows)
        enriched = []
        for p, s in zip(city_places, scores):
            copy_p = dict(p)
            copy_p["_ml_score"] = s
            enriched.append(copy_p)
        enriched.sort(key=lambda x: x["_ml_score"], reverse=True)
        scored_by_city[matched_key] = enriched

        # Budget fit check with cheapest local hotel
        local_hotels = [h for h in hotels if h["city"].lower() == matched_key.lower()]
        min_hotel = min((float(h["price_per_night"]) for h in local_hotels), default=85.0)
        budget_bonus = 2.0 if min_hotel <= daily_budget * 0.78 else -1.5

        top_mean = float(np.mean([p["_ml_score"] for p in enriched[: min(len(enriched), days * 2)]])) if enriched else 1.0
        total_hub_score = top_mean + budget_bonus + (0.6 if w.rainProbability < 50 else 0.0)
        if total_hub_score > best_city_score:
            best_city_score = total_hub_score
            best_city = matched_key

    chosen_weather = weather_by_hub.get(best_city, next(iter(weather_by_hub.values())))
    top_places = scored_by_city.get(best_city, accessible_places)[: max(days * 2, min(len(accessible_places), days * 3))]

    # Pad from other nearby hubs if chosen city has fewer items than days * 2
    if len(top_places) < days * 2:
        existing_ids = {p["id"] for p in top_places}
        anchor_lat, anchor_lng = HUB_COORDINATES.get(best_city, (7.8731, 80.7718))
        extras = [p for p in accessible_places if p["id"] not in existing_ids]
        extras.sort(key=lambda p: haversine_km(anchor_lat, anchor_lng, p["latitude"], p["longitude"]))
        for ex in extras:
            if len(top_places) >= days * 2:
                break
            ex_copy = dict(ex)
            ex_copy["_ml_score"] = 6.5
            top_places.append(ex_copy)

    # K-Means clustering of selected stops into N geographic day clusters
    clusters: Dict[int, List[Dict[str, Any]]] = {d: [] for d in range(days)}
    if len(top_places) >= days and days > 1:
        coords = np.array([[p["latitude"], p["longitude"]] for p in top_places], dtype=float)
        kmeans = KMeans(n_clusters=days, n_init=10, random_state=42)
        labels = kmeans.fit_predict(coords)
        for p, lbl in zip(top_places, labels):
            clusters[int(lbl)].append(p)
    else:
        for idx, p in enumerate(top_places):
            clusters[idx % days].append(p)

    # Rebalance empty clusters if K-Means created an empty bucket
    all_assigned = list(top_places)
    for d in range(days):
        if not clusters[d] and all_assigned:
            # steal from largest cluster
            largest_key = max(clusters.keys(), key=lambda k: len(clusters[k]))
            if len(clusters[largest_key]) > 1:
                clusters[d].append(clusters[largest_key].pop())

    # Select best budget-fitting hotels
    local_hotels = [h for h in hotels if h["city"].lower() == best_city.lower()]
    if not local_hotels:
        local_hotels = hotels
    local_hotels.sort(key=lambda h: (abs(float(h["price_per_night"]) - daily_budget * 0.55), -float(h.get("rating", 4.5))))

    start_lat, start_lng = HUB_COORDINATES.get(start_location, (6.9271, 79.8612))
    planned_days: List[PlannedDay] = []
    total_cost = 0.0
    anchor_lat, anchor_lng = start_lat, start_lng
    slot_times = ["09:00 AM", "01:30 PM", "04:30 PM"]

    for d_idx in range(days):
        day_stops = _nearest_neighbor_order(anchor_lat, anchor_lng, clusters[d_idx])
        items: List[PlannedItem] = []
        for s_idx, p in enumerate(day_stops[:3]):
            cost = float(p.get("entry_fee_usd", 0.0) or 0.0)
            total_cost += cost
            items.append(
                PlannedItem(
                    type="place",
                    reference_id=int(p["id"]),
                    name=p["name"],
                    title=p["name"],
                    category=p.get("category", "Nature"),
                    latitude=float(p["latitude"]),
                    longitude=float(p["longitude"]),
                    timeSlot=slot_times[min(s_idx, len(slot_times) - 1)],
                    durationMins=int(p.get("estimated_duration_mins", 90) or 90),
                    costUSD=round(cost, 2),
                    notes=p.get("description") or "Curated Sri Lankan stop.",
                    image_url=p.get("image_url"),
                    mlScore=p.get("_ml_score"),
                    weatherBadge=_weather_badge(p, chosen_weather),
                    weather_snapshot=chosen_weather.model_dump(),
                )
            )
            anchor_lat, anchor_lng = float(p["latitude"]), float(p["longitude"])

        if local_hotels:
            hotel = local_hotels[d_idx % len(local_hotels)]
            nightly = float(hotel.get("price_per_night", 85.0))
            if total_cost + nightly <= budget * 1.25 or d_idx == 0:
                total_cost += nightly
                items.append(
                    PlannedItem(
                        type="hotel",
                        reference_id=int(hotel["id"]),
                        name=hotel["name"],
                        title=hotel["name"],
                        category="Accommodation",
                        latitude=float(hotel["latitude"]),
                        longitude=float(hotel["longitude"]),
                        timeSlot="06:30 PM Check-in",
                        durationMins=60,
                        costUSD=round(nightly, 2),
                        notes=hotel.get("description") or "Handpicked stay for your trip.",
                        image_url=hotel.get("image_url"),
                        weatherBadge=chosen_weather.condition,
                        weather_snapshot=chosen_weather.model_dump(),
                    )
                )
                anchor_lat, anchor_lng = float(hotel["latitude"]), float(hotel["longitude"])

        planned_days.append(
            PlannedDay(
                day=d_idx + 1,
                title=f"Day {d_idx + 1}: Exploring {best_city}",
                items=items,
                weather=chosen_weather,
            )
        )

    vibe_text = " & ".join(vibes) if vibes else "Curated"
    vehicle_text = "with your own vehicle" if has_vehicle else "optimized for easy transit"
    return_note = "round-trip back to " + start_location if end_location == start_location else f"ending in {end_location}"
    surprise_reason = (
        f"We picked {best_city} for your {days}-day {vibe_text} getaway ({vehicle_text}, {return_note}) — "
        f"forecast shows {chosen_weather.condition} ({chosen_weather.tempMaxC}°C, "
        f"{int(chosen_weather.rainProbability)}% rain probability) with stops matched by our {scorer.model_type} ranker."
    )

    return best_city, surprise_reason, chosen_weather, planned_days, round(total_cost, 2)


def build_extension_days(
    places: List[Dict[str, Any]],
    hotels: List[Dict[str, Any]],
    weather: WeatherSnapshot,
    destination: str,
    start_day_num: int,
    extra_days: int,
    extra_budget: float,
    partners: str,
    has_vehicle: bool,
    vibes: List[str],
    description: str,
    exclude_place_ids: List[int],
) -> List[PlannedDay]:
    excluded = set(exclude_place_ids or [])
    pool = [
        p for p in places
        if p["id"] not in excluded
        and (has_vehicle or not p.get("requires_own_vehicle"))
    ]
    city_pool = [p for p in pool if p["city"].lower() == destination.lower()]
    if len(city_pool) < extra_days * 2:
        anchor_lat, anchor_lng = HUB_COORDINATES.get(destination, (7.8731, 80.7718))
        others = [p for p in pool if p not in city_pool]
        others.sort(key=lambda p: haversine_km(anchor_lat, anchor_lng, p["latitude"], p["longitude"]))
        city_pool.extend(others)

    daily_budget = max(35.0, extra_budget / max(1, extra_days))
    feats = [extract_place_features(p, vibes, partners, daily_budget, has_vehicle, weather, description) for p in city_pool]
    scores = scorer.score_features(feats)
    ranked = [dict(p, _ml_score=s) for p, s in zip(city_pool, scores)]
    ranked.sort(key=lambda x: x["_ml_score"], reverse=True)

    local_hotels = [h for h in hotels if h["city"].lower() == destination.lower()] or hotels
    added: List[PlannedDay] = []
    cursor = 0
    for offset in range(extra_days):
        day_num = start_day_num + offset
        day_items: List[PlannedItem] = []
        for slot_idx in range(2):
            if cursor >= len(ranked):
                break
            p = ranked[cursor]
            cursor += 1
            day_items.append(
                PlannedItem(
                    type="place",
                    reference_id=int(p["id"]),
                    name=p["name"],
                    title=p["name"],
                    category=p.get("category", "Nature"),
                    latitude=float(p["latitude"]),
                    longitude=float(p["longitude"]),
                    timeSlot="10:00 AM" if slot_idx == 0 else "03:00 PM",
                    durationMins=int(p.get("estimated_duration_mins", 90) or 90),
                    costUSD=float(p.get("entry_fee_usd", 0.0) or 0.0),
                    notes=p.get("description") or "Added extension stop.",
                    image_url=p.get("image_url"),
                    mlScore=p.get("_ml_score"),
                    weatherBadge=_weather_badge(p, weather),
                    weather_snapshot=weather.model_dump(),
                )
            )
        if local_hotels:
            h = local_hotels[offset % len(local_hotels)]
            day_items.append(
                PlannedItem(
                    type="hotel",
                    reference_id=int(h["id"]),
                    name=h["name"],
                    title=h["name"],
                    category="Accommodation",
                    latitude=float(h["latitude"]),
                    longitude=float(h["longitude"]),
                    timeSlot="06:30 PM Check-in",
                    durationMins=60,
                    costUSD=float(h.get("price_per_night", 85.0)),
                    notes=h.get("description") or "Extended stay accommodation.",
                    image_url=h.get("image_url"),
                    weatherBadge=weather.condition,
                    weather_snapshot=weather.model_dump(),
                )
            )
        added.append(PlannedDay(day=day_num, title=f"Extended Day {day_num}: More of {destination}", items=day_items, weather=weather))
    return added
