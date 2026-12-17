import { SRI_LANKA_CITY_COORDS } from '../data/sriLankaRegions';

function resolveCityCoords(name, fallback = { lat: 6.9271, lng: 79.8612 }) {
  if (!name) return fallback;
  const cleaned = String(name).replace(/\s*\(.*?\)\s*/g, '').trim();
  if (SRI_LANKA_CITY_COORDS[cleaned]) {
    return SRI_LANKA_CITY_COORDS[cleaned];
  }
  const match = Object.keys(SRI_LANKA_CITY_COORDS).find(
    (k) => k.toLowerCase() === cleaned.toLowerCase() || cleaned.toLowerCase().includes(k.toLowerCase())
  );
  return match ? SRI_LANKA_CITY_COORDS[match] : fallback;
}

export function normalizeServerStop(item, dayNumber, idx) {
  const lat = Number(item.latitude ?? item.lat ?? 7.8731);
  const lng = Number(item.longitude ?? item.lng ?? 80.7718);
  const type = String(item.type || 'place').toLowerCase() === 'hotel' ? 'hotel' : 'place';
  const cost = Number(item.costUSD ?? item.cost ?? item.pricePerNight ?? 0);

  return {
    id: item.reference_id || item.id || `${type}-${dayNumber}-${idx}`,
    reference_id: item.reference_id || item.id || null,
    uid: item.uid || `${item.reference_id || type}_d${dayNumber}_${idx}_${Date.now()}`,
    type,
    name: item.name || item.title || 'Selected Stop',
    category: item.category || (type === 'hotel' ? 'Accommodation' : 'Attraction'),
    address: item.address || item.city || '',
    lat,
    lng,
    dayNumber,
    timeSlot: item.timeSlot || 'Morning',
    duration: item.durationMins ? `${Math.round((item.durationMins / 60) * 10) / 10} hrs` : item.duration || '1.5 hrs',
    durationMins: item.durationMins || 90,
    cost,
    pricePerNight: type === 'hotel' ? cost : undefined,
    rating: item.rating || 4.7,
    starRating: item.starRating || item.star_rating || undefined,
    tier: item.tier || (type === 'hotel' ? (cost >= 180 ? 'Luxury' : cost >= 115 ? 'Mid-Range' : 'Budget') : undefined),
    amenities: Array.isArray(item.amenities) ? item.amenities : [],
    matchReason: item.matchReason || null,
    descriptionMatchScore: item.descriptionMatchScore ?? null,
    orderIndex: item.orderIndex ?? idx + 1,
    distanceFromPrevKm: item.distanceFromPrevKm !== undefined && item.distanceFromPrevKm !== null
      ? Number(item.distanceFromPrevKm)
      : null,
    estimatedDriveMinutes: item.estimatedDriveMinutes !== undefined && item.estimatedDriveMinutes !== null
      ? Number(item.estimatedDriveMinutes)
      : null,
    shortestPathNodes: Array.isArray(item.shortestPathNodes) ? item.shortestPathNodes : [],
    description: item.notes || item.description || '',
    image: item.image_url || item.image || 'https://images.unsplash.com/photo-1586613835341-78c143aef52c?w=800',
    weatherBadge: item.weatherBadge || item.weather_snapshot?.condition || null,
    weather_snapshot: item.weather_snapshot || null,
    userNote: item.userNote || ''
  };
}

