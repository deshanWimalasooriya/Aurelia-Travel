/** Helpers for previewing trip changes (POST /trips/{id}/proposals). */

const refOf = (stop) => {
  const ref = Number(stop.reference_id ?? stop.referenceId ?? stop.id);
  return Number.isInteger(ref) && ref > 0 ? ref : null;
};

const signature = (days, dayKey) =>
  JSON.stringify((days || []).map((d) => [
    Number(d[dayKey]),
    (d.stops || []).map((s) => `${s.type}:${refOf(s)}`)
  ]));

/** True when the screen has changes the server doesn't, such as a new order, extra days or a note. */
export function hasUnsavedChanges(trip, serverView) {
  const hasNotes = (trip.days || []).some((d) => (d.stops || []).some((s) => s.userNote));
  return hasNotes || signature(trip.days, 'dayNumber') !== signature(serverView.days, 'day');
}

/**
 * Turns "replace this stop" or "add to this day" into an edit the server understands.
 * Returns null when the new item isn't a database record (offline sample suggestions).
 */
export function buildEdit(serverView, { dayNumber, stop, replacement }) {
  const newId = refOf(replacement);
  if (newId === null) return null;

  if (stop?.type === 'hotel') return { type: 'CHANGE_HOTEL', day: dayNumber, hotelId: newId };
  if (!stop) return { type: 'ADD_STOP', day: dayNumber, placeId: newId };

  const day = (serverView.days || []).find((d) => Number(d.day) === dayNumber);
  const match = (day?.stops || []).find((s) => s.type === 'place' && s.referenceId === refOf(stop));
  return match ? { type: 'SWAP_STOP', stopId: match.stopId, placeId: newId } : null;
}

export function describeChange({ type, day, name, from }) {
  switch (type) {
    case 'REMOVED': return `Day ${day}: remove ${name}`;
    case 'MOVED': return `Move ${name} from ${from} to Day ${day}`;
    case 'SWAPPED': return `Day ${day}: ${name} instead of ${from}`;
    case 'ADDED': return `Day ${day}: add ${name}`;
    case 'HOTEL': return from ? `Day ${day}: stay at ${name} instead of ${from}` : `Day ${day}: stay at ${name}`;
    case 'DAY_ADDED': return `New Day ${day}: ${name}`;
    default: return `Day ${day}: ${name}`;
  }
}

export function formatMinutes(total) {
  const minutes = Math.round(Number(total) || 0);
  const hours = Math.floor(minutes / 60);
  return hours > 0 ? `${hours}h ${minutes % 60}m` : `${minutes}m`;
}

/** Before/after rows for the preview; `change` is null when nothing changed. */
export function comparisonRows({ before, after }) {
  const money = (v) => `$${Number(v).toFixed(2)}`;
  const km = (v) => `${Number(v).toFixed(1)} km`;
  const row = (label, a, b, format) => {
    const diff = Number(b) - Number(a);
    const changed = format(a) !== format(b);
    return {
      label,
      before: format(a),
      after: format(b),
      change: changed ? `${diff > 0 ? '+' : '-'}${format(Math.abs(diff))}` : null,
      increased: changed && diff > 0
    };
  };
  return [
    row('Estimated cost', before.costUSD, after.costUSD, money),
    row('Distance', before.distanceKm, after.distanceKm, km),
    row('Driving time', before.driveMinutes, after.driveMinutes, formatMinutes)
  ];
}
