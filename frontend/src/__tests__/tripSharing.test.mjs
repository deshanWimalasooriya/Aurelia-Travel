import { describe, expect, it } from 'vitest';
import { planToServerTrip, serverTripToPlan } from '../utils/tripMapper';

const serverTrip = {
  id: 9, title: 'Hill country', destination: 'Ella', startLocation: 'Colombo', endLocation: 'Colombo',
  budget: 400, totalEstimatedCost: 120, totalRouteDistanceKm: 210, totalDriveMinutes: 330,
  hasVehicle: true, vibes: ['Nature', 'Chill'],
  days: [{
    day: 1, title: 'Arrive',
    items: [
      { type: 'place', reference_id: 5, name: 'Nine Arch Bridge', latitude: 6.87, longitude: 81.06, costUSD: 0 },
      { type: 'hotel', reference_id: 3, name: 'Ella Lodge', latitude: 6.86, longitude: 81.04, costUSD: 80 }
    ]
  }]
};

describe('shared trip shape', () => {
  it('gives the shared page the fields it renders', () => {
    const plan = serverTripToPlan(serverTrip);
    expect(plan).toMatchObject({
      tripTitle: 'Hill country', destinationCity: 'Ella', durationDays: 1, budgetUSD: 400, vibe: 'Nature, Chill',
      recommendedHotel: { name: 'Ella Lodge', pricePerNightUSD: 80 },
      summary: { totalDistance: '210 km', totalTime: '5h 30m', totalEstimatedCost: 120 }
    });
    expect(plan.days[0].items.map((i) => i.name)).toEqual(['Nine Arch Bridge']);
    expect(plan.days[0].items[0]).toMatchObject({ latitude: 6.87, longitude: 81.06 });
  });

  it('keeps destination, length and hotel when a plan is saved, and never asks to be public', () => {
    const body = planToServerTrip({ ...serverTripToPlan(serverTrip), id: null });
    expect(body).toMatchObject({ title: 'Hill country', destination: 'Ella', duration_days: 1, budget: 400 });
    expect(body.days[0].items.map((i) => i.type)).toEqual(['place', 'hotel']);
    expect(body).not.toHaveProperty('isPublic');
    expect(body.id).toBeUndefined();
  });
});
