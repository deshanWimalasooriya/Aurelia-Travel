const knex = require('../../config/db');
const aiService = require('../services/aiService');

// ============================================================================
// SRI LANKAN DESTINATION HUB PROFILES (For Surprise Trip Hub Scoring)
// ============================================================================
const HUB_PROFILES = [
  {
    city: 'Ella',
    vibes: { Calm: 10, Chill: 9, Nature: 10, Adventure: 9, Romantic: 8, Culture: 4, Beach: 0 },
    hasVehicleBonus: 12,
    noVehicleBonus: 5, // Accessible via scenic train & local tuk-tuks
    partnerBonus: { Solo: 8, Couple: 9, Friends: 9, Family: 6 },
    keywords: ['waterfall', 'waterfalls', 'hike', 'trek', 'tea', 'mist', 'mountain', 'hill', 'train', 'bridge', 'quiet', 'cafe', 'cafes', 'scenic', 'peak']
  },
  {
    city: 'Galle',
    vibes: { Beach: 9, Culture: 9, Chill: 9, Romantic: 9, Calm: 7, Nature: 6, Adventure: 5 },
    hasVehicleBonus: 6,
    noVehicleBonus: 12, // Very walkable Fort + compact coastline
    partnerBonus: { Solo: 8, Couple: 10, Friends: 8, Family: 9 },
    keywords: ['fort', 'heritage', 'history', 'cafe', 'cafes', 'quiet', 'beach', 'ocean', 'lighthouse', 'sunset', 'boutique', 'coral', 'turtle', 'walk']
  },
  {
    city: 'Mirissa',
    vibes: { Beach: 10, Chill: 10, Calm: 8, Romantic: 9, Adventure: 7, Nature: 7, Culture: 2 },
    hasVehicleBonus: 5,
    noVehicleBonus: 10, // Compact coastal town, easy tuk-tuk rides
    partnerBonus: { Solo: 9, Couple: 9, Friends: 10, Family: 7 },
    keywords: ['beach', 'whale', 'whales', 'surf', 'surfing', 'ocean', 'sea', 'sunset', 'palm', 'chill', 'swim', 'snorkel', 'coast']
  },
  {
    city: 'Nuwara Eliya',
    vibes: { Calm: 10, Chill: 9, Nature: 9, Romantic: 8, Culture: 5, Adventure: 5, Beach: 0 },
    hasVehicleBonus: 13, // Spread-out tea estates & parks benefit from own vehicle
    noVehicleBonus: 3,
    partnerBonus: { Solo: 5, Couple: 9, Friends: 6, Family: 10 },
    keywords: ['tea', 'garden', 'gardens', 'lake', 'cool', 'cold', 'mist', 'colonial', 'waterfall', 'waterfalls', 'quiet', 'calm', 'flowers', 'park']
  },
  {
    city: 'Kandy',
    vibes: { Culture: 10, Calm: 7, Nature: 7, Chill: 6, Romantic: 6, Adventure: 5, Beach: 0 },
    hasVehicleBonus: 7,
    noVehicleBonus: 10, // Central rail/bus hub with compact attractions
    partnerBonus: { Solo: 7, Couple: 7, Friends: 7, Family: 10 },
    keywords: ['temple', 'tooth', 'culture', 'heritage', 'botanical', 'lake', 'museum', 'history', 'traditional', 'dance', 'tea']
  },
  {
    city: 'Sigiriya',
    vibes: { Adventure: 10, Culture: 10, Nature: 9, Calm: 5, Chill: 4, Romantic: 5, Beach: 0 },
    hasVehicleBonus: 14, // Cultural triangle & safaris span wider distances
    noVehicleBonus: 1,
    partnerBonus: { Solo: 7, Couple: 7, Friends: 10, Family: 8 },
    keywords: ['rock', 'fortress', 'ancient', 'ruins', 'safari', 'elephant', 'elephants', 'wildlife', 'jungle', 'hike', 'climb', 'temple', 'history']
  },
  {
    city: 'Colombo',
    vibes: { Chill: 7, Culture: 7, Calm: 4, Romantic: 6, Nature: 3, Adventure: 3, Beach: 4 },
    hasVehicleBonus: 3,
    noVehicleBonus: 12, // Ride-share & urban transit everywhere
    partnerBonus: { Solo: 9, Couple: 7, Friends: 9, Family: 8 },
    keywords: ['city', 'shopping', 'cafe', 'cafes', 'food', 'restaurant', 'museum', 'gallery', 'urban', 'nightlife', 'galle face']
  }
];

