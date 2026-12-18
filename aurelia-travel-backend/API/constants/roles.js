/**
 * The only valid values of users.role. Use these constants instead of string
 * literals: checkRole() rejects anything else when the routes are loaded, so a
 * typo fails at startup instead of silently returning 403 (BUG-04).
 */
const ROLES = Object.freeze({
  USER: 'user',
  MANAGER: 'hotel_manager',
  ADMIN: 'admin',
});

const ALL_ROLES = Object.freeze(Object.values(ROLES));

module.exports = { ROLES, ALL_ROLES };
