"""K-Means day clustering, Dijkstra shortest-path route ordering, and NLP hotel matching."""

from __future__ import annotations

from typing import Any, Dict, List, Optional, Tuple

import numpy as np
from sklearn.cluster import KMeans

from app.db import HUB_COORDINATES
from app.feature_engineer import extract_place_features, haversine_km
from app.ml_scorer import scorer
from app.schemas import PlannedDay, PlannedItem, WeatherSnapshot
from app.services.dijkstra_router import (
    estimate_drive_minutes,
    estimate_road_distance_km,
    optimize_route_with_dijkstra,
)
from app.services.hotel_matcher import rank_hotels_personalized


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
    description: str = "",
    accommodation_description: str = "",
    user_profile: Optional[Dict[str, Any]] = None,
) -> Tuple[str, str, WeatherSnapshot, List[PlannedDay], float, float, int]:
    daily_budget = max(35.0, budget / max(1, days))
    effective_accom_desc = (accommodation_description or "").strip() or (description or "").strip()
    start_lat, start_lng = HUB_COORDINATES.get(start_location, (6.9271, 79.8612))

    # Filter vehicle compatibility cleanly
    accessible_places = [
        p for p in places
        if has_vehicle or (not p.get("requires_own_vehicle") and str(p.get("road_accessibility", "easy")).lower() != "offroad")
    ]
    if not accessible_places:
        accessible_places = places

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
    best_city_score = -1e9
    scored_by_city: Dict[str, List[Dict[str, Any]]] = {}

    for city in candidate_cities:
        matched_key = next((k for k in places_by_city if k.lower() == city.lower()), city)
        city_places = places_by_city.get(matched_key, accessible_places)
        w = weather_by_hub.get(matched_key, next(iter(weather_by_hub.values())))
        hub_coords = HUB_COORDINATES.get(matched_key, (7.8731, 80.7718))

        feat_rows = [
            extract_place_features(
                place=p,
                user_vibes=vibes,
                partners=partners,
                daily_budget=daily_budget,
                has_vehicle=has_vehicle,
                weather=w,
                description=description,
                user_profile=user_profile,
                anchor_coords=hub_coords,
            )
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

        # Factor hotel NLP + luxury personalization score into city selection
        ranked_local_hotels = rank_hotels_personalized(
            hotels=hotels,
            destination_city=matched_key,
            route_centroid=hub_coords,
            daily_lodging_budget=daily_budget * 0.65,
            accommodation_description=effective_accom_desc,
            user_vibes=vibes,
            partners=partners,
            weather=w,
            user_profile=user_profile,
        )
        best_hotel_bonus = (ranked_local_hotels[0]["_hotel_score"] * 0.25) if ranked_local_hotels else 0.0
        min_hotel = min((float(h["price_per_night"]) for h in ranked_local_hotels), default=135.0)
        budget_bonus = 2.0 if min_hotel <= daily_budget * 0.85 else -1.2

        top_mean = float(np.mean([p["_ml_score"] for p in enriched[: min(len(enriched), days * 2)]])) if enriched else 1.0
        total_hub_score = top_mean + budget_bonus + best_hotel_bonus + (0.6 if w.rainProbability < 50 else 0.0)
        if total_hub_score > best_city_score:
            best_city_score = total_hub_score
            best_city = matched_key

    chosen_weather = weather_by_hub.get(best_city, next(iter(weather_by_hub.values())))
    top_places = scored_by_city.get(best_city, accessible_places)[: max(days * 2, min(len(accessible_places), days * 3))]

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

    # K-Means clustering of selected stops into N day groups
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

    for d in range(days):
        if not clusters[d] and top_places:
            largest_key = max(clusters.keys(), key=lambda k: len(clusters[k]))
            if len(clusters[largest_key]) > 1:
                clusters[d].append(clusters[largest_key].pop())

    # Rank hotels using NLP description matching + user behavioral profile
    route_centroid = (
        float(np.mean([p["latitude"] for p in top_places])) if top_places else HUB_COORDINATES.get(best_city, (7.8731, 80.7718))[0],
        float(np.mean([p["longitude"] for p in top_places])) if top_places else HUB_COORDINATES.get(best_city, (7.8731, 80.7718))[1],
    )
    ranked_hotels = rank_hotels_personalized(
        hotels=hotels,
        destination_city=best_city,
        route_centroid=route_centroid,
        daily_lodging_budget=max(50.0, (budget * 0.65) / max(1, days)),
        accommodation_description=effective_accom_desc,
        user_vibes=vibes,
        partners=partners,
        weather=chosen_weather,
        user_profile=user_profile,
    )

    planned_days: List[PlannedDay] = []
    total_cost = 0.0
    total_route_km = 0.0
    total_drive_mins = 0
    origin_node: Dict[str, Any] = {
        "name": start_location,
        "city": start_location,
        "latitude": start_lat,
        "longitude": start_lng,
    }
    slot_times = ["09:00 AM", "01:30 PM", "04:30 PM"]
    global_order = 0

    for d_idx in range(days):
        day_candidates = clusters[d_idx][:3]
        dijkstra_res = optimize_route_with_dijkstra(day_candidates, origin_node)
        ordered_places = dijkstra_res["ordered_stops"]

        items: List[PlannedItem] = []
        day_km = 0.0
        day_mins = 0
        last_node = origin_node

        for s_idx, p in enumerate(ordered_places):
            global_order += 1
            cost = float(p.get("entry_fee_usd", 0.0) or 0.0)
            leg_km = float(p.get("distance_from_prev_km", 0.0) or 0.0)
            leg_mins = int(p.get("estimated_drive_minutes", 0) or 0)
            total_cost += cost
            day_km += leg_km
            day_mins += leg_mins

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
                    orderIndex=global_order,
                    distanceFromPrevKm=leg_km,
                    estimatedDriveMinutes=leg_mins,
                    shortestPathNodes=p.get("shortest_path_nodes") or [str(last_node.get("name")), p["name"]],
                )
            )
            last_node = p

        if ranked_hotels:
            hotel = ranked_hotels[0] if d_idx == 0 else ranked_hotels[min(d_idx, len(ranked_hotels) - 1) if len(ranked_hotels) > 1 and budget >= 450 else 0]
            nightly = float(hotel.get("price_per_night", 145.0))
            if total_cost + nightly <= budget * 1.35 or d_idx == 0:
                global_order += 1
                total_cost += nightly
                hotel_leg_km = estimate_road_distance_km(last_node, hotel)
                hotel_leg_mins = estimate_drive_minutes(hotel_leg_km, last_node, hotel)
                day_km += hotel_leg_km
                day_mins += hotel_leg_mins

                items.append(
                    PlannedItem(
                        type="hotel",
                        reference_id=int(hotel["id"]),
                        name=hotel["name"],
                        title=hotel["name"],
                        category=hotel.get("property_type") or "Accommodation",
                        latitude=float(hotel["latitude"]),
                        longitude=float(hotel["longitude"]),
                        timeSlot="06:30 PM Check-in",
                        durationMins=60,
                        costUSD=round(nightly, 2),
                        notes=hotel.get("description") or "Handpicked stay for your trip.",
                        image_url=hotel.get("image_url"),
                        mlScore=hotel.get("_hotel_score"),
                        weatherBadge=chosen_weather.condition,
                        weather_snapshot=chosen_weather.model_dump(),
                        orderIndex=global_order,
                        distanceFromPrevKm=round(hotel_leg_km, 2),
                        estimatedDriveMinutes=hotel_leg_mins,
                        shortestPathNodes=[str(last_node.get("name") or last_node.get("title")), hotel["name"]],
                        descriptionMatchScore=hotel.get("description_match_score"),
                        matchReason=hotel.get("match_reason"),
                        tier=hotel.get("tier"),
                        starRating=hotel.get("star_rating"),
                        amenities=hotel.get("amenities") or [],
                    )
                )
                last_node = hotel

        origin_node = {
            "name": last_node.get("name") or last_node.get("title") or best_city,
            "city": best_city,
            "latitude": float(last_node["latitude"]),
            "longitude": float(last_node["longitude"]),
        }
        day_km_round = round(day_km, 2)
        total_route_km += day_km_round
        total_drive_mins += day_mins

        planned_days.append(
            PlannedDay(
                day=d_idx + 1,
                title=f"Day {d_idx + 1}: Exploring {best_city}",
                items=items,
                weather=chosen_weather,
                dayRouteDistanceKm=day_km_round,
                dayDriveMinutes=day_mins,
            )
        )

    vibe_text = " & ".join(vibes) if vibes else "Curated"
    vehicle_text = "with your own vehicle" if has_vehicle else "optimized for easy transit"
    return_note = "round-trip back to " + start_location if end_location == start_location else f"ending in {end_location}"
    hotel_note = f" Best stay match: {ranked_hotels[0]['name']} ({ranked_hotels[0]['match_reason']})." if ranked_hotels else ""
    surprise_reason = (
        f"We picked {best_city} for your {days}-day {vibe_text} getaway ({vehicle_text}, {return_note}) — "
        f"Dijkstra-optimized across {round(total_route_km, 1)} km ({total_drive_mins} mins drive).{hotel_note}"
    )

    return (
        best_city,
        surprise_reason,
        chosen_weather,
        planned_days,
        round(total_cost, 2),
        round(total_route_km, 2),
        total_drive_mins,
    )


