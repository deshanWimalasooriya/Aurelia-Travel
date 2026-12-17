"""NLP description-driven & personalized hotel ranker combining TF-IDF, synonyms, and LightGBM features."""

from __future__ import annotations

import re
from typing import Any, Dict, List, Optional, Tuple

import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import cosine_similarity

from app.feature_engineer import FEATURE_COLUMNS, compute_weather_suitability, haversine_km
from app.ml_scorer import scorer
from app.schemas import WeatherSnapshot

DOMAIN_SYNONYMS: Dict[str, List[str]] = {
    "luxury": ["luxury", "5 star", "5-star", "upscale", "resort", "manor", "heritage", "plunge", "suite", "sanctuary", "fine"],
    "budget": ["budget", "affordable", "cozy", "cabins", "value", "cheap", "hostel", "guesthouse"],
    "chill": ["chill", "relax", "relaxing", "lounge", "terrace", "calm", "slow", "breezy", "hammock"],
    "quiet": ["quiet", "peaceful", "secluded", "serene", "tranquil", "hillside", "forest", "calm", "mist", "misty", "hidden"],
    "family": ["family", "kids", "spacious", "villa", "garden", "suite", "swimming"],
    "couple": ["couple", "romantic", "honeymoon", "sunset", "balcony", "private", "intimate"],
    "beachfront": ["beach", "beachfront", "ocean", "oceanfront", "sea", "reef", "cove", "coastal", "snorkeling", "whale"],
    "mountain": ["mountain", "hill", "hills", "ridge", "gap", "highland", "tea", "mist", "misty", "valley", "peak"],
    "pool": ["pool", "infinity", "plunge", "swim", "swimming"],
    "eco": ["eco", "nature", "jungle", "forest", "reserve", "wooden", "timber", "sustainable"],
    "boutique": ["boutique", "courtyard", "villa", "estate", "curated", "artisan", "colonial", "restored"],
    "spa": ["spa", "ayurveda", "wellness", "massage", "sauna"],
}


def _tokenize(text: str) -> set[str]:
    return set(re.findall(r"[a-z0-9]{3,}", (text or "").lower()))


def build_hotel_profile_text(hotel: Dict[str, Any]) -> str:
    """Combines ALL hotel details into one rich NLP searchable document."""
    amenities = hotel.get("amenities") or []
    services = hotel.get("services") or hotel.get("style_tags") or []
    room_types = hotel.get("room_types") or []
    stars = hotel.get("star_rating", 4)
    price = float(hotel.get("price_per_night", 120.0) or 120.0)
    tier_hint = "luxury upscale 5 star" if (int(stars or 4) >= 5 or price >= 180) else ("mid-range boutique" if price >= 110 else "budget cozy affordable")

    parts = [
        str(hotel.get("name", "")),
        str(hotel.get("description", "")),
        str(hotel.get("city", "")),
        str(hotel.get("district", "")),
        str(hotel.get("province", "")),
        str(hotel.get("property_type", "")),
        f"{stars} star",
        tier_hint,
        f"review score {hotel.get('rating', 4.5)}",
        " ".join(str(a) for a in amenities),
        " ".join(str(s) for s in services),
        " ".join(str(r) for r in room_types),
    ]
    return " ".join(p for p in parts if p).strip()


def compute_description_match_score(description: str, hotel_profile_text: str, tfidf_sim: float = 0.0) -> float:
    """Blends TF-IDF cosine similarity with domain synonym keyword coverage into [0.0, 1.0]."""
    query = (description or "").strip().lower()
    if not query:
        return 0.50

    profile_lower = hotel_profile_text.lower()
    q_tokens = _tokenize(query)
    p_tokens = _tokenize(profile_lower)

    # Expand query concepts via domain synonyms
    concept_hits = 0
    concept_total = 0
    for _concept, terms in DOMAIN_SYNONYMS.items():
        if any(term in query for term in terms):
            concept_total += 1
            if any(term in profile_lower for term in terms):
                concept_hits += 1

    synonym_score = (concept_hits / concept_total) if concept_total > 0 else 0.0
    direct_overlap = (len(q_tokens & p_tokens) / max(1, len(q_tokens))) if q_tokens else 0.0

    blended = (tfidf_sim * 0.45) + (synonym_score * 0.35) + (direct_overlap * 0.20)
    return round(min(1.0, max(0.05, blended * 1.45 if blended > 0 else 0.12)), 4)


