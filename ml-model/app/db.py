"""Supabase PostgreSQL data access layer with offline Sri Lanka fallback catalog."""

from __future__ import annotations

from datetime import date, datetime, timezone
from typing import Any, Dict, List, Optional

from app.config import settings

try:
    import psycopg2
    from psycopg2.extras import RealDictCursor
except ImportError:
    psycopg2 = None
    RealDictCursor = None


HUB_COORDINATES: Dict[str, tuple[float, float]] = {
    "Colombo": (6.9271, 79.8612),
    "Kandy": (7.2906, 80.6337),
    "Ella": (6.8667, 81.0466),
    "Galle": (6.0535, 80.2210),
    "Sigiriya": (7.9570, 80.7603),
    "Mirissa": (5.9483, 80.4716),
    "Nuwara Eliya": (6.9497, 80.7891),
    "Anuradhapura": (8.3114, 80.4037),
    "Trincomalee": (8.5874, 81.2152),
    "Jaffna": (9.6615, 80.0255),
}


FALLBACK_PLACES: List[Dict[str, Any]] = [
    {
        "id": 1, "name": "Nine Arches Bridge Demodara", "province": "Uva", "district": "Badulla", "city": "Ella",
        "category": "Culture", "latitude": 6.8768, "longitude": 81.0608, "vibe_tags": ["Chill", "Nature", "Romantic"],
        "ideal_partners": ["Solo", "Couple", "Friends", "Family"], "budget_tier": "budget", "entry_fee_usd": 0.0,
        "estimated_duration_mins": 90, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "morning", "crowd_level": "high", "is_indoor": False, "weather_sensitivity": "medium",
        "rating": 4.88, "popularity_score": 9.5, "description": "Iconic colonial railway viaduct framed by tea hills.",
        "image_url": "https://images.unsplash.com/photo-1546708973-b339540b5162?w=800",
    },
    {
        "id": 2, "name": "Halpewatte Tea Factory Experience", "province": "Uva", "district": "Badulla", "city": "Ella",
        "category": "Culture", "latitude": 6.8931, "longitude": 81.0510, "vibe_tags": ["Calm", "Chill", "Culture"],
        "ideal_partners": ["Solo", "Couple", "Family"], "budget_tier": "budget", "entry_fee_usd": 7.0,
        "estimated_duration_mins": 90, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "afternoon", "crowd_level": "low", "is_indoor": True, "weather_sensitivity": "low",
        "rating": 4.70, "popularity_score": 8.3, "description": "Covered artisan tea factory tour ideal in hill mist.",
        "image_url": "https://images.unsplash.com/photo-1556742049-0cfed4f6a45d?w=800",
    },
    {
        "id": 3, "name": "Little Adams Peak Ridge Walk", "province": "Uva", "district": "Badulla", "city": "Ella",
        "category": "Nature", "latitude": 6.8682, "longitude": 81.0574, "vibe_tags": ["Nature", "Adventure", "Chill"],
        "ideal_partners": ["Solo", "Couple", "Friends"], "budget_tier": "budget", "entry_fee_usd": 0.0,
        "estimated_duration_mins": 110, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "sunset", "crowd_level": "medium", "is_indoor": False, "weather_sensitivity": "high",
        "rating": 4.82, "popularity_score": 9.1, "description": "Scenic tea-ridge trail overlooking Ella Gap.",
        "image_url": "https://images.unsplash.com/photo-1501785888041-af3ef285b470?w=800",
    },
    {
        "id": 4, "name": "Temple of the Sacred Tooth Relic", "province": "Central", "district": "Kandy", "city": "Kandy",
        "category": "Culture", "latitude": 7.2936, "longitude": 80.6413, "vibe_tags": ["Culture", "Calm", "Romantic"],
        "ideal_partners": ["Solo", "Couple", "Friends", "Family"], "budget_tier": "budget", "entry_fee_usd": 8.0,
        "estimated_duration_mins": 120, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "morning", "crowd_level": "high", "is_indoor": True, "weather_sensitivity": "low",
        "rating": 4.90, "popularity_score": 9.6, "description": "UNESCO Buddhist shrine with richly carved indoor halls.",
        "image_url": "https://images.unsplash.com/photo-1588598198321-9735fd52455b?w=800",
    },
    {
        "id": 5, "name": "Royal Botanic Gardens Peradeniya", "province": "Central", "district": "Kandy", "city": "Kandy",
        "category": "Nature", "latitude": 7.2683, "longitude": 80.5966, "vibe_tags": ["Chill", "Calm", "Nature"],
        "ideal_partners": ["Couple", "Family", "Solo"], "budget_tier": "budget", "entry_fee_usd": 10.0,
        "estimated_duration_mins": 150, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "morning", "crowd_level": "medium", "is_indoor": False, "weather_sensitivity": "medium",
        "rating": 4.75, "popularity_score": 8.9, "description": "Lush Mahaweli riverside botanical avenues & orchid pavilion.",
        "image_url": "https://images.unsplash.com/photo-1596402184320-417e7178b2cd?w=800",
    },
    {
        "id": 6, "name": "Udawattakele Heritage Tea Lounge", "province": "Central", "district": "Kandy", "city": "Kandy",
        "category": "Culture", "latitude": 7.2981, "longitude": 80.6442, "vibe_tags": ["Chill", "Calm", "Culture"],
        "ideal_partners": ["Solo", "Couple"], "budget_tier": "mid", "entry_fee_usd": 6.0,
        "estimated_duration_mins": 90, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "afternoon", "crowd_level": "low", "is_indoor": True, "weather_sensitivity": "low",
        "rating": 4.60, "popularity_score": 7.8, "description": "Sheltered tea tasting room & hillside heritage gallery.",
        "image_url": "https://images.unsplash.com/photo-1544787219-7f47ccb76574?w=800",
    },
    {
        "id": 7, "name": "Galle Fort Ramparts & Lighthouse", "province": "Southern", "district": "Galle", "city": "Galle",
        "category": "History", "latitude": 6.0246, "longitude": 80.2194, "vibe_tags": ["Chill", "Culture", "Romantic"],
        "ideal_partners": ["Solo", "Couple", "Friends", "Family"], "budget_tier": "budget", "entry_fee_usd": 0.0,
        "estimated_duration_mins": 120, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "sunset", "crowd_level": "high", "is_indoor": False, "weather_sensitivity": "medium",
        "rating": 4.90, "popularity_score": 9.7, "description": "Coastal Dutch colonial ramparts lined with cafes.",
        "image_url": "https://images.unsplash.com/photo-1586861635167-e5223aadc9fe?w=800",
    },
    {
        "id": 8, "name": "Galle Maritime Archaeology Museum", "province": "Southern", "district": "Galle", "city": "Galle",
        "category": "History", "latitude": 6.0261, "longitude": 80.2165, "vibe_tags": ["Culture", "Calm"],
        "ideal_partners": ["Solo", "Couple", "Family"], "budget_tier": "budget", "entry_fee_usd": 4.0,
        "estimated_duration_mins": 75, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "afternoon", "crowd_level": "low", "is_indoor": True, "weather_sensitivity": "low",
        "rating": 4.55, "popularity_score": 7.9, "description": "Indoor museum inside a 17th-century Dutch warehouse.",
        "image_url": "https://images.unsplash.com/photo-1566127444979-b3d2b654e3d7?w=800",
    },
    {
        "id": 9, "name": "Coconut Tree Hill Mirissa", "province": "Southern", "district": "Matara", "city": "Mirissa",
        "category": "Beach", "latitude": 5.9438, "longitude": 80.4648, "vibe_tags": ["Beach", "Chill", "Romantic"],
        "ideal_partners": ["Couple", "Friends", "Solo"], "budget_tier": "budget", "entry_fee_usd": 0.0,
        "estimated_duration_mins": 75, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "sunset", "crowd_level": "high", "is_indoor": False, "weather_sensitivity": "high",
        "rating": 4.76, "popularity_score": 9.3, "description": "Palm headland overlooking turquoise Indian Ocean bays.",
        "image_url": "https://images.unsplash.com/photo-1507525428034-b723cf961d3e?w=800",
    },
    {
        "id": 10, "name": "Sigiriya Lion Rock Fortress", "province": "Central", "district": "Matale", "city": "Sigiriya",
        "category": "History", "latitude": 7.9570, "longitude": 80.7603, "vibe_tags": ["Adventure", "Culture", "Nature"],
        "ideal_partners": ["Solo", "Couple", "Friends", "Family"], "budget_tier": "luxury", "entry_fee_usd": 36.0,
        "estimated_duration_mins": 210, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "morning", "crowd_level": "high", "is_indoor": False, "weather_sensitivity": "high",
        "rating": 4.95, "popularity_score": 9.9, "description": "5th-century royal sky fortress rising from the jungle.",
        "image_url": "https://images.unsplash.com/photo-1586613835341-78c143aef52c?w=800",
    },
    {
        "id": 11, "name": "Dambulla Royal Cave Temple", "province": "Central", "district": "Matale", "city": "Sigiriya",
        "category": "Culture", "latitude": 7.8567, "longitude": 80.6491, "vibe_tags": ["Culture", "Calm"],
        "ideal_partners": ["Solo", "Couple", "Family"], "budget_tier": "budget", "entry_fee_usd": 8.0,
        "estimated_duration_mins": 110, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "afternoon", "crowd_level": "medium", "is_indoor": True, "weather_sensitivity": "low",
        "rating": 4.80, "popularity_score": 9.0, "description": "Sheltered UNESCO rock-cave murals and sanctuaries.",
        "image_url": "https://images.unsplash.com/photo-1625736300986-2a1d1f2f0d92?w=800",
    },
    {
        "id": 12, "name": "Pedro Tea Estate & Factory Tour", "province": "Central", "district": "Nuwara Eliya", "city": "Nuwara Eliya",
        "category": "Culture", "latitude": 6.9602, "longitude": 80.7932, "vibe_tags": ["Chill", "Calm", "Culture"],
        "ideal_partners": ["Solo", "Couple", "Family"], "budget_tier": "budget", "entry_fee_usd": 5.0,
        "estimated_duration_mins": 90, "requires_own_vehicle": False, "road_accessibility": "easy",
        "best_time_of_day": "morning", "crowd_level": "low", "is_indoor": True, "weather_sensitivity": "low",
        "rating": 4.65, "popularity_score": 8.4, "description": "Misty highland tea estate with covered tasting pavilion.",
        "image_url": "https://images.unsplash.com/photo-1587595431973-160d0d94add1?w=800",
    },
]

