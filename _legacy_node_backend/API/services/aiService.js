const axios = require('axios');

const HUB_DEFAULT_COORDS = {
  Galle: { lat: 6.0535, lng: 80.2210 },
  Kandy: { lat: 7.2906, lng: 80.6337 },
  Ella: { lat: 6.8667, lng: 81.0466 },
  Colombo: { lat: 6.9271, lng: 79.8612 },
  Sigiriya: { lat: 7.9570, lng: 80.7603 },
  Mirissa: { lat: 5.9483, lng: 80.4578 },
  'Nuwara Eliya': { lat: 6.9497, lng: 80.7891 }
};

const VIBE_CATEGORY_PRIORITY = {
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
 * AI Service for Aurelia Travel Smart Plan Generation (RAG Pipeline)
 *
 * Supports:
 * 1. Google Gemini API (GEMINI_API_KEY) with native JSON response mode
 * 2. OpenAI API (OPENAI_API_KEY) with response_format json_object
 * 3. Intelligent Heuristic Planner (Cold-start fallback if no key is configured)
 */
class AIService {
  /**
   * Generates a day-by-day itinerary given user preferences and retrieved DB records.
   */
  async generateSmartPlan({
    startLocation = 'Colombo',
    destinationCity,
    durationDays = 2,
    budgetUSD = 180,
    vibe = 'Chill',
    vibes = [],
    partners = 'Couple',
    hasVehicle = false,
    description = '',
    transportMode = 'Private Van / Tuk-Tuk',
    guests = 2,
    isSurprise = false,
    surpriseReason = null,
    hotels = [],
    places = []
  }) {
    const geminiKey = process.env.GEMINI_API_KEY;
    const openAiKey = process.env.OPENAI_API_KEY;

    // 1. Construct RAG Context from retrieved database records
    const ragContext = this.buildRAGContext({
      startLocation,
      destinationCity,
      durationDays,
      budgetUSD,
      vibe,
      vibes,
      partners,
      hasVehicle,
      description,
      transportMode,
      guests,
      isSurprise,
      surpriseReason,
      hotels,
      places
    });

    const vehicleInstruction = hasVehicle
      ? 'The traveler HAS their own vehicle: schedule scenic road-trip stops even if spread slightly across the hub, and estimate fuel/parking rather than hired transport.'
      : 'The traveler DOES NOT have a vehicle and needs local transport: cluster stops tightly for minimal transit friction, favor walkable or short tuk-tuk/train hops, and explicitly reserve transport costs inside the budget.';

    const descriptionInstruction = description
      ? `Honour the traveler's custom notes closely: "${description}".`
      : 'No custom notes were provided; curate a balanced, universally appealing highlight route.';

    // 2. Build System Prompt & Instructions
    const systemInstruction = `You are Aurelia Travel's Elite AI Trip Architect, specialized in curating optimized Sri Lankan getaways.
Your task is to generate a comprehensive, day-by-day travel itinerary for "${destinationCity}" using ONLY the provided verified Database records (Hotels and Tourist Attractions).

CRITICAL CONSTRAINTS:
1. ONLY select hotels and attractions from the provided database list. Reference their exact database 'id' as 'reference_id', along with their exact 'name', 'latitude', 'longitude', 'costUSD', and 'image_url'.
2. The total estimated cost must stay strictly within $${budgetUSD} USD for a ${partners} trip (${guests} ${guests === 1 ? 'guest' : 'guests'}) across ${durationDays} days.
3. Tailor the pacing, atmosphere, and hotel fit for "${partners}" travelers seeking a "${vibe}" vibe.
4. ${vehicleInstruction}
5. ${descriptionInstruction}
6. Each day must contain chronologically ordered 'items' containing stays and visited places with time slots (Morning, Midday, Afternoon, Evening) and practical notes.
7. Output MUST be a strictly valid JSON object matching the exact schema specified below. DO NOT output markdown code fences or explanatory text.`;

    const prompt = `DATABASE CONTEXT FOR RETRIEVAL-AUGMENTED GENERATION:
${JSON.stringify(ragContext, null, 2)}

REQUIRED JSON OUTPUT SCHEMA:
{
  "tripTitle": "String - evocative title for the getaway",
  "destination": "${destinationCity}",
  "destinationCity": "${destinationCity}",
  "startLocation": "${startLocation}",
  "durationDays": ${durationDays},
  "budgetUSD": ${budgetUSD},
  "vibe": "${vibe}",
  "partners": "${partners}",
  "hasVehicle": ${Boolean(hasVehicle)},
  "description": ${JSON.stringify(description || '')},
  "transportMode": "${transportMode}",
  "guests": ${guests},
  "isSurprise": ${Boolean(isSurprise)},
  "surpriseReason": ${JSON.stringify(surpriseReason)},
  "recommendedHotel": {
    "id": Number,
    "reference_id": Number,
    "name": "String",
    "city": "${destinationCity}",
    "latitude": Number,
    "longitude": Number,
    "pricePerNightUSD": Number,
    "costUSD": Number,
    "rating": Number,
    "image_url": "String"
  },
  "summary": {
    "totalEstimatedCost": Number,
    "totalDistanceKm": Number,
    "transportBreakdown": "String - explanation of transit costs, vehicle usage, and routing efficiency"
  },
  "days": [
    {
      "dayNumber": 1,
      "theme": "String - day theme",
      "items": [
        {
          "type": "hotel or place",
          "reference_id": Number,
          "name": "String",
          "category": "String",
          "latitude": Number,
          "longitude": Number,
          "timeSlot": "String (e.g. 09:00 AM - 11:30 AM)",
          "durationMins": Number,
          "costUSD": Number,
          "notes": "String - highlight or practical tip",
          "image_url": "String"
        }
      ]
    }
  ]
}

Now generate the complete itinerary in strict JSON format.`;

    const metadataPatch = {
      destination: destinationCity,
      destinationCity,
      partners,
      hasVehicle: Boolean(hasVehicle),
      description: description || '',
      isSurprise: Boolean(isSurprise),
      surpriseReason,
      vibe,
      transportMode,
      guests
    };

    // 3. Dispatch to available LLM Provider
    if (geminiKey) {
      try {
        console.log('🤖 Invoking Google Gemini LLM with RAG context...');
        const parsed = await this.callGemini(geminiKey, systemInstruction, prompt);
        return this.enrichResponse(parsed, metadataPatch, hotels);
      } catch (err) {
        console.error('⚠️ Google Gemini call failed, falling back:', err.message);
      }
    }

    if (openAiKey) {
      try {
        console.log('🤖 Invoking OpenAI LLM with RAG context...');
        const parsed = await this.callOpenAI(openAiKey, systemInstruction, prompt);
        return this.enrichResponse(parsed, metadataPatch, hotels);
      } catch (err) {
        console.error('⚠️ OpenAI call failed, falling back:', err.message);
      }
    }

    // 4. Fallback Heuristic Generator (Zero-Key Cold-Start Guarantee)
    console.log('ℹ️ No live AI key detected or API quota exceeded. Employing intelligent RAG heuristic scheduler...');
    return this.generateHeuristicPlan({
      startLocation,
      destinationCity,
      durationDays,
      budgetUSD,
      vibe,
      vibes,
      partners,
      hasVehicle,
      description,
      transportMode,
      guests,
      isSurprise,
      surpriseReason,
      hotels,
      places
    });
  }

  /**
   * Ensures LLM output carries all Surprise & Preference metadata and a valid recommendedHotel.
   */
  enrichResponse(parsed, metadataPatch, hotels = []) {
    const primaryHotel = parsed.recommendedHotel || (hotels[0]
      ? {
          id: hotels[0].id,
          reference_id: hotels[0].id,
          name: hotels[0].name,
          city: hotels[0].city || metadataPatch.destinationCity,
          latitude: Number(hotels[0].latitude),
          longitude: Number(hotels[0].longitude),
          pricePerNightUSD: Number(hotels[0].price_per_night || 50),
          costUSD: Number(hotels[0].price_per_night || 50),
          rating: Number(hotels[0].rating_average || 4.6),
          image_url: hotels[0].main_image || ''
        }
      : null);

    return {
      ...parsed,
      ...metadataPatch,
      surpriseReason: parsed.surpriseReason || metadataPatch.surpriseReason,
      recommendedHotel: primaryHotel
    };
  }

  /**
   * Prepares compact JSON context for the LLM prompt.
   */
  buildRAGContext({
    startLocation,
    destinationCity,
    durationDays,
    budgetUSD,
    vibe,
    vibes,
    partners,
    hasVehicle,
    description,
    transportMode,
    guests,
    isSurprise,
    surpriseReason,
    hotels,
    places
  }) {
    return {
      userPreferences: {
        startLocation,
        destinationCity,
        durationDays,
        budgetUSD,
        vibe,
        vibes,
        partners,
        hasVehicle,
        description: description || null,
        transportMode,
        guests,
        isSurprise,
        surpriseReason
      },
      availableHotels: hotels.map(h => ({
        id: h.id,
        name: h.name,
        pricePerNightUSD: Number(h.price_per_night || 45.00),
        capacity: h.capacity || 2,
        rating: Number(h.rating_average || 4.5),
        latitude: Number(h.latitude),
        longitude: Number(h.longitude),
        image_url: h.main_image || ''
      })),
      availableTouristPlaces: places.map(p => ({
        id: p.id,
        name: p.name,
        category: p.category,
        estimatedTimeMins: p.estimated_time_spent_mins,
        costUSD: Number(p.entry_fee_usd || 0.00),
        latitude: Number(p.latitude),
        longitude: Number(p.longitude),
        rating: Number(p.rating || 4.5),
        image_url: p.image_url || ''
      }))
    };
  }

  /**
   * Google Gemini API Client (Forces JSON mode via responseMimeType)
   */
  async callGemini(apiKey, systemInstruction, userPrompt) {
    const url = `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${apiKey}`;

    const payload = {
      system_instruction: {
        parts: [{ text: systemInstruction }]
      },
      contents: [
        {
          role: 'user',
          parts: [{ text: userPrompt }]
        }
      ],
      generationConfig: {
        responseMimeType: 'application/json',
        temperature: 0.35
      }
    };

    const response = await axios.post(url, payload, {
      headers: { 'Content-Type': 'application/json' },
      timeout: 25000
    });

    const rawText = response.data?.candidates?.[0]?.content?.parts?.[0]?.text;
    return this.cleanAndParseJSON(rawText);
  }

  /**
   * OpenAI API Client (Forces JSON mode via response_format)
   */
  async callOpenAI(apiKey, systemInstruction, userPrompt) {
    const url = 'https://api.openai.com/v1/chat/completions';

    const payload = {
      model: 'gpt-4o-mini',
      messages: [
        { role: 'system', content: systemInstruction },
        { role: 'user', content: userPrompt }
      ],
      response_format: { type: 'json_object' },
      temperature: 0.35
    };

    const response = await axios.post(url, payload, {
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${apiKey}`
      },
      timeout: 25000
    });

    const rawText = response.data?.choices?.[0]?.message?.content;
    return this.cleanAndParseJSON(rawText);
  }

  /**
   * Safely strips code blocks and parses JSON output
   */
  cleanAndParseJSON(text) {
    if (!text) throw new Error('Empty response received from LLM.');

    let cleaned = text.trim();
    if (cleaned.startsWith('```')) {
      cleaned = cleaned.replace(/^```json/i, '').replace(/^```/, '').replace(/```$/, '').trim();
    }

    return JSON.parse(cleaned);
  }

  /**
   * Deterministic RAG Heuristic Scheduler
   * Adapts to vibes, partners, hasVehicle, optional description, and budget.
   */
  generateHeuristicPlan({
    startLocation,
    destinationCity,
    durationDays,
    budgetUSD,
    vibe,
    vibes = [],
    partners = 'Couple',
    hasVehicle = false,
    description = '',
    transportMode,
    guests,
    isSurprise = false,
    surpriseReason = null,
    hotels,
    places
  }) {
    const center = HUB_DEFAULT_COORDS[destinationCity] || { lat: 6.8667, lng: 81.0466 };
    const nights = Math.max(1, durationDays - 1);

    // 1. Pick best hotel within budget allocation (~55-65% of target budget)
    const lodgingBudgetPerNight = (budgetUSD * 0.6) / nights;
    const sortedHotels = [...(hotels || [])].sort((a, b) => {
      const aPrice = Number(a.price_per_night || 55);
      const bPrice = Number(b.price_per_night || 55);
      const aFits = aPrice <= lodgingBudgetPerNight ? 0 : 1;
      const bFits = bPrice <= lodgingBudgetPerNight ? 0 : 1;
      if (aFits !== bFits) return aFits - bFits;
      return Number(b.rating_average || 4.5) - Number(a.rating_average || 4.5);
    });

    const hotel = sortedHotels.length > 0
      ? sortedHotels[0]
      : {
          id: 1,
          name: `${destinationCity} Heritage Boutique Stay`,
          city: destinationCity,
          latitude: center.lat,
          longitude: center.lng,
          price_per_night: Math.min(65, Math.max(30, Math.round(lodgingBudgetPerNight))),
          rating_average: 4.7,
          main_image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=80'
        };

    const hotelNightly = Number(hotel.price_per_night || 50.00);
    const totalLodgingCost = hotelNightly * nights;

    // 2. Rank places by matching vibe category + optional description keywords
    const vibeList = Array.isArray(vibes) && vibes.length > 0
      ? vibes
      : String(vibe || 'Chill').split('&').map(s => s.trim()).filter(Boolean);
    const preferredCategories = new Set();
    vibeList.forEach(v => {
      (VIBE_CATEGORY_PRIORITY[v] || ['Relaxation']).forEach(cat => preferredCategories.add(cat));
    });
    const descWords = (description || '').toLowerCase().split(/\W+/).filter(w => w.length > 3);

    const rawPlaces = places.length > 0 ? places : [
      { id: 101, name: `${destinationCity} Scenic Overlook`, category: 'Nature', latitude: center.lat + 0.012, longitude: center.lng + 0.014, estimated_time_spent_mins: 90, entry_fee_usd: 0.00, rating: 4.8, image_url: 'https://images.unsplash.com/photo-1544735716-392fe2489ffa?auto=format&fit=crop&w=800&q=80' },
      { id: 102, name: `${destinationCity} Cultural Sanctuary`, category: 'Culture', latitude: center.lat - 0.01, longitude: center.lng + 0.009, estimated_time_spent_mins: 105, entry_fee_usd: 8.00, rating: 4.7, image_url: 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?auto=format&fit=crop&w=800&q=80' },
      { id: 103, name: `${destinationCity} Tea Lounge & Garden`, category: 'Relaxation', latitude: center.lat + 0.006, longitude: center.lng - 0.011, estimated_time_spent_mins: 75, entry_fee_usd: 0.00, rating: 4.6, image_url: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=800&q=80' },
      { id: 104, name: `${destinationCity} Heritage Trail`, category: 'History', latitude: center.lat - 0.008, longitude: center.lng - 0.008, estimated_time_spent_mins: 90, entry_fee_usd: 5.00, rating: 4.7, image_url: 'https://images.unsplash.com/photo-1546708973-b339540b5162?auto=format&fit=crop&w=800&q=80' }
    ];

    const rankedPlaces = [...rawPlaces].sort((a, b) => {
      const scorePlace = (p) => {
        let s = Number(p.rating || 4.5) * 2;
        if (preferredCategories.has(p.category)) s += 6;
        const text = `${p.name || ''} ${p.description || ''}`.toLowerCase();
        descWords.forEach(w => { if (text.includes(w)) s += 5; });
        return s;
      };
      return scorePlace(b) - scorePlace(a);
    });

    // Pace adjustment: Calm/Chill/Family takes 2–3 relaxed stops; Adventure/Friends takes 3 stops
    const stopsPerDay = (!hasVehicle && (vibeList.includes('Calm') || vibeList.includes('Chill'))) ? 2 : 3;
    const timeSlots = ['09:00 AM - 11:30 AM', '01:30 PM - 03:45 PM', '04:45 PM - 06:30 PM'];
    const days = [];
    let placeIdx = 0;
    let totalActivityCost = 0;
    const estDistanceKm = Math.round(durationDays * (hasVehicle ? 44 : 22));

    for (let d = 1; d <= durationDays; d++) {
      const items = [];

      // Base stay check-in / departure stop
      items.push({
        type: 'hotel',
        reference_id: hotel.id,
        name: hotel.name,
        category: 'Stay',
        latitude: Number(hotel.latitude),
        longitude: Number(hotel.longitude),
        timeSlot: d === 1 ? '08:30 AM - 09:30 AM' : '08:00 AM - 09:00 AM',
        durationMins: 60,
        costUSD: d === 1 ? totalLodgingCost : 0.00,
        notes: `${partners} base camp at ${hotel.name}${hasVehicle ? ' (parking-friendly stop)' : ' (central access for local rides)'}.`,
        image_url: hotel.main_image || ''
      });

      for (let a = 0; a < stopsPerDay; a++) {
        const place = rankedPlaces[placeIdx % rankedPlaces.length];
        placeIdx++;

        const cost = Number(place.entry_fee_usd || 0.00);
        totalActivityCost += cost;

        const customNoteSuffix = description
          ? ` Curated for your notes ("${description.slice(0, 60)}").`
          : '';

        items.push({
          type: 'place',
          reference_id: place.id,
          name: place.name,
          category: place.category || 'Nature',
          latitude: Number(place.latitude),
          longitude: Number(place.longitude),
          timeSlot: timeSlots[a],
          durationMins: place.estimated_time_spent_mins || 90,
          costUSD: cost,
          notes: `${place.name} (${place.category}) — ideal for a ${vibe.toLowerCase()} ${partners.toLowerCase()} pace.${customNoteSuffix}`,
          image_url: place.image_url || ''
        });
      }

      days.push({
        dayNumber: d,
        theme: `Day ${d}: ${destinationCity} ${vibe} Exploration`,
        items
      });
    }

    const estTransportCost = hasVehicle ? durationDays * 10 : durationDays * 20;
    const totalEstimatedCost = Number((totalLodgingCost + totalActivityCost + estTransportCost).toFixed(2));

    const transportBreakdown = hasVehicle
      ? `Self-drive route in your own vehicle (~${estDistanceKm} km total across ${destinationCity}, approx. $${estTransportCost} fuel & parking).`
      : `Compact transit route via local tuk-tuks & transfers (~${estDistanceKm} km total, approx. $${estTransportCost} transport allowance included).`;

    return {
      tripTitle: isSurprise
        ? `Surprise ${destinationCity} ${vibe} Getaway`
        : `${durationDays}-Day ${vibe} Getaway in ${destinationCity}`,
      destination: destinationCity,
      destinationCity,
      startLocation,
      durationDays,
      budgetUSD,
      vibe,
      partners,
      hasVehicle: Boolean(hasVehicle),
      description: description || '',
      transportMode,
      guests,
      isSurprise: Boolean(isSurprise),
      surpriseReason,
      recommendedHotel: {
        id: hotel.id,
        reference_id: hotel.id,
        name: hotel.name,
        city: destinationCity,
        latitude: Number(hotel.latitude),
        longitude: Number(hotel.longitude),
        pricePerNightUSD: hotelNightly,
        costUSD: hotelNightly,
        rating: Number(hotel.rating_average || 4.7),
        image_url: hotel.main_image || ''
      },
      summary: {
        totalEstimatedCost,
        totalDistanceKm: estDistanceKm,
        transportBreakdown
      },
      days
    };
  }
}

module.exports = new AIService();
