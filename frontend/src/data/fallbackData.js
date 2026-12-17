// Rich Sri Lanka offline fallback data + DTO field normalizers when VITE_ENABLE_OFFLINE_FALLBACK=true

export const DEFAULT_HOTEL_IMAGE =
  'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1000&q=80';

export const FALLBACK_PLATFORM_SETTINGS = {
  id: 1,
  commission_rate: 10.0,
  support_email: 'support@aureliatravel.lk',
  maintenance_mode: false,
  office_address: '42 Galle Face Center Rd, Colombo 03, Sri Lanka',
  contact_phone: '+94 11 234 5678',
  facebook_url: 'https://facebook.com/aureliatravel',
  twitter_url: 'https://x.com/aureliatravel',
  instagram_url: 'https://instagram.com/aureliatravel',
};

export const FALLBACK_PLATFORM_STATS = {
  users: 1480,
  hotels: 10,
};

export const FALLBACK_AMENITIES = [
  { id: 1, name: 'Free Wi-Fi', category: 'Connectivity', icon: 'Wifi' },
  { id: 2, name: 'Infinity Pool', category: 'Leisure', icon: 'Waves' },
  { id: 3, name: 'Air Conditioning', category: 'Comfort', icon: 'Wind' },
  { id: 4, name: 'Breakfast Included', category: 'Dining', icon: 'Coffee' },
  { id: 5, name: 'Free Parking', category: 'Transport', icon: 'Car' },
  { id: 6, name: 'Spa & Ayurveda', category: 'Wellness', icon: 'Sparkles' },
  { id: 7, name: 'Mountain View', category: 'View', icon: 'Mountain' },
  { id: 8, name: 'Beachfront Access', category: 'Location', icon: 'Umbrella' },
];

export const FALLBACK_AMENITIES_GROUPED = FALLBACK_AMENITIES.reduce((acc, a) => {
  acc[a.category] = acc[a.category] || [];
  acc[a.category].push(a);
  return acc;
}, {});