const VIBE_TO_PLACE_CATEGORIES = {
  Chill: ['Relaxation', 'Nature'],
  Calm: ['Relaxation', 'Nature'],
  Adventure: ['Adventure', 'Nature'],
  Nature: ['Nature', 'Adventure'],
  Culture: ['Culture', 'History'],
  Beach: ['Relaxation', 'Nature'],
  Romantic: ['Relaxation', 'Nature'],
  Relaxing: ['Relaxation', 'Nature'],
  Luxury: ['Relaxation', 'Culture']
};

/**
 * Normalizes partners label into estimated guest count for hotel room capacity checks.
 */
function inferGuestCount(partners, explicitGuests) {
  if (explicitGuests && parseInt(explicitGuests, 10) > 0) {
    return parseInt(explicitGuests, 10);
  }
  switch ((partners || '').toLowerCase()) {
    case 'solo':
      return 1;
    case 'couple':
      return 2;
    case 'friends':
      return 4;
    case 'family':
      return 4;
    default:
      return 2;
  }
}

/**
 * Automatically selects the best Sri Lankan destination hub using MySQL inventory
 * and preference scoring when the user chooses a Surprise Trip.
 */
async function selectSurpriseDestination({ budget, days, guestCount, partners, hasVehicle, vibes, description }) {
  const vibeList = Array.isArray(vibes)
    ? vibes
    : String(vibes || 'Chill').split(',').map(v => v.trim()).filter(Boolean);

  const descLower = (description || '').toLowerCase();
  const hasPlacesTable = await knex.schema.hasTable('tourist_places');

  // Query aggregate lodging pricing per city from MySQL
  const hotelStatsRows = await knex('hotels')
    .leftJoin('rooms', 'hotels.id', 'rooms.hotel_id')
    .select(
      'hotels.city',
      knex.raw('COUNT(DISTINCT hotels.id) as hotel_count'),
      knex.raw('MIN(COALESCE(rooms.base_price_per_night, 45)) as min_price'),
      knex.raw('AVG(COALESCE(rooms.base_price_per_night, 65)) as avg_price')
    )
    .where('hotels.is_active', true)
    .groupBy('hotels.city');

  const hotelStatsByCity = {};
  for (const row of hotelStatsRows) {
    if (row.city) {
      hotelStatsByCity[row.city.toLowerCase()] = {
        hotelCount: Number(row.hotel_count || 0),
        minPrice: Number(row.min_price || 45),
        avgPrice: Number(row.avg_price || 65)
      };
    }
  }

  // Query attraction counts and average entry fees per city & category
  const placeStatsByCity = {};
  if (hasPlacesTable) {
    const placeRows = await knex('tourist_places')
      .select(
        'city',
        'category',
        knex.raw('COUNT(*) as cnt'),
        knex.raw('AVG(entry_fee_usd) as avg_fee')
      )
      .groupBy('city', 'category');

    for (const row of placeRows) {
      if (!row.city) continue;
      const key = row.city.toLowerCase();
      if (!placeStatsByCity[key]) {
        placeStatsByCity[key] = { total: 0, avgFeeSum: 0, categories: {} };
      }
      const cnt = Number(row.cnt || 0);
      placeStatsByCity[key].total += cnt;
      placeStatsByCity[key].avgFeeSum += Number(row.avg_fee || 0) * cnt;
      placeStatsByCity[key].categories[row.category] = cnt;
    }
  }

  // Target DB categories aligned with selected vibes
  const desiredCategories = new Set();
  vibeList.forEach(v => {
    (VIBE_TO_PLACE_CATEGORIES[v] || ['Relaxation']).forEach(cat => desiredCategories.add(cat));
  });

  const nights = Math.max(1, days - 1);
  const transportReserve = hasVehicle ? days * 12 : days * 24;

  const scoredHubs = HUB_PROFILES.map(hub => {
    let score = 0;
    const cityKey = hub.city.toLowerCase();

    // 1. Vibe affinity score
    vibeList.forEach((v, idx) => {
      const weight = idx === 0 ? 2.2 : 1.5;
      score += (hub.vibes[v] || 0) * weight;
    });

    // 2. Travel partner suitability
    score += (hub.partnerBonus[partners] || 6) * 1.1;

    // 3. Vehicle availability score
    score += hasVehicle ? hub.hasVehicleBonus : hub.noVehicleBonus;

    // 4. Optional description keyword matching
    if (descLower) {
      hub.keywords.forEach(kw => {
        if (descLower.includes(kw)) score += 7;
      });
    }

    // 5. MySQL inventory & budget feasibility score
    const hStat = hotelStatsByCity[cityKey];
    const pStat = placeStatsByCity[cityKey];

    if (hStat && hStat.hotelCount > 0) {
      score += Math.min(8, hStat.hotelCount * 0.25);
      const minTripCost = hStat.minPrice * nights + transportReserve;
      const comfortTripCost = hStat.avgPrice * nights + transportReserve;

      if (comfortTripCost <= budget) {
        score += 14;
      } else if (minTripCost <= budget) {
        score += 8;
      } else {
        score -= 12; // Penalize hubs that exceed budget even at lowest rate
      }
    }

    if (pStat && pStat.total > 0) {
      let matchingCategoryCount = 0;
      desiredCategories.forEach(cat => {
        matchingCategoryCount += pStat.categories[cat] || 0;
      });
      score += Math.min(12, matchingCategoryCount * 0.6);

      const avgFee = pStat.avgFeeSum / pStat.total;
      if (avgFee * days * 2 <= Math.max(20, budget * 0.35)) {
        score += 4;
      }
    }

    // Add slight deterministic tie-breaking variety based on preferences
    return { city: hub.city, score };
  });

  scoredHubs.sort((a, b) => b.score - a.score);
  const winner = scoredHubs[0]?.city || 'Ella';

  const vibeLabel = vibeList.join(' & ');
  const partnerText = partners ? partners.toLowerCase() : 'getaway';
  const vehicleText = hasVehicle ? 'with your own vehicle' : 'with hassle-free local transport';
  const surpriseReason = `We picked ${winner} for your ${vibeLabel} ${days}-day ${partnerText} getaway ${vehicleText}!`;

  return { selectedCity: winner, surpriseReason, scoredHubs };
}