FALLBACK_HOTELS: List[Dict[str, Any]] = [
    {"id": 1, "name": "Nine Skies Mountain Villa", "city": "Ella", "latitude": 6.8667, "longitude": 81.0466, "price_per_night": 95.0, "rating": 4.85, "description": "Tea-estate boutique stay overlooking Ella Gap.", "image_url": "https://images.unsplash.com/photo-1566073771259-6a8506099945?w=800"},
    {"id": 2, "name": "Ella Cloud Ridge Cabins", "city": "Ella", "latitude": 6.8752, "longitude": 81.0535, "price_per_night": 75.0, "rating": 4.65, "description": "Cozy ridge eco-cabins near Little Adams Peak.", "image_url": "https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?w=800"},
    {"id": 3, "name": "Galle Heritage Courtyard", "city": "Galle", "latitude": 6.0268, "longitude": 80.2175, "price_per_night": 110.0, "rating": 4.90, "description": "Restored Dutch colonial courtyard inside Galle Fort.", "image_url": "https://images.unsplash.com/photo-1582719508461-905c673771fd?w=800"},
    {"id": 4, "name": "Kandy Royal Lakeview Hotel", "city": "Kandy", "latitude": 7.2912, "longitude": 80.6401, "price_per_night": 85.0, "rating": 4.62, "description": "Lakeside luxury steps from Temple of the Tooth.", "image_url": "https://images.unsplash.com/photo-1542314831-068cd1dbfeeb?w=800"},
    {"id": 5, "name": "Sigiriya Sanctuary Lodge", "city": "Sigiriya", "latitude": 7.9510, "longitude": 80.7420, "price_per_night": 120.0, "rating": 4.82, "description": "Jungle resort facing Lion Rock fortress.", "image_url": "https://images.unsplash.com/photo-1571896349842-33c89424de2d?w=800"},
    {"id": 6, "name": "Mirissa Palm Cove Suites", "city": "Mirissa", "latitude": 5.9483, "longitude": 80.4590, "price_per_night": 90.0, "rating": 4.71, "description": "Beachfront suites steps from Coconut Tree Hill.", "image_url": "https://images.unsplash.com/photo-1507525428034-b723cf961d3e?w=800"},
    {"id": 7, "name": "Nuwara Eliya Grand Tea Manor", "city": "Nuwara Eliya", "latitude": 6.9685, "longitude": 80.7661, "price_per_night": 105.0, "rating": 4.78, "description": "Colonial hill-country manor near Gregory Lake.", "image_url": "https://images.unsplash.com/photo-1564501049412-61c2a3083791?w=800"},
]


