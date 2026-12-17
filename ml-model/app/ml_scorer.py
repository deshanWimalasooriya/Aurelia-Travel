"""ML Scorer loading LightGBM / Scikit-Learn trip_ranker.joblib with heuristic fallback."""

from __future__ import annotations

from pathlib import Path
from typing import Dict, List

import joblib
import numpy as np

from app.config import settings
from app.feature_engineer import FEATURE_COLUMNS


class TripMLScorer:
    """Scores candidate tourist places and hotels for a given travel context."""

    def __init__(self) -> None:
        self.model = None
        self.model_type = "deterministic-heuristic"
        self.model_features: List[str] = list(FEATURE_COLUMNS)
        self.load_model()

    def load_model(self) -> None:
        artifact = Path(settings.model_artifact_path)
        if artifact.exists():
            try:
                loaded = joblib.load(artifact)
                if isinstance(loaded, dict):
                    self.model = loaded.get("model")
                    self.model_type = loaded.get("model_type", type(self.model).__name__)
                    self.model_features = list(loaded.get("feature_columns") or FEATURE_COLUMNS)
                else:
                    self.model = loaded
                    self.model_type = type(self.model).__name__
            except Exception:
                self.model = None
                self.model_type = "deterministic-heuristic"

    def score_features(self, feature_rows: List[Dict[str, float]]) -> List[float]:
        if not feature_rows:
            return []

        if self.model is not None:
            try:
                cols = self.model_features or FEATURE_COLUMNS
                matrix = np.array([[row.get(col, 0.0) for col in cols] for row in feature_rows], dtype=float)
                preds = self.model.predict(matrix)
                scores: List[float] = []
                for idx, pred in enumerate(preds):
                    veh = feature_rows[idx].get("vehicle_compatible", 1.0)
                    scores.append(round(float(pred) * (1.0 if veh > 0 else 0.15), 4))
                return scores
            except Exception:
                pass

        return [self._heuristic_score(row) for row in feature_rows]

    @staticmethod
    def _heuristic_score(f: Dict[str, float]) -> float:
        base = (
            f.get("vibe_alignment_score", f.get("vibe_overlap_ratio", 0.5)) * 3.8
            + f.get("weather_suitability_score", 0.8) * 2.8
            + f.get("partner_match", 0.8) * 1.3
            + (f.get("rating", 4.5) / 5.0) * 1.6
            + (f.get("popularity_score", 7.5) / 10.0) * 1.1
            + f.get("description_match_score", f.get("text_keyword_bonus", 0.0)) * 2.2
            - max(0.0, f.get("budget_fit_ratio", f.get("budget_ratio", 1.0)) - 1.0) * 1.7
            - min(30.0, f.get("route_proximity_km", 5.0)) * 0.03
        )
        if f.get("vehicle_compatible", 1.0) <= 0.0:
            base *= 0.15
        return round(max(0.1, base), 4)


scorer = TripMLScorer()
