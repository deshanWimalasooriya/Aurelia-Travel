"""ML Scorer loading LightGBM / Scikit-Learn trip_ranker.joblib with heuristic fallback."""

from __future__ import annotations

from pathlib import Path
from typing import Any, Dict, List

import joblib
import numpy as np

from app.config import settings
from app.feature_engineer import FEATURE_COLUMNS


class TripMLScorer:
    """Scores candidate tourist places and hotels for a given travel context."""

    def __init__(self) -> None:
        self.model = None
        self.model_type = "deterministic-heuristic"
        self.load_model()

    def load_model(self) -> None:
        artifact = Path(settings.model_artifact_path)
        if artifact.exists():
            try:
                loaded = joblib.load(artifact)
                self.model = loaded.get("model") if isinstance(loaded, dict) else loaded
                self.model_type = loaded.get("model_type", type(self.model).__name__) if isinstance(loaded, dict) else type(self.model).__name__
            except Exception:
                self.model = None
                self.model_type = "deterministic-heuristic"

    def score_features(self, feature_rows: List[Dict[str, float]]) -> List[float]:
        if not feature_rows:
            return []

        if self.model is not None:
            try:
                matrix = np.array([[row[col] for col in FEATURE_COLUMNS] for row in feature_rows], dtype=float)
                preds = self.model.predict(matrix)
                # Blend ML prediction with hard vehicle compatibility gate
                scores: List[float] = []
                for idx, pred in enumerate(preds):
                    veh = feature_rows[idx]["vehicle_compatible"]
                    scores.append(round(float(pred) * (1.0 if veh > 0 else 0.15), 4))
                return scores
            except Exception:
                pass

        return [self._heuristic_score(row) for row in feature_rows]

    @staticmethod
    def _heuristic_score(f: Dict[str, float]) -> float:
        base = (
            f["vibe_overlap_ratio"] * 3.8
            + f["weather_suitability_score"] * 3.0
            + f["partner_match"] * 1.4
            + (f["rating"] / 5.0) * 1.6
            + (f["popularity_score"] / 10.0) * 1.2
            + f["text_keyword_bonus"] * 1.5
            - max(0.0, f["budget_ratio"] - 1.0) * 1.8
        )
        if f["vehicle_compatible"] <= 0.0:
            base *= 0.15
        return round(max(0.1, base), 4)


scorer = TripMLScorer()