def recalculate_existing_trip(
    days_payload: List[Dict[str, Any]],
    destination: str,
    start_location: str,
    end_location: str,
    budget: float,
    weather: WeatherSnapshot,
    visiting_places: Optional[List[Dict[str, Any]]] = None,
    accommodations: Optional[List[Dict[str, Any]]] = None,
) -> Tuple[List[PlannedDay], float, float, int]:
    """Re-runs Dijkstra shortest-path routing and recalculates distances, drive times, and totals."""
    normalized_days = list(days_payload or [])
    if not normalized_days and (visiting_places or accommodations):
        combined = list(visiting_places or []) + list(accommodations or [])
        normalized_days = [{"day": 1, "title": f"Day 1 in {destination}", "items": combined}]

    start_lat, start_lng = HUB_COORDINATES.get(start_location, HUB_COORDINATES.get(destination, (6.9271, 79.8612)))
    origin_node: Dict[str, Any] = {
        "name": start_location,
        "city": start_location,
        "latitude": start_lat,
        "longitude": start_lng,
    }

    recalculated_days: List[PlannedDay] = []
    total_cost = 0.0
    total_route_km = 0.0
    total_drive_mins = 0
    global_order = 0
    slot_times = ["09:00 AM", "01:30 PM", "04:30 PM"]

    for d_idx, day_obj in enumerate(normalized_days):
        day_num = int(day_obj.get("day") or day_obj.get("dayNumber") or (d_idx + 1))
        raw_items = list(day_obj.get("items") or day_obj.get("stops") or [])

        places_in_day = [it for it in raw_items if str(it.get("type", "place")).lower() != "hotel"]
        hotels_in_day = [it for it in raw_items if str(it.get("type", "place")).lower() == "hotel"]

        # Normalize coords before running Dijkstra
        prepared_places: List[Dict[str, Any]] = []
        for idx, p in enumerate(places_in_day):
            copy_p = dict(p)
            copy_p["latitude"] = float(p.get("latitude", p.get("lat", start_lat)))
            copy_p["longitude"] = float(p.get("longitude", p.get("lng", start_lng)))
            copy_p["city"] = p.get("city") or destination
            copy_p["name"] = p.get("name") or p.get("title") or f"Stop {idx + 1}"
            prepared_places.append(copy_p)

        dijkstra_out = optimize_route_with_dijkstra(prepared_places, origin_node)
        ordered_places = dijkstra_out["ordered_stops"]

        items: List[PlannedItem] = []
        day_km = 0.0
        day_mins = 0
        last_node = origin_node

        for s_idx, p in enumerate(ordered_places):
            global_order += 1
            cost = float(p.get("costUSD", p.get("cost", p.get("estimated_cost_usd", 0.0))) or 0.0)
            leg_km = float(p.get("distance_from_prev_km", 0.0) or 0.0)
            leg_mins = int(p.get("estimated_drive_minutes", 0) or 0)
            total_cost += cost
            day_km += leg_km
            day_mins += leg_mins

            ref_raw = p.get("reference_id") or p.get("id")
            ref_id = int(ref_raw) if ref_raw is not None and str(ref_raw).isdigit() else None

            items.append(
                PlannedItem(
                    type="place",
                    reference_id=ref_id,
                    name=p["name"],
                    title=p.get("title") or p["name"],
                    category=p.get("category") or "Attraction",
                    latitude=float(p["latitude"]),
                    longitude=float(p["longitude"]),
                    timeSlot=p.get("timeSlot") or slot_times[min(s_idx, len(slot_times) - 1)],
                    durationMins=int(p.get("durationMins") or p.get("estimated_duration_mins") or 90),
                    costUSD=round(cost, 2),
                    notes=p.get("notes") or p.get("description") or "",
                    image_url=p.get("image_url") or p.get("image"),
                    mlScore=p.get("mlScore"),
                    weatherBadge=p.get("weatherBadge") or weather.condition,
                    weather_snapshot=p.get("weather_snapshot") or weather.model_dump(),
                    orderIndex=global_order,
                    distanceFromPrevKm=round(leg_km, 2),
                    estimatedDriveMinutes=leg_mins,
                    shortestPathNodes=p.get("shortest_path_nodes") or [],
                )
            )
            last_node = p

        for h in hotels_in_day:
            global_order += 1
            h_lat = float(h.get("latitude", h.get("lat", last_node["latitude"])))
            h_lng = float(h.get("longitude", h.get("lng", last_node["longitude"])))
            h_node = {
                "name": h.get("name") or h.get("title") or "Selected Stay",
                "city": h.get("city") or destination,
                "latitude": h_lat,
                "longitude": h_lng,
            }
            leg_km = estimate_road_distance_km(last_node, h_node)
            leg_mins = estimate_drive_minutes(leg_km, last_node, h_node)
            cost = float(h.get("costUSD", h.get("pricePerNight", h.get("cost", 145.0))) or 145.0)
            total_cost += cost
            day_km += leg_km
            day_mins += leg_mins

            ref_raw = h.get("reference_id") or h.get("id")
            ref_id = int(ref_raw) if ref_raw is not None and str(ref_raw).isdigit() else None

            items.append(
                PlannedItem(
                    type="hotel",
                    reference_id=ref_id,
                    name=h_node["name"],
                    title=h.get("title") or h_node["name"],
                    category=h.get("category") or "Accommodation",
                    latitude=h_lat,
                    longitude=h_lng,
                    timeSlot=h.get("timeSlot") or "06:30 PM Check-in",
                    durationMins=int(h.get("durationMins") or 60),
                    costUSD=round(cost, 2),
                    notes=h.get("notes") or h.get("description") or "",
                    image_url=h.get("image_url") or h.get("image"),
                    mlScore=h.get("mlScore"),
                    weatherBadge=h.get("weatherBadge") or weather.condition,
                    weather_snapshot=h.get("weather_snapshot") or weather.model_dump(),
                    orderIndex=global_order,
                    distanceFromPrevKm=round(leg_km, 2),
                    estimatedDriveMinutes=leg_mins,
                    shortestPathNodes=[str(last_node.get("name") or last_node.get("title")), h_node["name"]],
                    descriptionMatchScore=h.get("descriptionMatchScore"),
                    matchReason=h.get("matchReason"),
                    tier=h.get("tier"),
                    starRating=h.get("starRating"),
                    amenities=h.get("amenities"),
                )
            )
            last_node = h_node

        origin_node = {
            "name": last_node.get("name") or last_node.get("title") or destination,
            "city": destination,
            "latitude": float(last_node["latitude"]),
            "longitude": float(last_node["longitude"]),
        }
        day_km_round = round(day_km, 2)
        total_route_km += day_km_round
        total_drive_mins += day_mins

        recalculated_days.append(
            PlannedDay(
                day=day_num,
                title=day_obj.get("title") or day_obj.get("theme") or f"Day {day_num}: Exploring {destination}",
                items=items,
                weather=weather,
                dayRouteDistanceKm=day_km_round,
                dayDriveMinutes=day_mins,
            )
        )

    return recalculated_days, round(total_cost, 2), round(total_route_km, 2), total_drive_mins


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
    accommodation_description: str = "",
    user_profile: Optional[Dict[str, Any]] = None,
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
    hub_coords = HUB_COORDINATES.get(destination, (7.8731, 80.7718))
    feats = [
        extract_place_features(
            p, vibes, partners, daily_budget, has_vehicle, weather, description,
            user_profile=user_profile, anchor_coords=hub_coords,
        )
        for p in city_pool
    ]
    scores = scorer.score_features(feats)
    ranked = [dict(p, _ml_score=s) for p, s in zip(city_pool, scores)]
    ranked.sort(key=lambda x: x["_ml_score"], reverse=True)

    ranked_hotels = rank_hotels_personalized(
        hotels=hotels,
        destination_city=destination,
        route_centroid=hub_coords,
        daily_lodging_budget=max(50.0, daily_budget * 0.65),
        accommodation_description=accommodation_description or description,
        user_vibes=vibes,
        partners=partners,
        weather=weather,
        user_profile=user_profile,
    )

    added: List[PlannedDay] = []
    cursor = 0
    origin_node: Dict[str, Any] = {
        "name": destination,
        "city": destination,
        "latitude": hub_coords[0],
        "longitude": hub_coords[1],
    }

    for offset in range(extra_days):
        day_num = start_day_num + offset
        day_picks = ranked[cursor : cursor + 2]
        cursor += len(day_picks)
        dijkstra_res = optimize_route_with_dijkstra(day_picks, origin_node)
        ordered = dijkstra_res["ordered_stops"]

        day_items: List[PlannedItem] = []
        day_km = 0.0
        day_mins = 0
        last_node = origin_node

        for slot_idx, p in enumerate(ordered):
            leg_km = float(p.get("distance_from_prev_km", 0.0) or 0.0)
            leg_mins = int(p.get("estimated_drive_minutes", 0) or 0)
            day_km += leg_km
            day_mins += leg_mins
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
                    orderIndex=slot_idx + 1,
                    distanceFromPrevKm=leg_km,
                    estimatedDriveMinutes=leg_mins,
                    shortestPathNodes=p.get("shortest_path_nodes") or [],
                )
            )
            last_node = p

        if ranked_hotels:
            h = ranked_hotels[offset % len(ranked_hotels)]
            leg_km = estimate_road_distance_km(last_node, h)
            leg_mins = estimate_drive_minutes(leg_km, last_node, h)
            day_km += leg_km
            day_mins += leg_mins
            day_items.append(
                PlannedItem(
                    type="hotel",
                    reference_id=int(h["id"]),
                    name=h["name"],
                    title=h["name"],
                    category=h.get("property_type") or "Accommodation",
                    latitude=float(h["latitude"]),
                    longitude=float(h["longitude"]),
                    timeSlot="06:30 PM Check-in",
                    durationMins=60,
                    costUSD=float(h.get("price_per_night", 145.0)),
                    notes=h.get("description") or "Extended stay accommodation.",
                    image_url=h.get("image_url"),
                    mlScore=h.get("_hotel_score"),
                    weatherBadge=weather.condition,
                    weather_snapshot=weather.model_dump(),
                    orderIndex=len(day_items) + 1,
                    distanceFromPrevKm=round(leg_km, 2),
                    estimatedDriveMinutes=leg_mins,
                    shortestPathNodes=[str(last_node.get("name") or destination), h["name"]],
                    descriptionMatchScore=h.get("description_match_score"),
                    matchReason=h.get("match_reason"),
                    tier=h.get("tier"),
                    starRating=h.get("star_rating"),
                    amenities=h.get("amenities") or [],
                )
            )
            last_node = h

        origin_node = {
            "name": last_node.get("name") or destination,
            "city": destination,
            "latitude": float(last_node["latitude"]),
            "longitude": float(last_node["longitude"]),
        }
        added.append(
            PlannedDay(
                day=day_num,
                title=f"Extended Day {day_num}: More of {destination}",
                items=day_items,
                weather=weather,
                dayRouteDistanceKm=round(day_km, 2),
                dayDriveMinutes=day_mins,
            )
        )
    return added
