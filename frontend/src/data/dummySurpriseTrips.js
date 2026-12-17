import { resolveLocationCoordinates } from './sriLankaRegions.js';

// ============================================================================
// SRI LANKA SURPRISE TRIP DUMMY DATA & ITINERARY GENERATORS
// ============================================================================

export const SRI_LANKA_HUBS = [
  {
    destination: 'Ella',
    regionSubtitle: 'Misty Tea Peaks & Waterfall Valleys',
    center: { lat: 6.8667, lng: 81.0466 },
    vibeWeights: { Calm: 10, Chill: 9, Nature: 10, Adventure: 9, Romantic: 8, Culture: 4, Beach: 0 },
    vehicleBonus: 10,
    noVehicleBonus: 6,
    partnerWeights: { Solo: 9, Couple: 10, Friends: 9, Family: 7 },
    keywords: ['tea', 'mist', 'misty', 'waterfall', 'waterfalls', 'hike', 'trek', 'train', 'bridge', 'cafe', 'cafes', 'quiet', 'mountain', 'hill'],
    nearbyHub: 'Nuwara Eliya',
    hotels: [
      {
        id: 'ella-h1',
        type: 'hotel',
        name: '98 Acres Resort & Spa',
        lat: 6.8614,
        lng: 81.0598,
        pricePerNight: 145,
        rating: 4.9,
        address: 'Uva Greenland Estate, Ella',
        image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=80',
        description: 'Luxury chalet retreat set inside a scenic 98-acre tea estate overlooking Little Adam’s Peak.'
      },
      {
        id: 'ella-h2',
        type: 'hotel',
        name: 'Ella Misty Cliffside Lodge',
        lat: 6.8705,
        lng: 81.0442,
        pricePerNight: 65,
        rating: 4.7,
        address: 'Kitalella Road, Ella',
        image: 'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=800&q=80',
        description: 'Warm timber eco-lodge featuring private balconies over the Ella Gap valley.'
      },
      {
        id: 'ella-h3',
        type: 'hotel',
        name: 'Tea Garden Cozy Cabins',
        lat: 6.8648,
        lng: 81.0491,
        pricePerNight: 42,
        rating: 4.6,
        address: 'Wellawaya Road, Ella',
        image: 'https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&fit=crop&w=800&q=80',
        description: 'Quiet boutique cabins tucked near artisan cafes and morning mountain trails.'
      }
    ],
    places: [
      {
        id: 'ella-p1',
        type: 'place',
        name: 'Nine Arches Bridge',
        category: 'Culture',
        lat: 6.8768,
        lng: 81.0608,
        cost: 0,
        duration: '1.5 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1589182373726-e4f658ab50f0?auto=format&fit=crop&w=800&q=80',
        description: 'Iconic colonial-era stone viaduct framed by emerald jungle and passing highland trains.'
      },
      {
        id: 'ella-p2',
        type: 'place',
        name: 'Little Adam’s Peak Trail',
        category: 'Adventure',
        lat: 6.8624,
        lng: 81.0543,
        cost: 0,
        duration: '2 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1544735716-392fe2489ffa?auto=format&fit=crop&w=800&q=80',
        description: 'Accessible ridge hike through lush tea rows leading to panoramic mountain vistas.'
      },
      {
        id: 'ella-p3',
        type: 'place',
        name: 'Ravana Falls Cascade',
        category: 'Nature',
        lat: 6.8406,
        lng: 81.0544,
        cost: 0,
        duration: '1 hr',
        rating: 4.6,
        image: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=800&q=80',
        description: 'Dramatic 25-meter multi-tiered waterfall surrounded by cool rocky pools.'
      },
      {
        id: 'ella-p4',
        type: 'place',
        name: 'Halpewatte Tea Factory & Tasting',
        category: 'Calm',
        lat: 6.8852,
        lng: 81.0419,
        cost: 12,
        duration: '1.5 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1546768292-fb12f6c92568?auto=format&fit=crop&w=800&q=80',
        description: 'Guided artisan Ceylon tea tasting overlooking misty Uva hills.'
      },
      {
        id: 'ella-p5',
        type: 'place',
        name: 'Lipton’s Seat Panorama',
        category: 'Nature',
        lat: 6.7801,
        lng: 81.0156,
        cost: 5,
        duration: '2.5 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=800&q=80',
        description: 'Sunrise viewpoint across seven provinces at the historic Dambatenne estate.'
      },
      {
        id: 'ella-p6',
        type: 'place',
        name: 'Chill Cafe & Mountain Terrace',
        category: 'Chill',
        lat: 6.8669,
        lng: 81.0462,
        cost: 15,
        duration: '1.5 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1517248135467-4c7edcad34c4?auto=format&fit=crop&w=800&q=80',
        description: 'Laid-back open-air terrace cafe with local Sri Lankan tapas and mountain breezes.'
      },
      {
        id: 'ella-p7',
        type: 'place',
        name: 'Diyaluma Upper Waterfall Pools',
        category: 'Adventure',
        lat: 6.7333,
        lng: 81.0315,
        cost: 8,
        duration: '3 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1432405972618-c60b0225b8f9?auto=format&fit=crop&w=800&q=80',
        description: 'Natural cliff-edge infinity rock pools atop Sri Lanka’s second tallest waterfall.'
      }
    ]
  },
  {
    destination: 'Galle',
    regionSubtitle: 'Dutch Fort Heritage & Southern Coast',
    center: { lat: 6.0367, lng: 80.2170 },
    vibeWeights: { Beach: 9, Culture: 9, Chill: 9, Romantic: 9, Calm: 8, Nature: 6, Adventure: 4 },
    vehicleBonus: 7,
    noVehicleBonus: 12,
    partnerWeights: { Solo: 9, Couple: 10, Friends: 8, Family: 9 },
    keywords: ['fort', 'history', 'heritage', 'cafe', 'cafes', 'quiet', 'beach', 'ocean', 'lighthouse', 'sunset', 'boutique', 'walk'],
    nearbyHub: 'Mirissa',
    hotels: [
      {
        id: 'galle-h1',
        type: 'hotel',
        name: 'Fort Bazaar Boutique Mansion',
        lat: 6.0285,
        lng: 80.2176,
        pricePerNight: 135,
        rating: 4.9,
        address: 'Church Street, Galle Fort',
        image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=80',
        description: '17th-century merchant townhouse inside UNESCO Galle Fort with tranquil courtyard spa.'
      },
      {
        id: 'galle-h2',
        type: 'hotel',
        name: 'Rampart Breeze Heritage Villa',
        lat: 6.0261,
        lng: 80.2158,
        pricePerNight: 72,
        rating: 4.7,
        address: 'Lighthouse Street, Galle Fort',
        image: 'https://images.unsplash.com/photo-1551882547-ff40c63fe5fa?auto=format&fit=crop&w=800&q=80',
        description: 'Cozy colonial suites steps away from oceanfront sunset ramparts and artisan bakeries.'
      },
      {
        id: 'galle-h3',
        type: 'hotel',
        name: 'Unawatuna Coral Cove Stay',
        lat: 6.0118,
        lng: 80.2496,
        pricePerNight: 48,
        rating: 4.5,
        address: 'Yaddehimulla Road, Unawatuna',
        image: 'https://images.unsplash.com/photo-1571003123894-1f0594d2b5d9?auto=format&fit=crop&w=800&q=80',
        description: 'Relaxed coastal rooms tucked beneath swaying palms near Jungle Beach.'
      }
    ],
    places: [
      {
        id: 'galle-p1',
        type: 'place',
        name: 'Galle Dutch Fort & Ramparts',
        category: 'Culture',
        lat: 6.0267,
        lng: 80.2168,
        cost: 0,
        duration: '2 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?auto=format&fit=crop&w=800&q=80',
        description: 'UNESCO-listed cobblestone citadel with Dutch-colonial mansions and ocean views.'
      },
      {
        id: 'galle-p2',
        type: 'place',
        name: 'Flag Rock & Galle Lighthouse',
        category: 'Romantic',
        lat: 6.0246,
        lng: 80.2194,
        cost: 0,
        duration: '1 hr',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=800&q=80',
        description: 'Iconic white coastal lighthouse and prime Indian Ocean sunset promenade.'
      },
      {
        id: 'galle-p3',
        type: 'place',
        name: 'Pedlar Street Artisan Cafes',
        category: 'Chill',
        lat: 6.0277,
        lng: 80.2179,
        cost: 14,
        duration: '1.5 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1501339847302-ac426a4a7cbb?auto=format&fit=crop&w=800&q=80',
        description: 'Shaded courtyard coffee roasters, gelato parlors, and independent bookshops.'
      },
      {
        id: 'galle-p4',
        type: 'place',
        name: 'Jungle Beach & Rumassala Trail',
        category: 'Beach',
        lat: 6.0176,
        lng: 80.2397,
        cost: 2,
        duration: '2.5 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1506929562872-bb421503ef21?auto=format&fit=crop&w=800&q=80',
        description: 'Sheltered turquoise cove backed by tropical coastal forest and calm snorkeling.'
      },
      {
        id: 'galle-p5',
        type: 'place',
        name: 'National Maritime Museum',
        category: 'Culture',
        lat: 6.0281,
        lng: 80.2165,
        cost: 5,
        duration: '1 hr',
        rating: 4.5,
        image: 'https://images.unsplash.com/photo-1546708973-b339540b5162?auto=format&fit=crop&w=800&q=80',
        description: 'Preserved Dutch warehouse showcasing historic maritime artifacts and shipwrecks.'
      },
      {
        id: 'galle-p6',
        type: 'place',
        name: 'Koggala Lake Cinnamon Island Boat',
        category: 'Calm',
        lat: 5.9935,
        lng: 80.3342,
        cost: 18,
        duration: '2 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1544735716-392fe2489ffa?auto=format&fit=crop&w=800&q=80',
        description: 'Peaceful mangrove lagoon boat ride visiting traditional spice growers.'
      }
    ]
  },
  {
    destination: 'Mirissa',
    regionSubtitle: 'Palm Bays, Surfing & Ocean Sunsets',
    center: { lat: 5.9483, lng: 80.4578 },
    vibeWeights: { Beach: 10, Chill: 10, Calm: 8, Romantic: 9, Adventure: 7, Nature: 7, Culture: 2 },
    vehicleBonus: 6,
    noVehicleBonus: 11,
    partnerWeights: { Solo: 9, Couple: 9, Friends: 10, Family: 8 },
    keywords: ['beach', 'whale', 'whales', 'surf', 'surfing', 'ocean', 'sea', 'palm', 'sunset', 'chill', 'swim', 'snorkel'],
    nearbyHub: 'Galle',
    hotels: [
      {
        id: 'mirissa-h1',
        type: 'hotel',
        name: 'Sri Sharavi Beach Villas',
        lat: 5.9442,
        lng: 80.4712,
        pricePerNight: 120,
        rating: 4.9,
        address: 'Kamburugamuwa Coast, Mirissa',
        image: 'https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&fit=crop&w=800&q=80',
        description: 'Oceanfront infinity-pool sanctuary with direct sandy beach access.'
      },
      {
        id: 'mirissa-h2',
        type: 'hotel',
        name: 'Coconut Tree Bay Retreat',
        lat: 5.9467,
        lng: 80.4596,
        pricePerNight: 62,
        rating: 4.7,
        address: 'Harbour Road, Mirissa',
        image: 'https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&fit=crop&w=800&q=80',
        description: 'Bright coastal suites minutes from Coconut Tree Hill and surf breaks.'
      },
      {
        id: 'mirissa-h3',
        type: 'hotel',
        name: 'Palm Breeze Surf Hostel & Rooms',
        lat: 5.9498,
        lng: 80.4535,
        pricePerNight: 36,
        rating: 4.6,
        address: 'Matara Road, Mirissa',
        image: 'https://images.unsplash.com/photo-1571003123894-1f0594d2b5d9?auto=format&fit=crop&w=800&q=80',
        description: 'Chill social coastal stay ideal for surfers and sunrise beach walks.'
      }
    ],
    places: [
      {
        id: 'mirissa-p1',
        type: 'place',
        name: 'Coconut Tree Hill',
        category: 'Romantic',
        lat: 5.9408,
        lng: 80.4648,
        cost: 0,
        duration: '1 hr',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=800&q=80',
        description: 'Iconic red-cliff coconut grove jutting above crashing turquoise swells.'
      },
      {
        id: 'mirissa-p2',
        type: 'place',
        name: 'Mirissa Whale Watching Harbour',
        category: 'Adventure',
        lat: 5.9438,
        lng: 80.4519,
        cost: 35,
        duration: '3.5 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1544551763-46a013bb70d5?auto=format&fit=crop&w=800&q=80',
        description: 'Morning ocean expedition spotting blue whales and spinner dolphins.'
      },
      {
        id: 'mirissa-p3',
        type: 'place',
        name: 'Secret Beach Lagoon',
        category: 'Beach',
        lat: 5.9479,
        lng: 80.4452,
        cost: 0,
        duration: '2 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1506929562872-bb421503ef21?auto=format&fit=crop&w=800&q=80',
        description: 'Secluded rock-framed cove ideal for calm swimming and golden-hour cocktails.'
      },
      {
        id: 'mirissa-p4',
        type: 'place',
        name: 'Weligama Bay Surf Lessons',
        category: 'Adventure',
        lat: 5.9721,
        lng: 80.4292,
        cost: 20,
        duration: '2 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1502680390469-be75c86b636f?auto=format&fit=crop&w=800&q=80',
        description: 'Gentle sandy-bottom swells perfect for beginner and intermediate surfing.'
      },
      {
        id: 'mirissa-p5',
        type: 'place',
        name: 'Parrot Rock Sunset Point',
        category: 'Chill',
        lat: 5.9445,
        lng: 80.4593,
        cost: 0,
        duration: '1 hr',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=800&q=80',
        description: 'Tidal sandbar island climb overlooking the sweeping curve of Mirissa Bay.'
      },
      {
        id: 'mirissa-p6',
        type: 'place',
        name: 'Shady Lane Beachfront Cafe',
        category: 'Calm',
        lat: 5.9488,
        lng: 80.4561,
        cost: 12,
        duration: '1.5 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1517248135467-4c7edcad34c4?auto=format&fit=crop&w=800&q=80',
        description: 'Tropical smoothie bowls, iced lattes, and shaded hammock lounging.'
      }
    ]
  },
  {
    destination: 'Kandy',
    regionSubtitle: 'Sacred Cultural Capital & Botanical Hills',
    center: { lat: 7.2906, lng: 80.6337 },
    vibeWeights: { Culture: 10, Calm: 8, Nature: 8, Chill: 6, Romantic: 6, Adventure: 5, Beach: 0 },
    vehicleBonus: 8,
    noVehicleBonus: 10,
    partnerWeights: { Solo: 7, Couple: 8, Friends: 7, Family: 10 },
    keywords: ['temple', 'tooth', 'culture', 'botanical', 'garden', 'lake', 'history', 'museum', 'tea'],
    nearbyHub: 'Sigiriya',
    hotels: [
      {
        id: 'kandy-h1',
        type: 'hotel',
        name: 'The Radh Luxury Boutique Hotel',
        lat: 7.2936,
        lng: 80.6382,
        pricePerNight: 95,
        rating: 4.8,
        address: 'Colombo Street, Kandy',
        image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=80',
        description: 'Elegant boutique hotel a short stroll from Kandy Lake and the Sacred Temple.'
      },
      {
        id: 'kandy-h2',
        type: 'hotel',
        name: 'Kandy Lakefront Heritage Inn',
        lat: 7.2898,
        lng: 80.6425,
        pricePerNight: 58,
        rating: 4.6,
        address: 'Sangaraja Mawatha, Kandy',
        image: 'https://images.unsplash.com/photo-1551882547-ff40c63fe5fa?auto=format&fit=crop&w=800&q=80',
        description: 'Tranquil lakeside rooms with views of Udawattakele sanctuary canopy.'
      },
      {
        id: 'kandy-h3',
        type: 'hotel',
        name: 'Knuckles Ridge Villa',
        lat: 7.3012,
        lng: 80.6514,
        pricePerNight: 44,
        rating: 4.5,
        address: 'Tennekumbura Hills, Kandy',
        image: 'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=800&q=80',
        description: 'Peaceful hillside guesthouse surrounded by lush spice trees and birdlife.'
      }
    ],
    places: [
      {
        id: 'kandy-p1',
        type: 'place',
        name: 'Temple of the Sacred Tooth Relic',
        category: 'Culture',
        lat: 7.2936,
        lng: 80.6413,
        cost: 15,
        duration: '2 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?auto=format&fit=crop&w=800&q=80',
        description: 'Sri Lanka’s revered royal palace and UNESCO Buddhist pilgrimage shrine.'
      },
      {
        id: 'kandy-p2',
        type: 'place',
        name: 'Royal Botanical Gardens, Peradeniya',
        category: 'Nature',
        lat: 7.2715,
        lng: 80.5956,
        cost: 10,
        duration: '2.5 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1546768292-fb12f6c92568?auto=format&fit=crop&w=800&q=80',
        description: '147-acre historic gardens famed for towering Royal Palm avenues and orchid house.'
      },
      {
        id: 'kandy-p3',
        type: 'place',
        name: 'Kandy Lake Promenade & Viewpoint',
        category: 'Calm',
        lat: 7.2882,
        lng: 80.6355,
        cost: 0,
        duration: '1 hr',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1586861635167-e5223aadc9fe?auto=format&fit=crop&w=800&q=80',
        description: 'Scenic waterside stroll framed by historic stone parapets and mist hills.'
      },
      {
        id: 'kandy-p4',
        type: 'place',
        name: 'Bahirawakanda Vihara Buddha Statue',
        category: 'Culture',
        lat: 7.2917,
        lng: 80.6300,
        cost: 3,
        duration: '1 hr',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1546708973-b339540b5162?auto=format&fit=crop&w=800&q=80',
        description: 'Hilltop monument offering 360-degree panoramic city views.'
      },
      {
        id: 'kandy-p5',
        type: 'place',
        name: 'Udawattakele Forest Reserve',
        category: 'Nature',
        lat: 7.2989,
        lng: 80.6422,
        cost: 6,
        duration: '2 hrs',
        rating: 4.6,
        image: 'https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=800&q=80',
        description: 'Quiet old-growth royal rainforest trail right above the temple complex.'
      },
      {
        id: 'kandy-p6',
        type: 'place',
        name: 'Ceylon Tea Museum, Hantana',
        category: 'Chill',
        lat: 7.2692,
        lng: 80.6327,
        cost: 8,
        duration: '1.5 hrs',
        rating: 4.6,
        image: 'https://images.unsplash.com/photo-1546768292-fb12f6c92568?auto=format&fit=crop&w=800&q=80',
        description: 'Restored 1925 tea factory featuring vintage machinery and panoramic tea lounge.'
      }
    ]
  },
  {
    destination: 'Sigiriya',
    regionSubtitle: 'Ancient Lion Rock & Wildlife Safaris',
    center: { lat: 7.9570, lng: 80.7603 },
    vibeWeights: { Adventure: 10, Culture: 10, Nature: 9, Calm: 5, Chill: 4, Romantic: 5, Beach: 0 },
    vehicleBonus: 12,
    noVehicleBonus: 3,
    partnerWeights: { Solo: 7, Couple: 8, Friends: 10, Family: 8 },
    keywords: ['rock', 'lion', 'fortress', 'ancient', 'safari', 'elephant', 'elephants', 'wildlife', 'jungle', 'climb', 'hike'],
    nearbyHub: 'Kandy',
    hotels: [
      {
        id: 'sig-h1',
        type: 'hotel',
        name: 'Aliya Resort & Spa',
        lat: 7.9348,
        lng: 80.7351,
        pricePerNight: 115,
        rating: 4.8,
        address: 'Audangawa, Sigiriya',
        image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=80',
        description: 'Sprawling nature resort with infinity pool gazing straight toward Lion Rock.'
      },
      {
        id: 'sig-h2',
        type: 'hotel',
        name: 'Sigiriya Village Eco Retreat',
        lat: 7.9519,
        lng: 80.7512,
        pricePerNight: 64,
        rating: 4.6,
        address: 'Hotel Road, Sigiriya',
        image: 'https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&fit=crop&w=800&q=80',
        description: 'Garden cottages shaded by ancient canopy trees minutes from the fortress moat.'
      },
      {
        id: 'sig-h3',
        type: 'hotel',
        name: 'Pidurangala Jungle Lodge',
        lat: 7.9635,
        lng: 80.7621,
        pricePerNight: 39,
        rating: 4.7,
        address: 'Pidurangala Road, Sigiriya',
        image: 'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=800&q=80',
        description: 'Rustic hideaway ideal for early-morning summit climbs and wildlife tours.'
      }
    ],
    places: [
      {
        id: 'sig-p1',
        type: 'place',
        name: 'Sigiriya Lion Rock Fortress',
        category: 'Culture',
        lat: 7.9570,
        lng: 80.7603,
        cost: 30,
        duration: '3 hrs',
        rating: 5.0,
        image: 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?auto=format&fit=crop&w=800&q=80',
        description: '5th-century sky citadel featuring water gardens, frescoes, and summit palace ruins.'
      },
      {
        id: 'sig-p2',
        type: 'place',
        name: 'Pidurangala Rock Sunrise Hike',
        category: 'Adventure',
        lat: 7.9665,
        lng: 80.7618,
        cost: 4,
        duration: '2 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1544735716-392fe2489ffa?auto=format&fit=crop&w=800&q=80',
        description: 'Boulder-scramble sunrise peak offering the iconic frontal view of Lion Rock.'
      },
      {
        id: 'sig-p3',
        type: 'place',
        name: 'Minneriya National Park Elephant Safari',
        category: 'Nature',
        lat: 8.0211,
        lng: 80.8286,
        cost: 40,
        duration: '3.5 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1564760055775-d63b17a55c44?auto=format&fit=crop&w=800&q=80',
        description: 'Afternoon 4x4 jeep safari beside the ancient tank famous for wild elephant gatherings.'
      },
      {
        id: 'sig-p4',
        type: 'place',
        name: 'Dambulla Golden Cave Temple',
        category: 'Culture',
        lat: 7.8567,
        lng: 80.6492,
        cost: 8,
        duration: '2 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1546708973-b339540b5162?auto=format&fit=crop&w=800&q=80',
        description: 'UNESCO cliffside monastery housing five sanctuaries of ancient murals and statues.'
      },
      {
        id: 'sig-p5',
        type: 'place',
        name: 'Hiriwadunna Village Lake Canoe',
        category: 'Calm',
        lat: 7.9776,
        lng: 80.7289,
        cost: 12,
        duration: '2 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=800&q=80',
        description: 'Peaceful catamaran crossing over lotus-filled waters with farm-to-table lunch.'
      }
    ]
  },
  {
    destination: 'Nuwara Eliya',
    regionSubtitle: 'Cool Highland Mist & Colonial Tea Estates',
    center: { lat: 6.9497, lng: 80.7891 },
    vibeWeights: { Calm: 10, Chill: 9, Nature: 9, Romantic: 8, Culture: 5, Adventure: 6, Beach: 0 },
    vehicleBonus: 11,
    noVehicleBonus: 4,
    partnerWeights: { Solo: 6, Couple: 9, Friends: 7, Family: 10 },
    keywords: ['tea', 'garden', 'gardens', 'lake', 'cool', 'cold', 'mist', 'colonial', 'waterfall', 'quiet', 'calm', 'flowers'],
    nearbyHub: 'Ella',
    hotels: [
      {
        id: 'ne-h1',
        type: 'hotel',
        name: 'The Grand Hotel Colonial Heritage',
        lat: 6.9685,
        lng: 80.7662,
        pricePerNight: 125,
        rating: 4.8,
        address: 'Grand Hotel Road, Nuwara Eliya',
        image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=80',
        description: 'Tudor-style heritage estate famous for manicured lawns, fireplace lounges, and high tea.'
      },
      {
        id: 'ne-h2',
        type: 'hotel',
        name: 'Gregory Lakefront Cottage',
        lat: 6.9562,
        lng: 80.7795,
        pricePerNight: 62,
        rating: 4.6,
        address: 'Gregory Lake Road, Nuwara Eliya',
        image: 'https://images.unsplash.com/photo-1551882547-ff40c63fe5fa?auto=format&fit=crop&w=800&q=80',
        description: 'Cozy highland bungalow overlooking misty Lake Gregory.'
      },
      {
        id: 'ne-h3',
        type: 'hotel',
        name: 'Moon Plains Tea Loft',
        lat: 6.9421,
        lng: 80.7955,
        pricePerNight: 45,
        rating: 4.6,
        address: 'Seetha Eliya Road, Nuwara Eliya',
        image: 'https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&fit=crop&w=800&q=80',
        description: 'Quiet wooden retreat surrounded by misty vegetable terraces and pine ridges.'
      }
    ],
    places: [
      {
        id: 'ne-p1',
        type: 'place',
        name: 'Lake Gregory Lakeside Walk',
        category: 'Calm',
        lat: 6.9568,
        lng: 80.7782,
        cost: 2,
        duration: '1.5 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1586861635167-e5223aadc9fe?auto=format&fit=crop&w=800&q=80',
        description: 'Cool lakeside boardwalk with swan boats, pony trails, and afternoon mist.'
      },
      {
        id: 'ne-p2',
        type: 'place',
        name: 'Hakgala Botanical Gardens',
        category: 'Nature',
        lat: 6.9272,
        lng: 80.8226,
        cost: 10,
        duration: '2 hrs',
        rating: 4.8,
        image: 'https://images.unsplash.com/photo-1546768292-fb12f6c92568?auto=format&fit=crop&w=800&q=80',
        description: 'High-altitude cloud forest rose gardens nestled below Hakgala Rock.'
      },
      {
        id: 'ne-p3',
        type: 'place',
        name: 'Pedro Tea Estate & Cafe',
        category: 'Chill',
        lat: 6.9602,
        lng: 80.7998,
        cost: 6,
        duration: '1.5 hrs',
        rating: 4.7,
        image: 'https://images.unsplash.com/photo-1501339847302-ac426a4a7cbb?auto=format&fit=crop&w=800&q=80',
        description: 'Historic highland tea factory serving fresh single-origin pekoe on a misty deck.'
      },
      {
        id: 'ne-p4',
        type: 'place',
        name: 'Horton Plains & World’s End',
        category: 'Adventure',
        lat: 6.8096,
        lng: 80.8025,
        cost: 28,
        duration: '4 hrs',
        rating: 4.9,
        image: 'https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=800&q=80',
        description: 'Montane grassland loop trail leading to an iconic 880-meter sheer escarpment.'
      },
      {
        id: 'ne-p5',
        type: 'place',
        name: 'Lover’s Leap Waterfall',
        category: 'Romantic',
        lat: 6.9746,
        lng: 80.7918,
        cost: 0,
        duration: '1.5 hrs',
        rating: 4.6,
        image: 'https://images.unsplash.com/photo-1432405972618-c60b0225b8f9?auto=format&fit=crop&w=800&q=80',
        description: 'Slender 30-meter highland cascade tucked behind fragrant tea hills.'
      }
    ]
  }
];