const RAW_FALLBACK_HOTELS = [
  {
    id: 1,
    name: 'Nine Skies Mountain Villa',
    city: 'Ella',
    district: 'Badulla',
    province: 'Uva',
    region: 'Central Highlands',
    country: 'Sri Lanka',
    address: 'Demodara Estate Rd, Ella',
    description: 'Misty tea-estate boutique stay overlooking Ella Gap and tea plantations.',
    property_type: 'Boutique Villas',
    star_rating: 5,
    latitude: 6.8667,
    longitude: 81.0466,
    rating: 4.85,
    review_count: 142,
    price_per_night: 185,
    main_image: 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Infinity pool', 'Mountain view', 'Breakfast included', 'Free Wi-Fi'],
  },
  {
    id: 2,
    name: 'Sigiriya Sanctuary Lodge',
    city: 'Sigiriya',
    district: 'Matale',
    province: 'Central',
    region: 'Cultural Triangle',
    country: 'Sri Lanka',
    address: 'Inamaluwa-Sigiriya Rd, Sigiriya',
    description: 'Forest pavilions facing the ancient Lion Rock fortress.',
    property_type: 'Resort',
    star_rating: 5,
    latitude: 7.951,
    longitude: 80.742,
    rating: 4.82,
    review_count: 164,
    price_per_night: 240,
    main_image: 'https://images.unsplash.com/photo-1571896349842-33c89424de2d?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Private plunge pool', 'Guided tours', 'Spa & Ayurveda', 'Free Wi-Fi'],
  },
  {
    id: 3,
    name: 'Nuwara Eliya Grand Tea Manor',
    city: 'Nuwara Eliya',
    district: 'Nuwara Eliya',
    province: 'Central',
    region: 'Hill Country',
    country: 'Sri Lanka',
    address: 'Grand Hotel Rd, Nuwara Eliya',
    description: 'Classic colonial hill-country manor with manicured gardens and high tea.',
    property_type: 'Heritage Hotel',
    star_rating: 5,
    latitude: 6.9685,
    longitude: 80.7661,
    rating: 4.78,
    review_count: 152,
    price_per_night: 195,
    main_image: 'https://images.unsplash.com/photo-1564501049412-61c2a3083791?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Tea plantation tour', 'Fireplace', 'High tea', 'Free Wi-Fi'],
  },
  {
    id: 4,
    name: 'Hanthana Mist Boutique',
    city: 'Kandy',
    district: 'Kandy',
    province: 'Central',
    region: 'Central Highlands',
    country: 'Sri Lanka',
    address: 'Upper Hanthana Rd, Kandy',
    description: 'Quiet hillside sanctuary surrounded by Hanthana forest reserve.',
    property_type: 'Boutique Villas',
    star_rating: 4,
    latitude: 7.2654,
    longitude: 80.6258,
    rating: 4.74,
    review_count: 86,
    price_per_night: 160,
    main_image: 'https://images.unsplash.com/photo-1542314831-068cd1dbfeeb?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Panoramic views', 'Ayurvedic wellness', 'Dinner included'],
  },
  {
    id: 5,
    name: 'Galle Heritage Courtyard',
    city: 'Galle',
    district: 'Galle',
    province: 'Southern',
    region: 'Southern Coast',
    country: 'Sri Lanka',
    address: 'Church St, Galle Fort',
    description: 'Restored 17th-century Dutch colonial manor inside UNESCO Galle Fort.',
    property_type: 'Boutique Villas',
    star_rating: 5,
    latitude: 6.0268,
    longitude: 80.2175,
    rating: 4.9,
    review_count: 210,
    price_per_night: 220,
    main_image: 'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Infinity pool', 'Fort courtyard', 'Breakfast included'],
  },
  {
    id: 6,
    name: 'Unawatuna Reef Pavilion',
    city: 'Galle',
    district: 'Galle',
    province: 'Southern',
    region: 'Southern Coast',
    country: 'Sri Lanka',
    address: 'Yaddehimulla Rd, Unawatuna',
    description: 'Breezy coastal retreat steps away from calm snorkeling coves.',
    property_type: 'Resort',
    star_rating: 4,
    latitude: 6.0112,
    longitude: 80.2491,
    rating: 4.55,
    review_count: 118,
    price_per_night: 155,
    main_image: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Beachfront access', 'Snorkeling cove', 'Breakfast included'],
  },
  {
    id: 7,
    name: 'Kandy Royal Lakeview Hotel',
    city: 'Kandy',
    district: 'Kandy',
    province: 'Central',
    region: 'Hill Country',
    country: 'Sri Lanka',
    address: 'Sangaraja Mawatha, Kandy',
    description: 'Upscale lakeside hotel minutes from the Temple of the Sacred Tooth Relic.',
    property_type: 'Hotel',
    star_rating: 4,
    latitude: 7.2912,
    longitude: 80.6401,
    rating: 4.62,
    review_count: 175,
    price_per_night: 165,
    main_image: 'https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Lakeside terrace', 'Infinity pool', 'Air conditioning'],
  },
  {
    id: 8,
    name: 'Mirissa Palm Cove Suites',
    city: 'Mirissa',
    district: 'Matara',
    province: 'Southern',
    region: 'Southern Coast',
    country: 'Sri Lanka',
    address: 'Beachfront Lane, Mirissa',
    description: 'Boutique beachfront suites ideal for whale-watching mornings and sunset drinks.',
    property_type: 'Boutique Villas',
    star_rating: 4,
    latitude: 5.9483,
    longitude: 80.459,
    rating: 4.71,
    review_count: 134,
    price_per_night: 175,
    main_image: 'https://images.unsplash.com/photo-1584132967334-10e028bd69f7?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Oceanfront deck', 'Sunset bar', 'Breakfast included'],
  },
  {
    id: 9,
    name: 'Ella Cloud Ridge Cabins',
    city: 'Ella',
    district: 'Badulla',
    province: 'Uva',
    region: 'Hill Country',
    country: 'Sri Lanka',
    address: 'Passara Rd, Ella',
    description: 'Cozy wooden eco-cabins with panoramic ridge views and fireplace lounge.',
    property_type: 'Eco Lodge',
    star_rating: 4,
    latitude: 6.8752,
    longitude: 81.0535,
    rating: 4.65,
    review_count: 98,
    price_per_night: 135,
    main_image: 'https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Private balcony', 'Mountain view', 'Breakfast included'],
  },
  {
    id: 10,
    name: 'Colombo Harbourfront Residence',
    city: 'Colombo',
    district: 'Colombo',
    province: 'Western',
    region: 'Coastal',
    country: 'Sri Lanka',
    address: 'Galle Face Terrace, Colombo 03',
    description: 'Modern urban luxury hotel with oceanfront sunsets and rooftop infinity pool.',
    property_type: 'Hotel',
    star_rating: 5,
    latitude: 6.9242,
    longitude: 79.8448,
    rating: 4.7,
    review_count: 240,
    price_per_night: 190,
    main_image: 'https://images.unsplash.com/photo-1551882547-ff40c63fe5fa?auto=format&fit=crop&w=1000&q=80',
    amenities: ['Rooftop pool', 'Oceanfront dining', 'Free Wi-Fi'],
  },
];

