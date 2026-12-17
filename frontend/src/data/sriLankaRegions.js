// ============================================================================
// SRI LANKA PROVINCES (9) -> DISTRICTS (25) & REGIONAL COORDINATES
// ============================================================================

export const SRI_LANKA_PROVINCES = [
  'Western',
  'Central',
  'Southern',
  'Northern',
  'Eastern',
  'North Western',
  'North Central',
  'Uva',
  'Sabaragamuwa'
];

export const PROVINCE_DISTRICTS = {
  Western: ['Colombo', 'Gampaha', 'Kalutara'],
  Central: ['Kandy', 'Matale', 'Nuwara Eliya'],
  Southern: ['Galle', 'Matara', 'Hambantota'],
  Northern: ['Jaffna', 'Kilinochchi', 'Mannar', 'Vavuniya', 'Mullaitivu'],
  Eastern: ['Batticaloa', 'Ampara', 'Trincomalee'],
  'North Western': ['Kurunegala', 'Puttalam'],
  'North Central': ['Anuradhapura', 'Polonnaruwa'],
  Uva: ['Badulla', 'Moneragala'],
  Sabaragamuwa: ['Ratnapura', 'Kegalle']
};

export const ALL_DISTRICTS = Object.values(PROVINCE_DISTRICTS).flat();

export const SRI_LANKA_CITY_COORDS = {
  // Western
  Colombo: { lat: 6.9271, lng: 79.8612, province: 'Western' },
  Gampaha: { lat: 7.0840, lng: 80.0098, province: 'Western' },
  Negombo: { lat: 7.2008, lng: 79.8737, province: 'Western' },
  Kalutara: { lat: 6.5854, lng: 79.9607, province: 'Western' },
  // Central
  Kandy: { lat: 7.2906, lng: 80.6337, province: 'Central' },
  Matale: { lat: 7.4675, lng: 80.6234, province: 'Central' },
  Sigiriya: { lat: 7.9570, lng: 80.7603, province: 'Central' },
  'Nuwara Eliya': { lat: 6.9497, lng: 80.7891, province: 'Central' },
  // Southern
  Galle: { lat: 6.0535, lng: 80.2210, province: 'Southern' },
  Matara: { lat: 5.9549, lng: 80.5550, province: 'Southern' },
  Mirissa: { lat: 5.9483, lng: 80.4578, province: 'Southern' },
  Hambantota: { lat: 6.1429, lng: 81.1212, province: 'Southern' },
  // Northern
  Jaffna: { lat: 9.6615, lng: 80.0255, province: 'Northern' },
  Kilinochchi: { lat: 9.3803, lng: 80.3770, province: 'Northern' },
  Mannar: { lat: 8.9810, lng: 79.9044, province: 'Northern' },
  Vavuniya: { lat: 8.7542, lng: 80.4982, province: 'Northern' },
  Mullaitivu: { lat: 9.2671, lng: 80.8142, province: 'Northern' },
  // Eastern
  Batticaloa: { lat: 7.7310, lng: 81.6747, province: 'Eastern' },
  Ampara: { lat: 7.2912, lng: 81.6724, province: 'Eastern' },
  Trincomalee: { lat: 8.5874, lng: 81.2152, province: 'Eastern' },
  // North Western
  Kurunegala: { lat: 7.4863, lng: 80.3647, province: 'North Western' },
  Puttalam: { lat: 8.0408, lng: 79.8394, province: 'North Western' },
  // North Central
  Anuradhapura: { lat: 8.3114, lng: 80.4037, province: 'North Central' },
  Polonnaruwa: { lat: 7.9403, lng: 81.0188, province: 'North Central' },
  // Uva
  Badulla: { lat: 6.9934, lng: 81.0550, province: 'Uva' },
  Ella: { lat: 6.8667, lng: 81.0466, province: 'Uva' },
  Moneragala: { lat: 6.8728, lng: 81.3507, province: 'Uva' },
  // Sabaragamuwa
  Ratnapura: { lat: 6.7056, lng: 80.3847, province: 'Sabaragamuwa' },
  Kegalle: { lat: 7.2513, lng: 80.3464, province: 'Sabaragamuwa' }
};

export const MAJOR_START_END_LOCATIONS = [
  'Colombo',
  'Negombo (BIA Airport)',
  'Kandy',
  'Galle',
  'Ella',
  'Mirissa',
  'Nuwara Eliya',
  'Sigiriya',
  'Anuradhapura',
  'Polonnaruwa',
  'Jaffna',
  'Trincomalee',
  'Batticaloa',
  'Matara',
  'Hambantota',
  'Badulla',
  'Ratnapura',
  'Kurunegala',
  'Kalutara',
  'Gampaha',
  'Matale',
  'Puttalam',
  'Ampara',
  'Moneragala',
  'Kegalle',
  'Mannar',
  'Vavuniya',
  'Kilinochchi',
  'Mullaitivu'
];

export function resolveLocationCoordinates(locationName) {
  const clean = (locationName || 'Colombo').trim();
  if (clean.toLowerCase().includes('negombo') || clean.toLowerCase().includes('airport')) {
    return { lat: 7.1808, lng: 79.8841, label: clean };
  }
  const exact = Object.keys(SRI_LANKA_CITY_COORDS).find(
    k => k.toLowerCase() === clean.toLowerCase()
  );
  if (exact) {
    const { lat, lng } = SRI_LANKA_CITY_COORDS[exact];
    return { lat, lng, label: exact };
  }
  const partial = Object.keys(SRI_LANKA_CITY_COORDS).find(
    k => clean.toLowerCase().includes(k.toLowerCase())
  );
  if (partial) {
    const { lat, lng } = SRI_LANKA_CITY_COORDS[partial];
    return { lat, lng, label: clean };
  }
  return { lat: 6.9271, lng: 79.8612, label: clean || 'Colombo' };
}