// ============================================================================
// HELPER UTILITIES
// ============================================================================
function getHubByName(name) {
  const lower = (name || '').toLowerCase();
  return SRI_LANKA_HUBS.find(h => h.destination.toLowerCase() === lower) || SRI_LANKA_HUBS[0];
}

const HILL_HUBS = new Set(['kandy', 'ella', 'nuwara eliya', 'badulla', 'matale']);

function calcHaversineKm(lat1, lng1, lat2, lng2) {
  const r = 6371;
  const p1 = (Number(lat1) * Math.PI) / 180;
  const p2 = (Number(lat2) * Math.PI) / 180;
  const dp = ((Number(lat2) - Number(lat1)) * Math.PI) / 180;
  const dl = ((Number(lng2) - Number(lng1)) * Math.PI) / 180;
  const a = Math.sin(dp / 2) ** 2 + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) ** 2;
  return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function estimateRoadLeg(lat1, lng1, lat2, lng2, destination = '') {
  const straight = calcHaversineKm(lat1, lng1, lat2, lng2);
  const isHill = HILL_HUBS.has(String(destination || '').toLowerCase());
  const km = Math.round(straight * (isHill ? 1.65 : 1.3) * 10) / 10;
  const mins = km <= 0.05 ? 0 : Math.max(4, Math.round((km / (isHill ? 34 : 50)) * 60 + 4));
  return { km, mins };
}

