"""Feature engineering combining user preferences, learned profile weights, place/hotel attributes, and live weather."""

from __future__ import annotations

import math
from typing import Any, Dict, List, Optional

from app.schemas import WeatherSnapshot

FEATURE_COLUMNS: List[str] = [
    "vibe_overlap_ratio",
    "partner_match",
    "budget_ratio",
    "vehicle_compatible",
    "is_indoor",
    "weather_sensitivity_num",
    "rain_probability",
    "weather_suitability_score",
    "rating",
    "popularity_score",
    "duration_hours",
    "text_keyword_bonus",
    "description_match_score",
    "luxury_affinity_score",
    "vibe_alignment_score",
    "route_proximity_km",
    "budget_fit_ratio",
]


def _sensitivity_to_num(raw: str | None) -> float:
    mapping = {"low": 0.1, "medium": 0.5, "high": 0.95}
    return mapping.get((raw or "medium").lower(), 0.5)


def compute_weather_suitability(
    is_indoor: bool,
    weather_sensitivity: str,
    weather: WeatherSnapshot,
) -> float:
    """Computes a [0, 1] suitability score given live rain probability and shelter attributes."""
    rain_prob = max(0.0, min(100.0, float(weather.rainProbability))) / 100.0
    sens = _sensitivity_to_num(weather_sensitivity)

    if is_indoor:
        return round(min(1.0, 0.72 + 0.28 * rain_prob), 4)

    penalty = rain_prob * sens * 0.85
    return round(max(0.05, 1.0 - penalty), 4)


def extract_place_features(
    place: Dict[str, Any],
    user_vibes: List[str],
    partners: str,
    daily_budget: float,
    has_vehicle: bool,
    weather: WeatherSnapshot,
    description: str = "",
    user_profile: Optional[Dict[str, Any]] = None,
    anchor_coords: Optional[tuple[float, float]] = None,
) -> Dict[str, float]:
    place_vibes = [str(v).lower() for v in (place.get("vibe_tags") or [])]
    req_vibes = [str(v).lower() for v in (user_vibes or []) if v]
    if req_vibes:
        matches = sum(1 for v in req_vibes if v in place_vibes or v in str(place.get("category", "")).lower())
        vibe_overlap = matches / len(req_vibes)
    else:
        vibe_overlap = 0.5

    profile = user_profile or {}
    luxury_affinity = float(profile.get("luxury_affinity_score", profile.get("luxuryAffinityScore", 0.5)) or 0.5)
    luxury_affinity = max(0.0, min(1.0, luxury_affinity))
    vibe_weights = profile.get("vibe_weights", profile.get("vibeWeights", {})) or {}

    # Incorporate user's learned vibe_weights dynamically
    learned_vibe_scores = [float(vibe_weights.get(v, 0.5)) for v in place_vibes if v in vibe_weights]
    learned_vibe_avg = (sum(learned_vibe_scores) / len(learned_vibe_scores)) if learned_vibe_scores else 0.5
    vibe_alignment = round(min(1.0, (vibe_overlap * 0.65) + (learned_vibe_avg * 0.35)), 4)

    ideal_partners = [str(p).lower() for p in (place.get("ideal_partners") or ["solo", "couple", "friends", "family"])]
    partner_match = 1.0 if partners.lower() in ideal_partners else 0.35

    fee = float(place.get("entry_fee_usd", 0.0) or 0.0)
    budget_ratio = min(2.0, fee / max(10.0, daily_budget * 0.45))

    requires_veh = bool(place.get("requires_own_vehicle", False))
    road = str(place.get("road_accessibility", "easy")).lower()
    vehicle_compatible = 1.0 if (has_vehicle or (not requires_veh and road != "offroad")) else 0.0

    is_indoor = bool(place.get("is_indoor", False))
    wsens_str = str(place.get("weather_sensitivity", "medium"))
    wsens_num = _sensitivity_to_num(wsens_str)
    suitability = compute_weather_suitability(is_indoor, wsens_str, weather)

    kw_bonus = 0.0
    note = (description or "").strip().lower()
    if note:
        haystack = f"{place.get('name', '')} {place.get('category', '')} {place.get('description', '')}".lower()
        tokens = [t for t in note.replace(",", " ").split() if len(t) > 3]
        hits = sum(1 for t in tokens if t in haystack)
        kw_bonus = min(1.0, hits * 0.35)

    prox_km = 5.0
    if anchor_coords is not None:
        prox_km = round(haversine_km(anchor_coords[0], anchor_coords[1], float(place["latitude"]), float(place["longitude"])), 2)

    return {
        "vibe_overlap_ratio": round(vibe_overlap, 4),
        "partner_match": partner_match,
        "budget_ratio": round(budget_ratio, 4),
        "vehicle_compatible": vehicle_compatible,
        "is_indoor": 1.0 if is_indoor else 0.0,
        "weather_sensitivity_num": wsens_num,
        "rain_probability": round(float(weather.rainProbability) / 100.0, 4),
        "weather_suitability_score": suitability,
        "rating": float(place.get("rating", 4.5) or 4.5),
        "popularity_score": float(place.get("popularity_score", 7.5) or 7.5),
        "duration_hours": round(float(place.get("estimated_duration_mins", 90) or 90) / 60.0, 2),
        "text_keyword_bonus": kw_bonus,
        "description_match_score": kw_bonus,
        "luxury_affinity_score": round(luxury_affinity, 4),
        "vibe_alignment_score": vibe_alignment,
        "route_proximity_km": prox_km,
        "budget_fit_ratio": round(budget_ratio, 4),
    }


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return r * 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a))
