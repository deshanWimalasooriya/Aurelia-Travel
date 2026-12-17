"""Generates training scenarios combining Supabase places, weather conditions, and feedback logs."""

from __future__ import annotations

import random
import sys
from pathlib import Path
from typing import Dict, List

import pandas as pd

ROOT_DIR = Path(__file__).resolve().parent.parent
if str(ROOT_DIR) not in sys.path:
    sys.path.insert(0, str(ROOT_DIR))

from app.db import fetch_places, get_connection
from app.feature_engineer import FEATURE_COLUMNS, extract_place_features
from app.schemas import WeatherSnapshot

VIBE_POOL = ["Chill", "Calm", "Adventure", "Nature", "Culture", "Beach", "Romantic"]
PARTNER_POOL = ["Solo", "Couple", "Friends", "Family"]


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
                WHERE reference_id IS NOT NULL AND item_type = 'PLACE'
                GROUP BY reference_id
                """
            )
            for ref_id, avg_reward in cur.fetchall():
                rewards[int(ref_id)] = float(avg_reward)
    except Exception:
        pass
    finally:
        conn.close()
    return rewards


def build_training_dataframe(num_scenarios: int = 450, seed: int = 42) -> pd.DataFrame:
    rng = random.Random(seed)
    places = fetch_places()
    feedback_rewards = _load_feedback_rewards()
    rows: List[Dict[str, float]] = []

    for _ in range(num_scenarios):
        vibes = rng.sample(VIBE_POOL, k=rng.choice([1, 2]))
        partners = rng.choice(PARTNER_POOL)
        budget = rng.uniform(120.0, 950.0)
        days = rng.randint(1, 5)
        has_vehicle = rng.choice([True, False])
        rain_prob = rng.choice([10.0, 20.0, 35.0, 65.0, 85.0])
        weather = WeatherSnapshot(
            condition="Showers" if rain_prob >= 60 else "Clear",
            tempMaxC=26.5 if rain_prob >= 60 else 30.0,
            rainProbability=rain_prob,
            precipitationMm=8.0 if rain_prob >= 60 else 0.2,
            source="synthetic-training",
        )

        for place in places:
            feats = extract_place_features(
                place=place,
                user_vibes=vibes,
                partners=partners,
                daily_budget=budget / days,
                has_vehicle=has_vehicle,
                weather=weather,
            )
            # Target relevance label [0..10] + historical user feedback signal
            label = (
                feats["vibe_overlap_ratio"] * 4.0
                + feats["weather_suitability_score"] * 3.0
                + feats["partner_match"] * 1.2
                + (feats["rating"] / 5.0) * 1.3
                + (feats["popularity_score"] / 10.0) * 0.8
                - max(0.0, feats["budget_ratio"] - 1.0) * 1.6
                + rng.uniform(-0.25, 0.25)
            )
            if feats["vehicle_compatible"] <= 0.0:
                label *= 0.1
            label += feedback_rewards.get(int(place["id"]), 0.0) * 1.2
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