function chooseHotelForBudget(hotels, perNightCap, description = '') {
  const desc = (description || '').toLowerCase();
  const scored = [...hotels].map(h => {
    let score = h.rating * 2;
    const text = `${h.name} ${h.description} ${h.address || ''}`.toLowerCase();
    desc.split(/[,\s]+/).forEach(tok => {
      if (tok.length > 3 && text.includes(tok)) score += 4;
    });
    if (h.pricePerNight <= perNightCap) score += 3;
    else score -= 2;
    return { h, score };
  });
  scored.sort((a, b) => b.score - a.score);
  return scored[0]?.h || hotels[0];
}

function rankPlacesByPreferences(places, vibes = [], description = '') {
  const vibeSet = new Set(vibes);
  const words = (description || '').toLowerCase().split(/\W+/).filter(w => w.length > 3);

  return [...places].sort((a, b) => {
    const score = (p) => {
      let s = p.rating * 2;
      if (vibeSet.has(p.category)) s += 8;
      if (vibeSet.has('Romantic') && (p.category === 'Calm' || p.category === 'Beach')) s += 4;
      if (vibeSet.has('Calm') && p.category === 'Chill') s += 4;
      if (vibeSet.has('Chill') && p.category === 'Calm') s += 4;
      const text = `${p.name} ${p.description} ${p.category}`.toLowerCase();
      words.forEach(w => { if (text.includes(w)) s += 6; });
      return s;
    };
    return score(b) - score(a);
  });
}