/**
 * Controller: Generate Smart Plan Itinerary using RAG (Supports Surprise Mode)
 * Route: POST /api/smart-plan/generate
 */
exports.generateSmartPlan = async (req, res) => {
  try {
    const {
      startLocation = 'Colombo',
      destinationCity,
      destination,
      city,
      durationDays,
      days: reqDays,
      budgetUSD,
      budget,
      vibe = 'Chill',
      partners = 'Couple',
      hasVehicle = false,
      description = '',
      transportMode,
      guests,
      isSurprise = false
    } = req.body;

    const rawCity = destinationCity || destination || city;
    const isSurpriseMode = Boolean(isSurprise) || !rawCity || !String(rawCity).trim();

    const days = Math.min(Math.max(parseInt(durationDays ?? reqDays, 10) || 2, 1), 5);
    const budgetAmount = Math.max(parseFloat(budgetUSD ?? budget) || 180, 25);
    const guestCount = inferGuestCount(partners, guests);
    const hasOwnVehicle = Boolean(hasVehicle);

    const vibeList = Array.isArray(vibe)
      ? vibe.map(v => String(v).trim()).filter(Boolean)
      : String(vibe || 'Chill').split(',').map(v => v.trim()).filter(Boolean);
    const vibeClean = vibeList.length > 0 ? vibeList.join(' & ') : 'Chill';

    const transportClean =
      typeof transportMode === 'string' && transportMode.trim()
        ? transportMode.trim()
        : hasOwnVehicle
          ? 'Own Vehicle'
          : 'Private Van / Tuk-Tuk';

    const descriptionClean = typeof description === 'string' ? description.trim() : '';

    // ------------------------------------------------------------------------
    // 1. DESTINATION SELECTION (Automatic Surprise Hub Scoring if no city given)
    // ------------------------------------------------------------------------
    let cityClean = rawCity ? String(rawCity).trim() : '';
    let surpriseReason = null;

    if (isSurpriseMode) {
      const surprisePick = await selectSurpriseDestination({
        budget: budgetAmount,
        days,
        guestCount,
        partners,
        hasVehicle: hasOwnVehicle,
        vibes: vibeList,
        description: descriptionClean
      });
      cityClean = surprisePick.selectedCity;
      surpriseReason = surprisePick.surpriseReason;
      console.log(`🎁 [Surprise SmartPlan] Selected Hub: "${cityClean}" | Reason: ${surpriseReason}`);
    } else {
      console.log(`🔍 [SmartPlan RAG] Searching DB for City: "${cityClean}", Budget: $${budgetAmount}, Days: ${days}, Guests: ${guestCount}, Vibe: "${vibeClean}"`);
    }

    // ------------------------------------------------------------------------
    // 2. RETRIEVAL STEP 1: Query Available Hotels (rooms & room_availability)
    // ------------------------------------------------------------------------
    let hotels = [];
    const hasAvailabilityTable = await knex.schema.hasTable('room_availability');

    if (hasAvailabilityTable) {
      hotels = await knex('hotels')
        .join('rooms', 'hotels.id', 'rooms.hotel_id')
        .leftJoin('room_availability', function() {
          this.on('rooms.id', '=', 'room_availability.room_id')
              .andOn('room_availability.date', '>=', knex.raw('CURDATE()'))
              .andOn('room_availability.available_quantity', '>', 0);
        })
        .select(
          'hotels.id',
          'hotels.name',
          'hotels.city',
          'hotels.latitude',
          'hotels.longitude',
          'hotels.rating_average',
          'hotels.star_rating',
          'hotels.main_image',
          'hotels.description',
          'rooms.id as room_id',
          'rooms.title as room_title',
          'rooms.base_price_per_night',
          'rooms.capacity',
          knex.raw('COALESCE(room_availability.dynamic_price, rooms.base_price_per_night, 45.00) as price_per_night')
        )
        .where('hotels.is_active', true)
        .whereRaw('LOWER(hotels.city) LIKE LOWER(?)', [`%${cityClean}%`])
        .where('rooms.capacity', '>=', guestCount)
        .where('rooms.base_price_per_night', '<=', budgetAmount)
        .groupBy('hotels.id')
        .orderBy('hotels.rating_average', 'desc')
        .limit(10);
    }

    // Fallback if availability table has no current date matches or strict budget/capacity exceeded
    if (!hotels || hotels.length === 0) {
      console.log(`ℹ️ [SmartPlan RAG] Fallback to available rooms query in ${cityClean}...`);
      hotels = await knex('hotels')
        .leftJoin('rooms', 'hotels.id', 'rooms.hotel_id')
        .select(
          'hotels.id',
          'hotels.name',
          'hotels.city',
          'hotels.latitude',
          'hotels.longitude',
          'hotels.rating_average',
          'hotels.star_rating',
          'hotels.main_image',
          'hotels.description',
          'rooms.capacity',
          knex.raw('COALESCE(MIN(rooms.base_price_per_night), 45.00) as price_per_night')
        )
        .where('hotels.is_active', true)
        .whereRaw('LOWER(hotels.city) LIKE LOWER(?)', [`%${cityClean}%`])
        .groupBy('hotels.id')
        .orderBy('hotels.rating_average', 'desc')
        .limit(10);
    }

    // ------------------------------------------------------------------------
    // 3. RETRIEVAL STEP 2: Query Matching Tourist Places
    // ------------------------------------------------------------------------
    let places = [];
    const hasPlacesTable = await knex.schema.hasTable('tourist_places');

    if (hasPlacesTable) {
      places = await knex('tourist_places')
        .select(
          'id',
          'name',
          'city',
          'category',
          'latitude',
          'longitude',
          'estimated_time_spent_mins',
          'entry_fee_usd',
          'description',
          'image_url',
          'rating'
        )
        .whereRaw('LOWER(city) LIKE LOWER(?)', [`%${cityClean}%`])
        .where('entry_fee_usd', '<=', budgetAmount)
        .orderBy('rating', 'desc')
        .limit(15);

      if (places.length === 0) {
        places = await knex('tourist_places')
          .select('*')
          .whereRaw('LOWER(city) LIKE LOWER(?)', [`%${cityClean}%`])
          .orderBy('entry_fee_usd', 'asc')
          .limit(15);
      }
    }

    console.log(`📦 [SmartPlan RAG] Retrieved Context for ${cityClean}: ${hotels.length} Hotels, ${places.length} Attractions`);

    // ------------------------------------------------------------------------
    // 4. GENERATION STEP: Pass RAG Context + Surprise Preferences to AI Service
    // ------------------------------------------------------------------------
    const itinerary = await aiService.generateSmartPlan({
      startLocation,
      destinationCity: cityClean,
      durationDays: days,
      budgetUSD: budgetAmount,
      vibe: vibeClean,
      vibes: vibeList,
      partners,
      hasVehicle: hasOwnVehicle,
      description: descriptionClean,
      transportMode: transportClean,
      guests: guestCount,
      isSurprise: isSurpriseMode,
      surpriseReason,
      hotels,
      places
    });

    return res.status(200).json({
      success: true,
      message: isSurpriseMode
        ? `Surprise destination revealed: ${cityClean}`
        : 'Smart Plan generated successfully with RAG context',
      data: {
        ...itinerary,
        destination: itinerary.destination || itinerary.destinationCity || cityClean,
        destinationCity: itinerary.destinationCity || cityClean,
        isSurprise: isSurpriseMode,
        surpriseReason: itinerary.surpriseReason || surpriseReason
      }
    });

  } catch (error) {
    console.error('❌ [SmartPlan Controller Error]:', error);
    return res.status(500).json({
      success: false,
      message: 'Failed to generate Smart Plan itinerary',
      error: error.message
    });
  }
};

