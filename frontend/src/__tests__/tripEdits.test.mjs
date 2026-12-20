import { describe, expect, it } from 'vitest';
import { buildEdit, comparisonRows, describeChange, hasUnsavedChanges } from '../utils/tripEdits';

const serverView = {
  days: [{ day: 1, stops: [
    { stopId: 101, type: 'place', referenceId: 11 },
    { stopId: 102, type: 'place', referenceId: 10 },
    { stopId: 103, type: 'hotel', referenceId: 1 }
  ] }]
};
const stops = [
  { type: 'place', reference_id: 11 }, { type: 'place', reference_id: 10 }, { type: 'hotel', reference_id: 1 }
];
const trip = (list) => ({ days: [{ dayNumber: 1, stops: list }] });

describe('trip edits', () => {
  it('builds swaps, hotel changes and additions from server ids', () => {
    expect(buildEdit(serverView, { dayNumber: 1, stop: stops[1], replacement: { id: 13 } }))
      .toEqual({ type: 'SWAP_STOP', stopId: 102, placeId: 13 });
    expect(buildEdit(serverView, { dayNumber: 1, stop: stops[2], replacement: { id: 6 } }))
      .toEqual({ type: 'CHANGE_HOTEL', day: 1, hotelId: 6 });
    expect(buildEdit(serverView, { dayNumber: 1, replacement: { id: 13 } }))
      .toEqual({ type: 'ADD_STOP', day: 1, placeId: 13 });
  });

  it('has no edit for sample suggestions or stops the server does not know', () => {
    expect(buildEdit(serverView, { dayNumber: 1, replacement: { id: 'ella_sample' } })).toBeNull();
    expect(buildEdit(serverView, { dayNumber: 1, stop: { type: 'place', id: 99 }, replacement: { id: 13 } })).toBeNull();
  });

  it('notices a new order, an extra day and personal notes', () => {
    expect(hasUnsavedChanges(trip(stops), serverView)).toBe(false);
    expect(hasUnsavedChanges(trip([stops[1], stops[0], stops[2]]), serverView)).toBe(true);
    expect(hasUnsavedChanges({ days: [...trip(stops).days, { dayNumber: 2, stops: [] }] }, serverView)).toBe(true);
    expect(hasUnsavedChanges(trip([{ ...stops[0], userNote: 'Go early' }, stops[1], stops[2]]), serverView)).toBe(true);
  });

  it('shows what changed and by how much', () => {
    const rows = comparisonRows({
      before: { costUSD: 598, distanceKm: 210.5, driveMinutes: 305 },
      after: { costUSD: 548, distanceKm: 210.5, driveMinutes: 330 }
    });
    expect(rows.map((r) => r.change)).toEqual(['-$50.00', null, '+25m']);
    expect(rows[0]).toMatchObject({ before: '$598.00', after: '$548.00', increased: false });
    expect(describeChange({ type: 'HOTEL', day: 2, name: 'Ridge Cabins', from: 'Mountain Villa' }))
      .toBe('Day 2: stay at Ridge Cabins instead of Mountain Villa');
  });
});