function orderStopsDijkstra(stops, originLat, originLng, destination) {
  const places = stops.filter(s => s.type !== 'hotel');
  const hotels = stops.filter(s => s.type === 'hotel');
  const remaining = [...places];
  const ordered = [];
  let cLat = originLat;
  let cLng = originLng;

  while (remaining.length > 0) {
    let bestIdx = 0;
    let bestDist = Infinity;
    for (let i = 0; i < remaining.length; i++) {
      const { km } = estimateRoadLeg(cLat, cLng, remaining[i].lat, remaining[i].lng, destination);
      if (km < bestDist) {
        bestDist = km;
        bestIdx = i;
      }
    }
    const [picked] = remaining.splice(bestIdx, 1);
    ordered.push(picked);
    cLat = picked.lat;
    cLng = picked.lng;
  }
  return [...ordered, ...hotels];
}

/**
 * Recomputes total cost breakdown AND Dijkstra shortest-path leg distances/drive times.
 */
export function recalculateTripTotals(trip, reorderWithDijkstra = false) {
  if (!trip) return trip;
  let lodgingTotal = 0;
  let activitiesTotal = 0;
  let totalRouteDistanceKm = 0;
  let totalDriveMinutes = 0;

  let prevLat = Number(trip.startCoords?.lat ?? 6.9271);
  let prevLng = Number(trip.startCoords?.lng ?? 79.8612);
  let prevName = trip.startLocation || 'Colombo';
  let globalIdx = 0;

  const nextDays = (trip.days || []).map(day => {
    const rawStops = day.stops || [];
    const ordered = reorderWithDijkstra
      ? orderStopsDijkstra(rawStops, prevLat, prevLng, trip.destination)
      : rawStops;

    let dayKm = 0;
    let dayMins = 0;
    const enrichedStops = ordered.map(stop => {
      globalIdx += 1;
      const isHotel = stop.type === 'hotel';
      const cost = Number(isHotel ? (stop.pricePerNight ?? stop.cost ?? 0) : (stop.cost ?? 0));
      if (isHotel) lodgingTotal += cost;
      else activitiesTotal += cost;

      const leg = estimateRoadLeg(prevLat, prevLng, stop.lat ?? prevLat, stop.lng ?? prevLng, trip.destination);
      dayKm += leg.km;
      dayMins += leg.mins;
      totalRouteDistanceKm += leg.km;
      totalDriveMinutes += leg.mins;

      const shortestPathNodes = [prevName, stop.name];
      prevLat = Number(stop.lat ?? prevLat);
      prevLng = Number(stop.lng ?? prevLng);
      prevName = stop.name;

      return {
        ...stop,
        orderIndex: globalIdx,
        distanceFromPrevKm: leg.km,
        estimatedDriveMinutes: leg.mins,
        shortestPathNodes,
        tier: stop.tier || (isHotel ? (cost >= 140 ? 'Luxury' : cost >= 75 ? 'Mid-Range' : 'Budget') : undefined),
        starRating: stop.starRating || (isHotel ? (cost >= 140 ? 5 : 4) : undefined)
      };
    });

    return {
      ...day,
      dayRouteDistanceKm: Math.round(dayKm * 10) / 10,
      dayDriveMinutes: dayMins,
      stops: enrichedStops
    };
  });

  const daysCount = Math.max(1, nextDays.length);
  const transportEstimate = trip.hasVehicle ? daysCount * 12 : daysCount * 22;
  const totalEstimatedCost = Math.round(lodgingTotal + activitiesTotal + transportEstimate);

  return {
    ...trip,
    days: nextDays,
    daysCount,
    lodgingTotal: Math.round(lodgingTotal),
    activitiesTotal: Math.round(activitiesTotal),
    transportEstimate,
    totalEstimatedCost,
    totalRouteDistanceKm: Math.round(totalRouteDistanceKm * 10) / 10,
    totalDriveMinutes
  };
}