/**
 * Controller: Get Alternative Items (Hotels or Places) for Dynamic Swapping
 * Route: GET /api/smart-plan/alternatives?city=Galle&type=hotel&excludeIds=1,2&maxPrice=100
 */
exports.getAlternatives = async (req, res) => {
  try {
    const { city, type = 'place', excludeIds = '', maxPrice } = req.query;

    if (!city) {
      return res.status(400).json({
        success: false,
        message: 'City query parameter is required.'
      });
    }

    const cityClean = city.trim();
    const parsedExclude = excludeIds
      ? excludeIds.split(',').map(id => parseInt(id.trim(), 10)).filter(Boolean)
      : [];
    const priceCap = maxPrice ? parseFloat(maxPrice) : null;

    if (type === 'hotel') {
      let query = knex('hotels')
        .leftJoin('rooms', 'hotels.id', 'rooms.hotel_id')
        .select(
          'hotels.id',
          'hotels.name',
          'hotels.city',
          'hotels.latitude',
          'hotels.longitude',
          'hotels.rating_average as rating',
          'hotels.star_rating',
          'hotels.main_image as image_url',
          'hotels.description',
          knex.raw('COALESCE(MIN(rooms.base_price_per_night), 50.00) as costUSD')
        )
        .where('hotels.is_active', true)
        .whereRaw('LOWER(hotels.city) LIKE LOWER(?)', [`%${cityClean}%`]);

      if (parsedExclude.length > 0) {
        query = query.whereNotIn('hotels.id', parsedExclude);
      }

      query = query.groupBy('hotels.id');

      if (priceCap) {
        query = query.havingRaw('MIN(rooms.base_price_per_night) <= ? OR MIN(rooms.base_price_per_night) IS NULL', [priceCap]);
      }

      const alternatives = await query.orderBy('hotels.rating_average', 'desc').limit(4);

      return res.status(200).json({
        success: true,
        type: 'hotel',
        city: cityClean,
        data: alternatives.map(h => ({
          ...h,
          type: 'hotel',
          reference_id: h.id
        }))
      });
    } else {
      let query = knex('tourist_places')
        .select(
          'id as reference_id',
          'name',
          'city',
          'category',
          'latitude',
          'longitude',
          'estimated_time_spent_mins as durationMins',
          'entry_fee_usd as costUSD',
          'description',
          'image_url',
          'rating'
        )
        .whereRaw('LOWER(city) LIKE LOWER(?)', [`%${cityClean}%`]);

      if (parsedExclude.length > 0) {
        query = query.whereNotIn('id', parsedExclude);
      }

      if (priceCap !== null) {
        query = query.where('entry_fee_usd', '<=', priceCap);
      }

      const alternatives = await query.orderBy('rating', 'desc').limit(4);

      return res.status(200).json({
        success: true,
        type: 'place',
        city: cityClean,
        data: alternatives.map(p => ({
          ...p,
          type: 'place'
        }))
      });
    }

  } catch (error) {
    console.error('❌ [SmartPlan Alternatives Error]:', error);
    return res.status(500).json({
      success: false,
      message: 'Failed to retrieve alternatives',
      error: error.message
    });
  }
};
