/**
 * Ownership rules shared by every controller that mutates or reads a
 * manager's property data. Frontend checks are UX only; these are the rules.
 */
const isAdmin = (user) => user?.role === 'admin';

/** Admins manage everything; managers only hotels whose manager_id is theirs. */
const canManageHotel = (user, hotel) =>
  !!hotel && (isAdmin(user) || String(hotel.manager_id) === String(user?.userId));

/** Copy only allow-listed keys that are present in `body`. */
const pick = (body, allowed) => {
  const out = {};
  for (const key of allowed) {
    if (body[key] !== undefined) out[key] = body[key];
  }
  return out;
};

module.exports = { isAdmin, canManageHotel, pick };