/**
 * 1. Generates a realistic Surprise Trip using Sri Lanka dummy data.
 */
export function generateDummyTrip({
  startLocation = 'Colombo',
  endLocation = '',
  budget = 350,
  days = 3,
  partners = 'Couple',
  hasVehicle = true,
  vibes = ['Chill', 'Nature'],
  description = '',
  accommodationDescription = ''
}) {
  const effectiveDesc = (accommodationDescription || description || '').trim();
  const cleanStart = (startLocation || 'Colombo').trim() || 'Colombo';
  const cleanEndInput = (endLocation || '').trim();
  const effectiveEndLocation = cleanEndInput || cleanStart;
  const isRoundTrip = effectiveEndLocation.toLowerCase() === cleanStart.toLowerCase();
  const startCoords = resolveLocationCoordinates(cleanStart);
  const endCoords = resolveLocationCoordinates(effectiveEndLocation);

  const vibeList = Array.isArray(vibes) && vibes.length > 0 ? vibes : ['Chill'];
  const descLower = effectiveDesc.toLowerCase();
  const safeDays = Math.min(Math.max(Number(days) || 3, 1), 5);
  const safeBudget = Math.max(Number(budget) || 250, 50);

  // Score all hubs to select the best surprise match
  const scored = SRI_LANKA_HUBS.map(hub => {
    let score = 0;
    vibeList.forEach((v, idx) => {
      score += (hub.vibeWeights[v] || 3) * (idx === 0 ? 2.2 : 1.5);
    });
    score += hasVehicle ? hub.vehicleBonus : hub.noVehicleBonus;
    score += (hub.partnerWeights[partners] || 7) * 1.1;

    if (descLower) {
      hub.keywords.forEach(kw => {
        if (descLower.includes(kw)) score += 7;
      });
    }

    const minHotel = Math.min(...hub.hotels.map(h => h.pricePerNight));
    const estMinTotal = minHotel * safeDays + (hasVehicle ? safeDays * 12 : safeDays * 22);
    if (estMinTotal <= safeBudget) score += 10;
    else score -= 8;

    return { hub, score };
  });

  scored.sort((a, b) => b.score - a.score);
  const chosenHub = scored[0].hub;

  const perNightCap = (safeBudget * 0.62) / safeDays;
  const chosenHotel = chooseHotelForBudget(chosenHub.hotels, perNightCap, effectiveDesc);
  const orderedPlaces = rankPlacesByPreferences(chosenHub.places, vibeList, effectiveDesc);

  // Build ordered Day 1..N schedule (2 places + 1 stay per day in visiting order)
  const stopsPerDay = !hasVehicle && (vibeList.includes('Calm') || vibeList.includes('Chill')) ? 2 : 3;
  const generatedDays = [];
  let placeCursor = 0;

  for (let d = 1; d <= safeDays; d++) {
    const dayStops = [];

    for (let s = 0; s < stopsPerDay; s++) {
      const p = orderedPlaces[placeCursor % orderedPlaces.length];
      placeCursor++;
      dayStops.push({
        ...p,
        uid: `${p.id}_d${d}_${s}_${Date.now()}`,
        dayNumber: d,
        userNote: effectiveDesc ? `Note: ${effectiveDesc}` : ''
      });
    }

    // Accommodation stop in chronological sequence (check-in / overnight stay)
    dayStops.push({
      ...chosenHotel,
      uid: `${chosenHotel.id}_d${d}_${Date.now()}`,
      dayNumber: d,
      cost: chosenHotel.pricePerNight,
      matchReason: effectiveDesc ? 'Matched your stay description & budget' : 'Top-rated stay along your route',
      userNote: d === 1 ? 'Check-in & evening rest' : 'Overnight stay'
    });

    generatedDays.push({
      dayNumber: d,
      title: `Day ${d}: ${chosenHub.destination} ${vibeList.join(' & ')} Trail`,
      stops: dayStops
    });
  }

  const vibeText = vibeList.join(' & ');
  const vehiclePhrase = hasVehicle ? 'with your own vehicle' : 'with effortless local transport';
  const surpriseReason = `We revealed ${chosenHub.destination} for your ${safeDays}-day ${vibeText.toLowerCase()} ${partners.toLowerCase()} getaway ${vehiclePhrase}!`;

  const baseTrip = {
    id: `trip_${Date.now()}`,
    status: 'SAVED',
    tripTitle: `${chosenHub.destination} Surprise Getaway`,
    destination: chosenHub.destination,
    regionSubtitle: chosenHub.regionSubtitle,
    surpriseReason,
    startLocation: cleanStart,
    endLocation: effectiveEndLocation,
    startCoords,
    endCoords,
    isRoundTrip,
    budget: safeBudget,
    daysCount: safeDays,
    partners,
    hasVehicle,
    vibes: vibeList,
    accommodationDescription: effectiveDesc,
    description: effectiveDesc,
    createdAt: new Date().toISOString(),
    days: generatedDays
  };

  return recalculateTripTotals(baseTrip, true);
}

