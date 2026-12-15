/**
 * Test data helpers. Users are inserted directly and authenticated with a
 * signed cookie, so tests don't depend on the register/login endpoints.
 */
const jwt = require('jsonwebtoken');
const config = require('../../config/env');
const db = require('../../config/db');

let seq = 0;
const unique = () => `${Date.now().toString(36)}${(seq++).toString(36)}`;

async function createUser(overrides = {}) {
  const tag = unique();
  const [id] = await db('users').insert({
    username: `user_${tag}`,
    email: `user_${tag}@example.test`,
    password: '$2b$10$invalidinvalidinvalidinvalidinvalidinvalidinvalidinva', // not a usable hash
    role: 'user',
    is_active: true,
    ...overrides,
  });
  return db('users').where({ id }).first();
}

async function createHotel(managerId, overrides = {}) {
  const [id] = await db('hotels').insert({
    name: `Hotel ${unique()}`,
    address_line_1: '1 Test Road',
    city: 'Galle',
    country: 'Sri Lanka',
    manager_id: managerId,
    is_active: false,
    ...overrides,
  });
  return db('hotels').where({ id }).first();
}

async function createRoom(hotelId, overrides = {}) {
  const [id] = await db('rooms').insert({
    hotel_id: hotelId,
    title: `Room ${unique()}`,
    room_type: 'double',
    base_price_per_night: 100,
    total_quantity: 2,
    ...overrides,
  });
  return db('rooms').where({ id }).first();
}

/** Cookie header value for an authenticated request as `user`. */
function authCookie(user) {
  const token = jwt.sign({ userId: user.id, email: user.email, role: user.role }, config.jwt.secret, {
    expiresIn: '1h',
  });
  return `token=${token}`;
}

module.exports = { db, createUser, createHotel, createRoom, authCookie };

/** Open `quantity` units of a room for each night from today for `days` days. */
async function openInventory(room, { days = 30, quantity = room.total_quantity || 1 } = {}) {
  const rows = [];
  const start = new Date();
  start.setUTCHours(0, 0, 0, 0);
  for (let i = 0; i < days; i++) {
    const d = new Date(start.getTime() + i * 86400000);
    rows.push({ room_id: room.id, date: d.toISOString().slice(0, 10), available_quantity: quantity });
  }
  await db('room_availability').insert(rows);
}

/** YYYY-MM-DD for today + n days (UTC). */
function isoDay(n) {
  const d = new Date();
  d.setUTCHours(0, 0, 0, 0);
  return new Date(d.getTime() + n * 86400000).toISOString().slice(0, 10);
}

module.exports.openInventory = openInventory;
module.exports.isoDay = isoDay;
