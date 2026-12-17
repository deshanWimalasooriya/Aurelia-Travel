"""Generates training scenarios combining Supabase places, hotels, personalization profiles, and behavior events."""

from __future__ import annotations

import random
import sys
from pathlib import Path
from typing import Dict, List

import pandas as pd

ROOT_DIR = Path(__file__).resolve().parent.parent
if str(ROOT_DIR) not in sys.path:
    sys.path.insert(0, str(ROOT_DIR))

from app.db import HUB_COORDINATES, fetch_hotels, fetch_places, get_connection
from app.feature_engineer import (
    FEATURE_COLUMNS,
    compute_weather_suitability,
    extract_place_features,
    haversine_km,
)
from app.schemas import WeatherSnapshot
from app.services.hotel_matcher import build_hotel_profile_text, compute_description_match_score

VIBE_POOL = ["Chill", "Calm", "Adventure", "Nature", "Culture", "Beach", "Romantic"]
PARTNER_POOL = ["Solo", "Couple", "Friends", "Family"]
ACCOM_PROMPTS = [
    "quiet boutique villa with infinity pool and mountain view",
    "beachfront resort relaxing sunset ocean breeze",
    "historic heritage manor colonial tea gardens spa",
    "affordable cozy eco cabins near hiking trails",
    "family friendly lakeside luxury suite with breakfast",
]


def _load_feedback_rewards() -> Dict[int, float]:
    rewards: Dict[int, float] = {}
    conn = get_connection()
    if conn is None:
        return rewards
    try:
        with conn.cursor() as cur:
            cur.execute(
                """
                SELECT reference_id, AVG(reward_signal)
                FROM ml_feedback_logs
                WHERE reference_id IS NOT NULL
                GROUP BY reference_id
                """
            )
            for ref_id, avg_reward in cur.fetchall():
                rewards[int(ref_id)] = float(avg_reward)

            # Also ingest implicit preference signals from trip_behavior_events
            cur.execute(
                """
                SELECT
                    (new_item_json->>'reference_id')::bigint AS ref_id,
                    COUNT(*) AS chosen_count
                FROM trip_behavior_events
                WHERE new_item_json IS NOT NULL
                  AND (new_item_json->>'reference_id') ~ '^[0-9]+$'
                GROUP BY (new_item_json->>'reference_id')::bigint
                """
            )
            for ref_id, cnt in cur.fetchall():
                rewards[int(ref_id)] = rewards.get(int(ref_id), 0.0) + min(1.5, float(cnt) * 0.25)
    except Exception:
        pass
    finally:
        conn.close()
    return rewards


def build_training_dataframe(num_scenarios: int = 450, seed: int = 42) -> pd.DataFrame:
    rng = random.Random(seed)
    places = fetch_places()
    hotels = fetch_hotels()
    feedback_rewards = _load_feedback_rewards()
    rows: List[Dict[str, float]] = []

    for _ in range(num_scenarios):
        vibes = rng.sample(VIBE_POOL, k=rng.choice([1, 2]))
        partners = rng.choice(PARTNER_POOL)
        budget = rng.uniform(120.0, 950.0)
        days = rng.randint(1, 5)
        has_vehicle = rng.choice([True, False])
        rain_prob = rng.choice([10.0, 20.0, 35.0, 65.0, 85.0])
        luxury_affinity = round(rng.uniform(0.15, 0.95), 2)
        accom_desc = rng.choice(ACCOM_PROMPTS)

        user_profile = {
            "luxury_affinity_score": luxury_affinity,
            "vibe_weights": {v.lower(): rng.uniform(0.35, 0.9) for v in VIBE_POOL},
        }
        weather = WeatherSnapshot(
            condition="Showers" if rain_prob >= 60 else "Clear",
            tempMaxC=26.5 if rain_prob >= 60 else 30.0,
            rainProbability=rain_prob,
            precipitationMm=8.0 if rain_prob >= 60 else 0.2,
            source="synthetic-training",
        )

        for place in places:
            hub_coords = HUB_COORDINATES.get(place["city"], (7.8731, 80.7718))
            feats = extract_place_features(
                place=place,
                user_vibes=vibes,
                partners=partners,
                daily_budget=budget / days,
                has_vehicle=has_vehicle,
                weather=weather,
                description=accom_desc,
                user_profile=user_profile,
                anchor_coords=hub_coords,
            )
            label = (
                feats["vibe_alignment_score"] * 3.8
                + feats["weather_suitability_score"] * 2.8
                + feats["partner_match"] * 1.2
                + (feats["rating"] / 5.0) * 1.3
                + (feats["popularity_score"] / 10.0) * 0.8
                + feats["description_match_score"] * 1.4
                - max(0.0, feats["budget_fit_ratio"] - 1.0) * 1.6
                - min(25.0, feats["route_proximity_km"]) * 0.03
                + rng.uniform(-0.2, 0.2)
            )
            if feats["vehicle_compatible"] <= 0.0:
                label *= 0.1
            label += feedback_rewards.get(int(place["id"]), 0.0) * 1.2
            feats["target_score"] = round(max(0.0, min(10.0, label)), 4)
            rows.append(feats)

        # Include hotel ranking samples so trip_ranker.joblib learns hotel personalization too
        for hotel in hotels:
            hub_coords = HUB_COORDINATES.get(hotel["city"], (7.8731, 80.7718))
            h_text = build_hotel_profile_text(hotel)
            desc_match = compute_description_match_score(accom_desc, h_text, 0.35)
            price = float(hotel.get("price_per_night", 150.0))
            budget_fit = min(2.0, price / max(50.0, (budget / days) * 0.65))
            dist_km = haversine_km(hub_coords[0], hub_coords[1], hotel["latitude"], hotel["longitude"])
            stars = int(hotel.get("star_rating", 4) or 4)
            is_lux = 1.0 if stars >= 5 or price >= 180.0 else 0.35

            feats = {
                "vibe_overlap_ratio": 0.65,
                "partner_match": 0.9,
                "budget_ratio": round(budget_fit, 4),
                "vehicle_compatible": 1.0,
                "is_indoor": 1.0,
                "weather_sensitivity_num": 0.1,
                "rain_probability": round(rain_prob / 100.0, 4),
                "weather_suitability_score": compute_weather_suitability(True, "low", weather),
                "rating": float(hotel.get("rating", 4.6)),
                "popularity_score": 8.5,
                "duration_hours": 10.0,
                "text_keyword_bonus": desc_match,
                "description_match_score": desc_match,
                "luxury_affinity_score": luxury_affinity,
                "vibe_alignment_score": 0.65,
                "route_proximity_km": round(dist_km, 2),
                "budget_fit_ratio": round(budget_fit, 4),
            }
            within_budget = 1.0 if budget_fit <= 1.2 else 0.25
            label = (
                desc_match * 4.2
                + (luxury_affinity * is_lux * within_budget) * 2.6
                + (feats["rating"] / 5.0) * 1.6
                - max(0.0, budget_fit - 1.1) * 2.0
                - min(20.0, dist_km) * 0.04
                + feedback_rewards.get(int(hotel["id"]), 0.0) * 1.2
                + rng.uniform(-0.2, 0.2)
            )
            feats["target_score"] = round(max(0.0, min(10.0, label)), 4)
            rows.append(feats)

    df = pd.DataFrame(rows)
    return df[FEATURE_COLUMNS + ["target_score"]]


if __name__ == "__main__":
    out_path = ROOT_DIR / "models" / "training_dataset.csv"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    df = build_training_dataframe()
    df.to_csv(out_path, index=False)
    print(f"Generated {len(df)} training rows -> {out_path}")
