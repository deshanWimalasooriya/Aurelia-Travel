import { describe, it, expect } from 'vitest';
import { toArray } from '../utils/toArray.js';
import {
  normalizeHotel,
  normalizeRoom,
  getFallbackRoomsForHotel,
  resolveOfflineFallbackResponse,
  FALLBACK_HOTELS,
} from '../data/fallbackData.js';

function computeStrictStayNights(checkIn, checkOut) {
  if (!checkIn || !checkOut) return 0;
  const start = new Date(checkIn);
  const end = new Date(checkOut);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return 0;
  if (end <= start) return 0;
  return Math.ceil((end - start) / (1000 * 60 * 60 * 24));
}

function calculateBookingTotal(pricePerNight, checkIn, checkOut, roomQty = 1) {
  const nights = computeStrictStayNights(checkIn, checkOut);
  if (nights <= 0 || roomQty <= 0 || pricePerNight < 0) return 0;
  return Number((pricePerNight * nights * roomQty).toFixed(2));
}

describe('API Response Array Coercion (toArray)', () => {
  it('safely coerces raw arrays, Spring Boot wrappers, paginated objects, and nulls', () => {
    expect(toArray([{ id: 1 }])).toEqual([{ id: 1 }]);
    expect(toArray({ success: true, data: [{ id: 2 }] })).toEqual([{ id: 2 }]);
    expect(toArray({ content: [{ id: 3 }], totalElements: 1 })).toEqual([{ id: 3 }]);
    expect(toArray({ items: [{ id: 4 }] })).toEqual([{ id: 4 }]);
    expect(toArray({ hotels: [{ id: 5 }] }, 'hotels')).toEqual([{ id: 5 }]);
    expect(toArray(null)).toEqual([]);
    expect(toArray(undefined)).toEqual([]);
    expect(toArray('invalid')).toEqual([]);
  });
});

describe('Hotel & Room Normalization', () => {
  it('normalizeHotel maps Spring Boot snake_case and camelCase price, rating, and image fields', () => {
    const normalized = normalizeHotel({
      id: 42,
      name: 'Kandy Tea Estate',
      city: 'Kandy',
      min_price: 210,
      rating: 4.9,
      review_count: 88,
      images: [{ image_url: 'https://cdn.example/kandy.jpg', is_primary: true }],
    });

    expect(normalized.price).toBe(210);
    expect(normalized.price_per_night).toBe(210);
    expect(normalized.rating_average).toBe(4.9);
    expect(normalized.total_reviews).toBe(88);
    expect(normalized.main_image).toBe('https://cdn.example/kandy.jpg');
    expect(normalized.region).toBe('Central Highlands');
  });

  it('normalizeRoom coerces prices, guest capacity, stock quantity, and fallback images', () => {
    const normalized = normalizeRoom({
      id: 7,
      name: 'Garden Deluxe',
      pricePerNight: '145.50',
      maxGuests: 3,
      totalQuantity: 4,
      isActive: true,
    });

    expect(normalized.price_per_night).toBe(145.5);
    expect(normalized.base_price_per_night).toBe(145.5);
    expect(normalized.max_guests).toBe(3);
    expect(normalized.total_quantity).toBe(4);
    expect(normalized.is_active).toBe(true);
    expect(normalized.main_image.startsWith('https://')).toBe(true);
  });
});

describe('Offline Fallback & Catalog Resolvers', () => {
  it('getFallbackRoomsForHotel generates distinct hotel-scoped fallback rooms', () => {
    const rooms = getFallbackRoomsForHotel(1);
    expect(rooms).toHaveLength(2);
    expect(rooms[0].hotel_id).toBe(1);
    expect(rooms[0].price_per_night).toBeGreaterThan(0);
  });

  it('resolveOfflineFallbackResponse serves top-rated hotels and city search queries', () => {
    const hotelsRes = resolveOfflineFallbackResponse({ method: 'get', url: '/hotels/top-rated' });
    expect(hotelsRes.success).toBe(true);
    expect(Array.isArray(hotelsRes.data)).toBe(true);
    expect(hotelsRes.data.length).toBeGreaterThan(0);

    const ellaSearch = resolveOfflineFallbackResponse({
      method: 'get',
      url: '/hotels/search',
      params: { city: 'Ella' },
    });
    expect(ellaSearch.success).toBe(true);
    expect(ellaSearch.data.length).toBeGreaterThan(0);
    expect(ellaSearch.data.every((h) => h.city.toLowerCase().includes('ella'))).toBe(true);
  });

  it('FALLBACK_HOTELS have distinct Sri Lankan prices and valid coordinates', () => {
    const uniquePrices = new Set(FALLBACK_HOTELS.map((h) => h.price_per_night));
    expect(uniquePrices.size).toBeGreaterThan(1);
    for (const hotel of FALLBACK_HOTELS) {
      expect(hotel.latitude).toBeGreaterThan(5);
      expect(hotel.longitude).toBeGreaterThan(79);
    }
  });
});

describe('Booking Date & Pricing Calculations', () => {
  it('computes stay nights accurately and rejects inverted or zero-night dates', () => {
    expect(computeStrictStayNights('2027-08-10', '2027-08-14')).toBe(4);
    expect(computeStrictStayNights('2027-08-14', '2027-08-10')).toBe(0);
    expect(computeStrictStayNights('2027-08-10', '2027-08-10')).toBe(0);
  });

  it('calculates total booking cost across multiple nights and rooms cleanly', () => {
    expect(calculateBookingTotal(150, '2027-08-10', '2027-08-13', 2)).toBe(900);
    expect(calculateBookingTotal(150, '2027-08-13', '2027-08-10', 2)).toBe(0);
    expect(calculateBookingTotal(150, '2027-08-10', '2027-08-13', 0)).toBe(0);
  });
});