def get_connection():
    if psycopg2 is None or not settings.supabase_db_url:
        return None
    return psycopg2.connect(settings.supabase_db_url, connect_timeout=5)


def fetch_places(city: Optional[str] = None) -> List[Dict[str, Any]]:
    conn = None
    try:
        conn = get_connection()
        if conn is not None:
            with conn.cursor(cursor_factory=RealDictCursor) as cur:
                if city:
                    cur.execute(
                        "SELECT * FROM tourist_places WHERE is_active = TRUE AND LOWER(city) = LOWER(%s)",
                        (city,),
                    )
                else:
                    cur.execute("SELECT * FROM tourist_places WHERE is_active = TRUE")
                rows = [dict(r) for r in cur.fetchall()]
                if rows:
                    for r in rows:
                        r["latitude"] = float(r["latitude"])
                        r["longitude"] = float(r["longitude"])
                        r["entry_fee_usd"] = float(r.get("entry_fee_usd", 0.0))
                        r["rating"] = float(r.get("rating", 4.5))
                        r["popularity_score"] = float(r.get("popularity_score", 7.5))
                    return rows
    except Exception:
        pass
    finally:
        if conn is not None:
            conn.close()

    if city:
        filtered = [p for p in FALLBACK_PLACES if p["city"].lower() == city.lower()]
        return filtered if filtered else FALLBACK_PLACES
    return FALLBACK_PLACES