export function normalizeHotel(hotel) {
  if (!hotel || typeof hotel !== 'object') return hotel;
  const primaryImg =
    hotel.main_image ||
    hotel.image_url ||
    hotel.imageUrl ||
    (Array.isArray(hotel.images) && hotel.images.length > 0
      ? hotel.images[0]?.image_url || hotel.images[0]?.url || hotel.images[0]
      : null) ||
    DEFAULT_HOTEL_IMAGE;

  const images =
    Array.isArray(hotel.images) && hotel.images.length > 0
      ? hotel.images.map((img) =>
          typeof img === 'string'
            ? { image_url: img, url: img }
            : { ...img, image_url: img.image_url || img.url || primaryImg, url: img.url || img.image_url || primaryImg }
        )
      : [
          { image_url: primaryImg, url: primaryImg, is_primary: true },
          { image_url: 'https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=1000&q=80', url: 'https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=1000&q=80' },
          { image_url: 'https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=1000&q=80', url: 'https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=1000&q=80' },
          { image_url: 'https://images.unsplash.com/photo-1584132967334-10e028bd69f7?auto=format&fit=crop&w=1000&q=80', url: 'https://images.unsplash.com/photo-1584132967334-10e028bd69f7?auto=format&fit=crop&w=1000&q=80' },
        ];

  const priceVal = Number(
    hotel.price_per_night_from ??
      hotel.base_price_per_night ??
      hotel.price_per_night ??
      hotel.min_price ??
      hotel.price ??
      hotel.pricePerNight ??
      85
  );
  const ratingVal = Number(hotel.rating_average ?? hotel.rating ?? 4.6);
  const reviewsCount = Number(hotel.total_reviews ?? hotel.review_count ?? 45);
  const city = hotel.city || 'Colombo';
  const country = hotel.country || 'Sri Lanka';
  const regionMap = {
    Ella: 'Central Highlands',
    'Nuwara Eliya': 'Hill Country',
    Kandy: 'Central Highlands',
    Sigiriya: 'Cultural Triangle',
    Galle: 'Southern Coast',
    Mirissa: 'Southern Coast',
    Colombo: 'Coastal',
  };
  const region = hotel.region || regionMap[city] || hotel.province || country;

  return {
    ...hotel,
    country,
    region,
    address_line_1: hotel.address_line_1 || hotel.address || `${city} Center`,
    location: hotel.location || `${city}, ${region}`,
    rating: ratingVal,
    rating_average: ratingVal,
    review_count: reviewsCount,
    total_reviews: reviewsCount,
    price: priceVal,
    min_price: priceVal,
    price_per_night: priceVal,
    price_per_night_from: priceVal,
    base_price_per_night: priceVal,
    main_image: primaryImg,
    image_url: primaryImg,
    imageUrl: primaryImg,
    images,
    amenities: Array.isArray(hotel.amenities) ? hotel.amenities : ['Free Wi-Fi', 'Breakfast Included'],
  };
}

export function normalizeRoom(room) {
  if (!room || typeof room !== 'object') return room;
  const price = Number(room.base_price_per_night ?? room.price_per_night ?? room.pricePerNight ?? 85);
  const imgUrl =
    room.main_image ||
    room.image_url ||
    (Array.isArray(room.images) && room.images[0]?.url) ||
    'https://images.unsplash.com/photo-1611892440504-42a792e24d32?auto=format&fit=crop&w=1000&q=80';
  return {
    ...room,
    is_active: room.is_active ?? room.isActive ?? true,
    price_per_night: price,
    base_price_per_night: price,
    max_guests: room.max_guests ?? room.maxGuests ?? 2,
    total_quantity: room.total_quantity ?? room.totalQuantity ?? 5,
    main_image: imgUrl,
    images:
      Array.isArray(room.images) && room.images.length > 0
        ? room.images
        : [{ url: imgUrl, image_url: imgUrl }],
  };
}

export const FALLBACK_HOTELS = RAW_FALLBACK_HOTELS.map(normalizeHotel);