/**
 * 2. Generates non-duplicate extension days (Day N+1, Day N+2...) for an existing trip.
 */
export function generateExtensionDays(
  existingTrip,
  { extraDays = 2, extraBudget = 180, hasVehicle = true, vibes = ['Nature'], description = '' }
) {
  const safeExtraDays = Math.min(Math.max(Number(extraDays) || 1, 1), 3);
  const safeExtraBudget = Math.max(Number(extraBudget) || 100, 30);
  const vibeList = Array.isArray(vibes) && vibes.length > 0 ? vibes : existingTrip.vibes || ['Chill'];

  const usedIds = new Set();
  (existingTrip?.days || []).forEach(day => {
    (day.stops || []).forEach(stop => {
      if (stop.id) usedIds.add(stop.id);
    });
  });

  const primaryHub = getHubByName(existingTrip?.destination);
  const secondaryHub = getHubByName(primaryHub.nearbyHub);

  // Prefer unused places from primary hub first, then smoothly extend to nearby scenic hub
  const unusedPrimaryPlaces = rankPlacesByPreferences(
    primaryHub.places.filter(p => !usedIds.has(p.id)),
    vibeList,
    description
  );
  const secondaryPlaces = rankPlacesByPreferences(
    secondaryHub.places.filter(p => !usedIds.has(p.id)),
    vibeList,
    description
  );

  const candidatePlaces = [...unusedPrimaryPlaces, ...secondaryPlaces];
  const fallbackPool = [...primaryHub.places, ...secondaryHub.places];

  const unusedHotels = [...primaryHub.hotels, ...secondaryHub.hotels].filter(h => !usedIds.has(h.id));
  const hotelPool = unusedHotels.length > 0 ? unusedHotels : secondaryHub.hotels;
  const chosenExtHotel = chooseHotelForBudget(hotelPool, (safeExtraBudget * 0.6) / safeExtraDays);

  const startDayNum = (existingTrip?.days?.length || 0) + 1;
  const addedDays = [];
  let cursor = 0;

  for (let i = 0; i < safeExtraDays; i++) {
    const dayNumber = startDayNum + i;
    const dayStops = [];

    for (let s = 0; s < 2; s++) {
      const source = candidatePlaces[cursor] || fallbackPool[cursor % fallbackPool.length];
      cursor++;
      dayStops.push({
        ...source,
        uid: `${source.id}_ext_d${dayNumber}_${s}_${Date.now()}`,
        dayNumber,
        userNote: description ? `Extended note: ${description}` : 'Added via Extend Trip'
      });
    }

    dayStops.push({
      ...chosenExtHotel,
      uid: `${chosenExtHotel.id}_ext_d${dayNumber}_${Date.now()}`,
      dayNumber,
      cost: chosenExtHotel.pricePerNight,
      userNote: 'Extended trip stay'
    });

    const isSecondary = candidatePlaces.length > 0 && i >= Math.ceil(unusedPrimaryPlaces.length / 2);
    const areaLabel = isSecondary ? secondaryHub.destination : primaryHub.destination;

    addedDays.push({
      dayNumber,
      title: `Day ${dayNumber}: Extended ${areaLabel} ${vibeList.join(' & ')} Loop`,
      stops: dayStops
    });
  }

  return {
    addedDays,
    addedBudget: safeExtraBudget,
    extensionSummary: `Added ${safeExtraDays} extra ${safeExtraDays === 1 ? 'day' : 'days'} around ${primaryHub.destination} & ${secondaryHub.destination}`
  };
}

/**
 * 3. Returns alternative accommodations or attractions for swapping in TripDashboard.
 */
export function getAlternativeStops(destinationName, type = 'place', excludeIds = []) {
  const hub = getHubByName(destinationName);
  const nearby = getHubByName(hub.nearbyHub);
  const excludeSet = new Set(excludeIds);

  const pool =
    type === 'hotel'
      ? [...hub.hotels, ...nearby.hotels].map(h => ({
          ...h,
          tier: h.pricePerNight >= 140 ? 'Luxury' : h.pricePerNight >= 75 ? 'Mid-Range' : 'Budget',
          starRating: h.pricePerNight >= 140 ? 5 : 4,
          amenities: h.amenities || ['Free Wi-Fi', 'Breakfast Included', 'Mountain View']
        }))
      : [...hub.places, ...nearby.places];

  const filtered = pool.filter(item => !excludeSet.has(item.id));
  return (filtered.length > 0 ? filtered : pool).slice(0, 6);
}