def _compute_amenity_affinity(hotel: Dict[str, Any], preferred_amenities: Dict[str, float]) -> float:
    if not preferred_amenities:
        return 0.4
    amenities_lower = " ".join(str(a).lower() for a in (hotel.get("amenities") or []))
    desc_lower = str(hotel.get("description", "")).lower()
    haystack = f"{amenities_lower} {desc_lower}"
    total_w = 0.0
    matched_w = 0.0
    for amenity_key, weight in preferred_amenities.items():
        w = float(weight or 0.0)
        if w <= 0:
            continue
        total_w += w
        clean_key = amenity_key.replace("_", " ").lower()
        if clean_key in haystack or any(part in haystack for part in clean_key.split() if len(part) > 3):
            matched_w += w
    if total_w <= 0:
        return 0.4
    return round(min(1.0, matched_w / total_w), 4)


def _compute_vibe_alignment(hotel_text: str, user_vibes: List[str], vibe_weights: Dict[str, float]) -> float:
    lower = hotel_text.lower()
    scores: List[float] = []
    for vibe in (user_vibes or ["Chill"]):
        v_low = vibe.lower()
        terms = DOMAIN_SYNONYMS.get(v_low, [v_low])
        hit = 1.0 if any(t in lower for t in terms) else 0.25
        learned_w = float(vibe_weights.get(v_low, 0.5)) if vibe_weights else 0.5
        scores.append(hit * (0.65 + 0.5 * learned_w))
    if not scores:
        return 0.5
    return round(min(1.0, sum(scores) / len(scores)), 4)