export function normalizeServerTripToUi(serverData, prefs = {}) {
  const startLocation = serverData.startLocation || prefs.startLocation || 'Colombo';
  const rawEnd = serverData.endLocation || prefs.endLocation || '';
  const endLocation = rawEnd && String(rawEnd).trim() ? rawEnd.trim() : startLocation;
  const destination = serverData.destination || serverData.destination_city || 'Ella';

  const days = (serverData.days || []).map((d, idx) => {
    const dayNumber = Number(d.day ?? d.dayNumber ?? idx + 1);
    const rawItems = d.items || d.stops || [];
    return {
      dayNumber,
      title: d.title || d.theme || `Day ${dayNumber} in ${destination}`,
      theme: d.title || d.theme || `Day ${dayNumber} in ${destination}`,
      weather: d.weather || null,
      dayRouteDistanceKm: d.dayRouteDistanceKm !== undefined ? Number(d.dayRouteDistanceKm) : null,
      dayDriveMinutes: d.dayDriveMinutes !== undefined ? Number(d.dayDriveMinutes) : null,
      stops: rawItems.map((item, sIdx) => normalizeServerStop(item, dayNumber, sIdx))
    };
  });

  const totalCost = serverData.totalEstimatedCost ?? days.reduce(
    (sum, d) => sum + d.stops.reduce((sSum, s) => sSum + Number(s.cost || 0), 0),
    0
  );

  return {
    id: serverData.id || null,
    shareUuid: serverData.shareUuid || serverData.share_uuid || null,
    status: serverData.status || 'SAVED',
    tripTitle: serverData.title || `Surprise Escape to ${destination}`,
    destination,
    startLocation,
    endLocation,
    isRoundTrip: startLocation.toLowerCase() === endLocation.toLowerCase(),
    startCoords: resolveCityCoords(startLocation, { lat: 6.9271, lng: 79.8612 }),
    endCoords: resolveCityCoords(endLocation, resolveCityCoords(startLocation)),
    daysCount: days.length || Number(prefs.days || 3),
    budget: Number(serverData.targetBudget ?? serverData.budget ?? prefs.budget ?? 350),
    totalEstimatedCost: Math.round(Number(totalCost) * 100) / 100,
    totalRouteDistanceKm: Number(serverData.totalRouteDistanceKm || 0),
    totalDriveMinutes: Number(serverData.totalDriveMinutes || 0),
    partners: serverData.partners || prefs.partners || 'Couple',
    hasVehicle: serverData.hasVehicle ?? prefs.hasVehicle ?? true,
    vibes: serverData.vibes || prefs.vibes || ['Chill'],
    accommodationDescription: serverData.accommodationDescription || prefs.accommodationDescription || '',
    surpriseReason: serverData.surpriseReason || `Curated ${destination} itinerary matched to your preferences.`,
    weatherSummary: serverData.weatherSummary || null,
    startedAt: serverData.startedAt || null,
    completedAt: serverData.completedAt || null,
    currentStopIndex: Number(serverData.currentStopIndex || 0),
    lastKnownLat: serverData.lastKnownLat ?? null,
    lastKnownLng: serverData.lastKnownLng ?? null,
    engine: serverData.engine || 'ml-fastapi',
    days
  };
}

export function serializeUiTripForBackend(trip) {
  return {
    id: trip.id || undefined,
    title: trip.tripTitle || `Aurelia Surprise Trip to ${trip.destination}`,
    status: trip.status || 'SAVED',
    destination: trip.destination,
    startLocation: trip.startLocation || 'Colombo',
    endLocation: trip.endLocation || trip.startLocation || 'Colombo',
    daysCount: Number(trip.daysCount || trip.days?.length || 2),
    budget: Number(trip.budget || 350),
    totalEstimatedCost: Number(trip.totalEstimatedCost || 0),
    totalRouteDistanceKm: Number(trip.totalRouteDistanceKm || 0),
    totalDriveMinutes: Number(trip.totalDriveMinutes || 0),
    partners: trip.partners || 'Couple',
    hasVehicle: Boolean(trip.hasVehicle),
    vibes: trip.vibes || ['Chill'],
    accommodationDescription: trip.accommodationDescription || '',
    surpriseReason: trip.surpriseReason || '',
    weatherSummary: trip.weatherSummary || null,
    days: (trip.days || []).map((d) => ({
      day: d.dayNumber,
      title: d.title || d.theme,
      dayRouteDistanceKm: d.dayRouteDistanceKm,
      dayDriveMinutes: d.dayDriveMinutes,
      items: (d.stops || []).map((s, idx) => ({
        type: s.type,
        reference_id: Number.isFinite(Number(s.reference_id || s.id)) ? Number(s.reference_id || s.id) : null,
        name: s.name,
        title: s.name,
        category: s.category,
        latitude: Number(s.lat),
        longitude: Number(s.lng),
        timeSlot: s.timeSlot || 'Morning',
        durationMins: Number(s.durationMins || 90),
        costUSD: Number(s.cost ?? s.pricePerNight ?? 0),
        notes: s.userNote || s.description || '',
        image_url: s.image || '',
        orderIndex: s.orderIndex ?? idx + 1,
        distanceFromPrevKm: s.distanceFromPrevKm,
        estimatedDriveMinutes: s.estimatedDriveMinutes,
        shortestPathNodes: s.shortestPathNodes,
        matchReason: s.matchReason,
        tier: s.tier,
        starRating: s.starRating,
        amenities: s.amenities,
      }))
    }))
  };
}
