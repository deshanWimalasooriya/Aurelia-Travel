"""Strict Pydantic schemas matching Spring Boot MlServiceClient DTO contracts."""

from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field


class PlanTripRequest(BaseModel):
    startLocation: str = Field(default="Colombo")
    endLocation: Optional[str] = Field(default=None)
    destinationCity: Optional[str] = Field(default=None)
    city: Optional[str] = Field(default=None)
    budget: float = Field(default=350.0, ge=25.0)
    days: int = Field(default=3, ge=1, le=7)
    partners: str = Field(default="Couple")
    hasVehicle: bool = Field(default=False)
    vibes: List[str] = Field(default_factory=lambda: ["Chill"])
    vibe: Optional[str] = Field(default=None)
    description: Optional[str] = Field(default="")
    travelDates: Optional[List[str]] = Field(default=None)
    isSurprise: bool = Field(default=True)


class ExtendTripRequest(BaseModel):
    destination: Optional[str] = Field(default=None)
    destinationCity: Optional[str] = Field(default=None)
    extraDays: int = Field(default=1, ge=1, le=5)
    extraBudget: float = Field(default=150.0, ge=20.0)
    currentDayCount: int = Field(default=2, ge=1)
    hasVehicle: bool = Field(default=False)
    partners: str = Field(default="Couple")
    vibes: List[str] = Field(default_factory=lambda: ["Chill"])
    description: Optional[str] = Field(default="")
    excludePlaceIds: List[int] = Field(default_factory=list)
    travelDates: Optional[List[str]] = Field(default=None)


class WeatherSnapshot(BaseModel):
    condition: str
    tempMaxC: float
    rainProbability: float
    precipitationMm: float = 0.0
    source: str = "open-meteo"
    advisory: Optional[str] = None


class PlannedItem(BaseModel):
    type: str  # 'hotel' | 'place'
    reference_id: Optional[int] = None
    name: str
    title: str
    category: str
    latitude: float
    longitude: float
    timeSlot: str
    durationMins: int
    costUSD: float
    notes: str
    image_url: Optional[str] = None
    mlScore: Optional[float] = None
    weatherBadge: Optional[str] = None
    weather_snapshot: Optional[Dict[str, Any]] = None


class PlannedDay(BaseModel):
    day: int
    title: str
    items: List[PlannedItem]
    weather: Optional[WeatherSnapshot] = None


class PlanTripResponse(BaseModel):
    success: bool = True
    engine: str = "ml-fastapi"
    destination: str
    startLocation: str
    endLocation: str
    surpriseReason: str
    weatherSummary: WeatherSnapshot
    totalEstimatedCost: float
    targetBudget: float
    days: List[PlannedDay]


class ExtendTripResponse(BaseModel):
    success: bool = True
    engine: str = "ml-fastapi"
    destination: str
    weatherSummary: WeatherSnapshot
    addedDays: List[PlannedDay]