def rank_hotels_personalized(
    hotels: List[Dict[str, Any]],
    destination_city: str,
    route_centroid: Tuple[float, float],
    daily_lodging_budget: float,
    accommodation_description: str = "",
    user_vibes: Optional[List[str]] = None,
    partners: str = "Couple",
    weather: Optional[WeatherSnapshot] = None,
    user_profile: Optional[Dict[str, Any]] = None,
) -> List[Dict[str, Any]]:
    """Ranks hotels using TF-IDF description matching, user luxury/amenity affinity, and LightGBM."""
    if not hotels:
        return []

    local = [h for h in hotels if str(h.get("city", "")).lower() == destination_city.lower()]
    pool = local if local else list(hotels)

    profile = user_profile or {}
    luxury_affinity = float(profile.get("luxury_affinity_score", profile.get("luxuryAffinityScore", 0.5)) or 0.5)
    luxury_affinity = max(0.0, min(1.0, luxury_affinity))
    vibe_weights = profile.get("vibe_weights", profile.get("vibeWeights", {})) or {}
    preferred_amenities = profile.get("preferred_amenities", profile.get("preferredAmenities", {})) or {}

    hotel_texts = [build_hotel_profile_text(h) for h in pool]
    tfidf_sims = [0.0] * len(pool)
    desc_clean = (accommodation_description or "").strip()
    if desc_clean:
        try:
            vec = TfidfVectorizer(stop_words="english", ngram_range=(1, 2))
            matrix = vec.fit_transform([desc_clean] + hotel_texts)
            sims = cosine_similarity(matrix[0:1], matrix[1:])[0]
            tfidf_sims = [float(s) for s in sims]
        except Exception:
            tfidf_sims = [0.0] * len(pool)

    w_snap = weather or WeatherSnapshot(condition="Clear", tempMaxC=28.0, rainProbability=15.0)
    feat_rows: List[Dict[str, float]] = []
    meta_rows: List[Dict[str, Any]] = []

    for h, h_text, tf_sim in zip(pool, hotel_texts, tfidf_sims):
        price = float(h.get("price_per_night", 120.0) or 120.0)
        stars = int(h.get("star_rating", 4) or 4)
        desc_score = compute_description_match_score(desc_clean, h_text, tf_sim)
        vibe_align = _compute_vibe_alignment(h_text, user_vibes or ["Chill"], vibe_weights)
        amenity_aff = _compute_amenity_affinity(h, preferred_amenities)
        dist_km = haversine_km(route_centroid[0], route_centroid[1], float(h["latitude"]), float(h["longitude"]))
        budget_fit = round(min(2.5, price / max(35.0, daily_lodging_budget)), 4)

        # Tier alignment feature for luxury preference within budget
        is_luxury_hotel = 1.0 if (stars >= 5 or "luxury" in h_text.lower() or "boutique" in h_text.lower() or "villa" in h_text.lower() or price >= 165.0) else 0.35
        within_budget = price <= (daily_lodging_budget * 1.20)
        luxury_within_budget_bonus = (luxury_affinity * is_luxury_hotel * (1.25 if within_budget else 0.35))

        feat = {
            "vibe_overlap_ratio": vibe_align,
            "partner_match": 1.0 if partners.lower() in h_text.lower() or partners.lower() in ("couple", "solo") else 0.75,
            "budget_ratio": budget_fit,
            "vehicle_compatible": 1.0,
            "is_indoor": 1.0,
            "weather_sensitivity_num": 0.1,
            "rain_probability": round(float(w_snap.rainProbability) / 100.0, 4),
            "weather_suitability_score": compute_weather_suitability(True, "low", w_snap),
            "rating": float(h.get("rating", 4.5) or 4.5),
            "popularity_score": min(10.0, 6.5 + (float(h.get("review_count", 90) or 90) / 60.0)),
            "duration_hours": 10.0,
            "text_keyword_bonus": desc_score,
            "description_match_score": desc_score,
            "luxury_affinity_score": round(luxury_affinity, 4),
            "vibe_alignment_score": vibe_align,
            "route_proximity_km": round(dist_km, 2),
            "budget_fit_ratio": budget_fit,
        }
        feat_rows.append(feat)
        meta_rows.append({
            "desc_score": desc_score,
            "vibe_align": vibe_align,
            "amenity_aff": amenity_aff,
            "dist_km": round(dist_km, 2),
            "within_budget": within_budget,
            "luxury_within_budget_bonus": luxury_within_budget_bonus,
            "is_luxury_hotel": is_luxury_hotel >= 0.9,
        })

    ml_scores = scorer.score_features(feat_rows)
    ranked: List[Dict[str, Any]] = []

    for h, ml_s, m in zip(pool, ml_scores, meta_rows):
        copy_h = dict(h)
        price = float(copy_h.get("price_per_night", 120.0) or 120.0)
        # Blend LightGBM score + NLP description match + personalized luxury-within-budget fit + amenity affinity
        final_score = (
            float(ml_s)
            + (m["desc_score"] * 4.5)
            + (m["luxury_within_budget_bonus"] * 2.4)
            + (m["amenity_aff"] * 1.4)
            - (min(25.0, m["dist_km"]) * 0.05)
            - (max(0.0, (price - daily_lodging_budget * 1.25) / max(40.0, daily_lodging_budget)) * 2.5)
        )

        # Build human-readable personalization reason
        reasons: List[str] = []
        if desc_clean and m["desc_score"] >= 0.35:
            reasons.append("matched your accommodation description")
        if luxury_affinity >= 0.62 and m["is_luxury_hotel"]:
            reasons.append("aligned with your preference for luxury stays within budget" if m["within_budget"] else "matched your luxury stay preference")
        elif m["within_budget"]:
            reasons.append("great fit within your nightly budget")
        if m["amenity_aff"] >= 0.55 and preferred_amenities:
            reasons.append("features your preferred amenities")
        if not reasons:
            reasons.append(f"top-rated {copy_h.get('property_type', 'boutique')} stay near your route")

        copy_h["_hotel_score"] = round(final_score, 4)
        copy_h["description_match_score"] = m["desc_score"]
        copy_h["route_proximity_km"] = m["dist_km"]
        copy_h["match_reason"] = "; ".join(reasons[:2]).capitalize()
        copy_h["tier"] = "Luxury" if (int(copy_h.get("star_rating", 4) or 4) >= 5 or price >= 180) else ("Mid-Range" if price >= 110 else "Budget")
        ranked.append(copy_h)

    ranked.sort(key=lambda x: x["_hotel_score"], reverse=True)
    return ranked
