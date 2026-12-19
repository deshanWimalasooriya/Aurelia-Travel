"""Open-Meteo Free Forecast API client with DB/in-memory caching and Sri Lanka monsoon fallback."""

from __future__ import annotations

import asyncio
from datetime import date, datetime, timedelta, timezone
from typing import Dict, List, Optional, Tuple

import httpx

from app.config import settings
from app.db import HUB_COORDINATES, fetch_cached_weather, upsert_cached_weather
from app.schemas import WeatherSnapshot

_MEMORY_CACHE: Dict[Tuple[str, date], Tuple[datetime, WeatherSnapshot]] = {}


def _wmo_label(code: int, rain_prob: float) -> str:
    if code >= 95:
        return "Thunderstorms"
    if code >= 61 or rain_prob >= 65:
        return "Showers / Rainy"
    if code >= 51 or rain_prob >= 40:
        return "Light Drizzle / Cloudy"
    if code in (1, 2, 3):
        return "Partly Cloudy"
    return "Clear & Sunny"


def _seasonal_monsoon_fallback(city: str, target_date: date) -> WeatherSnapshot:
    """Provides realistic Sri Lanka Yala (May-Sep SW) / Maha (Nov-Feb NE) seasonal weather fallback."""
    month = target_date.month
    hill_cities = {"Ella", "Nuwara Eliya", "Kandy"}
    sw_cities = {"Galle", "Mirissa", "Colombo"}
    ne_cities = {"Trincomalee", "Jaffna", "Sigiriya"}

    if city in sw_cities and month in (5, 6, 7, 8, 9):
        rain_prob, precip, temp, code = 68.0, 12.4, 29.0, 61
    elif city in ne_cities and month in (11, 12, 1):
        rain_prob, precip, temp, code = 64.0, 10.2, 28.0, 61
    elif city in hill_cities:
        rain_prob, precip, temp, code = 35.0, 3.2, 22.5, 2
    else:
        rain_prob, precip, temp, code = 18.0, 0.5, 30.5, 1

    label = _wmo_label(code, rain_prob)
    advisory = (
        "Rain likely — indoor cultural gems and covered tea lounges boosted."
        if rain_prob >= 55
        else "Great outdoor sightseeing conditions expected."
    )
    return WeatherSnapshot(
        condition=label,
        tempMaxC=temp,
        rainProbability=rain_prob,
        precipitationMm=precip,
        source="seasonal-monsoon-fallback",
        advisory=advisory,
    )


async def get_hub_weather(
    city: str,
    lat: Optional[float] = None,
    lng: Optional[float] = None,
    target_date: Optional[date] = None,
) -> WeatherSnapshot:
    if target_date is None:
        target_date = date.today() + timedelta(days=1)

    if lat is None or lng is None:
        lat, lng = HUB_COORDINATES.get(city, (7.8731, 80.7718))

    cache_key = (city.lower(), target_date)
    now = datetime.now(timezone.utc)
    if cache_key in _MEMORY_CACHE:
        cached_at, snap = _MEMORY_CACHE[cache_key]
        if (now - cached_at).total_seconds() < settings.weather_cache_ttl_hours * 3600:
            return snap

    db_row = fetch_cached_weather(city.lower(), target_date, settings.weather_cache_ttl_hours)
    if db_row is not None:
        rain_prob = float(db_row["precipitation_probability_max"])
        snap = WeatherSnapshot(
            condition=db_row["condition_label"],
            tempMaxC=float(db_row["temperature_2m_max"]),
            rainProbability=rain_prob,
            precipitationMm=float(db_row["precipitation_sum"]),
            source="supabase-weather-cache",
            advisory=(
                "Rain likely — indoor & low-weather-sensitivity stops prioritized."
                if rain_prob >= 55
                else "Favorable conditions for outdoor exploration."
            ),
        )
        _MEMORY_CACHE[cache_key] = (now, snap)
        return snap

    try:
        date_str = target_date.isoformat()
        params = {
            "latitude": lat,
            "longitude": lng,
            "daily": "weather_code,temperature_2m_max,precipitation_sum,precipitation_probability_max",
            "timezone": "Asia/Colombo",
            "start_date": date_str,
            "end_date": date_str,
        }
        async with httpx.AsyncClient(timeout=4.0) as client:
            resp = await client.get(settings.open_meteo_base_url, params=params)
            resp.raise_for_status()
            data = resp.json()

        daily = data.get("daily", {})
        rain_prob = float((daily.get("precipitation_probability_max") or [20.0])[0] or 20.0)
        precip_sum = float((daily.get("precipitation_sum") or [0.0])[0] or 0.0)
        temp_max = float((daily.get("temperature_2m_max") or [28.0])[0] or 28.0)
        code = int((daily.get("weather_code") or [1])[0] or 1)
        label = _wmo_label(code, rain_prob)
        advisory = (
            "Rain likely — covered cultural experiences and tea estates prioritized."
            if rain_prob >= 55
            else "Clear to mild skies — ideal for outdoor viewpoints and trails."
        )
        snap = WeatherSnapshot(
            condition=label,
            tempMaxC=round(temp_max, 1),
            rainProbability=round(rain_prob, 1),
            precipitationMm=round(precip_sum, 1),
            source="open-meteo-live",
            advisory=advisory,
        )
        _MEMORY_CACHE[cache_key] = (now, snap)
        upsert_cached_weather(
            {
                "location_key": city.lower(),
                "forecast_date": target_date,
                "latitude": lat,
                "longitude": lng,
                "precipitation_probability_max": snap.rainProbability,
                "precipitation_sum": snap.precipitationMm,
                "temperature_2m_max": snap.tempMaxC,
                "weather_code": code,
                "condition_label": label,
            }
        )
        return snap
    except Exception:
        snap = _seasonal_monsoon_fallback(city, target_date)
        _MEMORY_CACHE[cache_key] = (now, snap)
        return snap


async def get_multi_hub_weather(cities: List[str], target_date: Optional[date] = None) -> Dict[str, WeatherSnapshot]:
    # Looked up together: one by one, ten uncached cities took about 10 s, close enough to the
    # backend's 12 s limit that the first plan of the day fell back to the non-ML planner.
    unique = list(dict.fromkeys(cities))
    snapshots = await asyncio.gather(*(get_hub_weather(city, target_date=target_date) for city in unique))
    return dict(zip(unique, snapshots))