export function getFallbackRoomsForHotel(hotelId) {
  const numericId = Number(hotelId) || 1;
  const hotel = FALLBACK_HOTELS.find((h) => Number(h.id) === numericId) || FALLBACK_HOTELS[0];
  const basePrice = Number(hotel.price_per_night || 85);
  return [
    normalizeRoom({
      id: numericId * 10 + 1,
      hotel_id: numericId,
      name: 'Standard Garden Room',
      room_type: 'Standard',
      description: `Bright air-conditioned garden suite at ${hotel.name} with curated Sri Lankan furnishings.`,
      price_per_night: basePrice,
      max_guests: 2,
      total_quantity: 8,
      bed_type: 'Queen Bed',
      size_sqm: 28,
      main_image: 'https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=1000&q=80',
    }),
    normalizeRoom({
      id: numericId * 10 + 2,
      hotel_id: numericId,
      name: 'Deluxe Panorama Suite',
      room_type: 'Deluxe',
      description: `Spacious upper-floor sanctuary overlooking ${hotel.city} with private balcony.`,
      price_per_night: basePrice + 55,
      max_guests: 3,
      total_quantity: 4,
      bed_type: 'King Bed',
      size_sqm: 42,
      main_image: 'https://images.unsplash.com/photo-1611892440504-42a792e24d32?auto=format&fit=crop&w=1000&q=80',
    }),
  ];
}

export const FALLBACK_REVIEWS = [
  {
    id: 1,
    rating: 5,
    comment: 'Spotless hospitality, breathtaking views, and seamless check-in.',
    user_name: 'Amaya Jayawardena',
    created_at: '2026-11-18T10:00:00Z',
  },
  {
    id: 2,
    rating: 5,
    comment: 'Loved the Sri Lankan breakfast spread and helpful concierge.',
    user_name: 'Daniel Fernando',
    created_at: '2026-11-10T08:30:00Z',
  },
];

export function resolveOfflineFallbackResponse(config) {
  if (!config) return null;
  const method = (config.method || 'get').toLowerCase();
  if (method !== 'get') return null;

  const rawUrl = String(config.url || '').split('?')[0];
  const path = rawUrl.replace(/^https?:\/\/[^/]+/, '').replace(/^\/api/, '');
  const query = config.url?.includes('?') ? config.url.split('?')[1] : '';
  const searchParams = new URLSearchParams(query);

  if (path === '/platform/settings/public' || path === '/platform/public' || path === '/platform/settings') {
    return { success: true, offlineFallback: true, data: FALLBACK_PLATFORM_SETTINGS };
  }
  if (path === '/platform/stats/public') {
    return { success: true, offlineFallback: true, data: FALLBACK_PLATFORM_STATS };
  }
  if (path === '/hotels' || path === '/hotels/search') {
    const city = (config.params?.city || '').toLowerCase().trim();
    const list = city
      ? FALLBACK_HOTELS.filter((h) => h.city.toLowerCase().includes(city))
      : FALLBACK_HOTELS;
    return { success: true, offlineFallback: true, data: list, count: list.length };
  }
  if (path === '/hotels/top-rated') {
    const sorted = [...FALLBACK_HOTELS].sort((a, b) => b.rating - a.rating);
    return { success: true, offlineFallback: true, data: sorted, count: sorted.length };
  }
  if (path === '/hotels/newest') {
    const reversed = [...FALLBACK_HOTELS].reverse();
    return { success: true, offlineFallback: true, data: reversed, count: reversed.length };
  }
  const hotelMatch = path.match(/^\/hotels\/(\d+)$/);
  if (hotelMatch) {
    const hotelId = Number(hotelMatch[1]);
    const found = FALLBACK_HOTELS.find((h) => Number(h.id) === hotelId) || FALLBACK_HOTELS[0];
    return {
      success: true,
      offlineFallback: true,
      data: { ...found, rooms: getFallbackRoomsForHotel(found.id) },
    };
  }
  const roomsMatch = path.match(/^\/rooms\/hotel\/(\d+)$/);
  if (roomsMatch) {
    return { success: true, offlineFallback: true, data: getFallbackRoomsForHotel(roomsMatch[1]) };
  }
  if (path === '/amenities') {
    const grouped = config.params?.grouped === true || config.params?.grouped === 'true' || searchParams.get('grouped') === 'true';
    return {
      success: true,
      offlineFallback: true,
      data: grouped ? FALLBACK_AMENITIES_GROUPED : FALLBACK_AMENITIES,
    };
  }
  if (path.startsWith('/reviews/hotel/') || path === '/reviews/public') {
    return { success: true, offlineFallback: true, data: FALLBACK_REVIEWS };
  }
  return null;
}