def fetch_hotels(city: Optional[str] = None) -> List[Dict[str, Any]]:
    conn = None
    try:
        conn = get_connection()
        if conn is not None:
            with conn.cursor(cursor_factory=RealDictCursor) as cur:
                sql = """
                    SELECT h.id, h.name, h.city, h.latitude, h.longitude, h.rating, h.description,
                           COALESCE(MIN(r.price_per_night), 85.00) AS price_per_night,
                           COALESCE((SELECT hi.image_url FROM hotel_images hi WHERE hi.hotel_id = h.id ORDER BY hi.display_order ASC LIMIT 1),
                                    'https://images.unsplash.com/photo-1566073771259-6a8506099945?w=800') AS image_url
                    FROM hotels h
                    LEFT JOIN rooms r ON r.hotel_id = h.id AND r.is_active = TRUE
                    WHERE h.is_active = TRUE
                """
                params: tuple[Any, ...] = ()
                if city:
                    sql += " AND LOWER(h.city) = LOWER(%s)"
                    params = (city,)
                sql += " GROUP BY h.id"
                cur.execute(sql, params)
                rows = [dict(r) for r in cur.fetchall()]
                if rows:
                    for r in rows:
                        r["latitude"] = float(r["latitude"])
                        r["longitude"] = float(r["longitude"])
                        r["price_per_night"] = float(r.get("price_per_night", 85.0))
                        r["rating"] = float(r.get("rating", 4.5))
                    return rows
    except Exception:
        pass
    finally:
        if conn is not None:
            conn.close()

    if city:
        filtered = [h for h in FALLBACK_HOTELS if h["city"].lower() == city.lower()]
        return filtered if filtered else FALLBACK_HOTELS
    return FALLBACK_HOTELS


def fetch_cached_weather(location_key: str, forecast_date: date, ttl_hours: int) -> Optional[Dict[str, Any]]:
    conn = None
    try:
        conn = get_connection()
        if conn is None:
            return None
        with conn.cursor(cursor_factory=RealDictCursor) as cur:
            cur.execute(
                """
                SELECT * FROM weather_cache
                WHERE location_key = %s AND forecast_date = %s
                LIMIT 1
                """,
                (location_key, forecast_date),
            )
            row = cur.fetchone()
            if not row:
                return None
            fetched_at = row["fetched_at"]
            age_hours = (datetime.now(timezone.utc) - fetched_at).total_seconds() / 3600.0
            if age_hours > ttl_hours:
                return None
            return dict(row)
    except Exception:
        return None
    finally:
        if conn is not None:
            conn.close()


def upsert_cached_weather(payload: Dict[str, Any]) -> None:
    conn = None
    try:
        conn = get_connection()
        if conn is None:
            return
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO weather_cache
                    (location_key, forecast_date, latitude, longitude,
                     precipitation_probability_max, precipitation_sum,
                     temperature_2m_max, weather_code, condition_label, fetched_at)
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, NOW())
                ON CONFLICT (location_key, forecast_date)
                DO UPDATE SET
                    precipitation_probability_max = EXCLUDED.precipitation_probability_max,
                    precipitation_sum = EXCLUDED.precipitation_sum,
                    temperature_2m_max = EXCLUDED.temperature_2m_max,
                    weather_code = EXCLUDED.weather_code,
                    condition_label = EXCLUDED.condition_label,
                    fetched_at = NOW()
                """,
                (
                    payload["location_key"],
                    payload["forecast_date"],
                    payload["latitude"],
                    payload["longitude"],
                    payload["precipitation_probability_max"],
                    payload["precipitation_sum"],
                    payload["temperature_2m_max"],
                    payload["weather_code"],
                    payload["condition_label"],
                ),
            )
            conn.commit()
    except Exception:
        pass
    finally:
        if conn is not None:
            conn.close()
