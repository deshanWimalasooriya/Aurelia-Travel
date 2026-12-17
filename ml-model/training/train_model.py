"""Trains and evaluates the trip ranker model (LightGBM preferred, HistGradientBoosting fallback)."""

from __future__ import annotations

import sys
from pathlib import Path

import joblib
from sklearn.metrics import mean_absolute_error, r2_score
from sklearn.model_selection import train_test_split

ROOT_DIR = Path(__file__).resolve().parent.parent
if str(ROOT_DIR) not in sys.path:
    sys.path.insert(0, str(ROOT_DIR))

from app.config import settings
from app.feature_engineer import FEATURE_COLUMNS
from training.generate_dataset import build_training_dataframe


def train_and_save() -> Path:
    df = build_training_dataframe(num_scenarios=450)
    X = df[FEATURE_COLUMNS].to_numpy(dtype=float)
    y = df["target_score"].to_numpy(dtype=float)

    X_train, X_test, y_train, y_test = train_test_split(X, y, test_size=0.2, random_state=42)

    try:
        from lightgbm import LGBMRegressor

        model = LGBMRegressor(
            n_estimators=160,
            learning_rate=0.06,
            max_depth=6,
            num_leaves=31,
            random_state=42,
            verbose=-1,
        )
        model_type = "LightGBM"
    except ImportError:
        from sklearn.ensemble import HistGradientBoostingRegressor

        model = HistGradientBoostingRegressor(
            max_iter=160,
            learning_rate=0.06,
            max_depth=6,
            random_state=42,
        )
        model_type = "HistGradientBoostingRegressor"

    model.fit(X_train, y_train)
    preds = model.predict(X_test)
    mae = mean_absolute_error(y_test, preds)
    r2 = r2_score(y_test, preds)

    out_path = Path(settings.model_artifact_path)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    joblib.dump(
        {
            "model": model,
            "model_type": model_type,
            "feature_columns": FEATURE_COLUMNS,
            "metrics": {"mae": round(float(mae), 4), "r2": round(float(r2), 4)},
        },
        out_path,
    )
    print(f"Trained {model_type} ranker -> MAE={mae:.4f}, R2={r2:.4f} | Saved to {out_path}")
    return out_path


if __name__ == "__main__":
    train_and_save()
