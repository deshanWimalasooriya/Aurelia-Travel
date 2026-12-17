"""Runtime configuration for the Aurelia Travel ML microservice."""

import os
from pathlib import Path
from pydantic import BaseModel


class Settings(BaseModel):
    app_env: str = os.getenv("APP_ENV", "development")
    port: int = int(os.getenv("PORT", "8000"))
    supabase_db_url: str = os.getenv("SUPABASE_DB_URL", "")
    supabase_url: str = os.getenv("SUPABASE_URL", "")
    supabase_service_role_key: str = os.getenv("SUPABASE_SERVICE_ROLE_KEY", "")
    supabase_ml_bucket: str = os.getenv("SUPABASE_ML_BUCKET", "ml-artifacts")
    open_meteo_base_url: str = os.getenv(
        "OPEN_METEO_BASE_URL", "https://api.open-meteo.com/v1/forecast"
    )
    weather_cache_ttl_hours: int = int(os.getenv("WEATHER_CACHE_TTL_HOURS", "4"))
    model_artifact_path: str = os.getenv(
        "MODEL_ARTIFACT_PATH",
        str(Path(__file__).resolve().parent.parent / "models" / "trip_ranker.joblib"),
    )


settings = Settings()
