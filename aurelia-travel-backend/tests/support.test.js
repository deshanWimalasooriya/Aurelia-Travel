/**
 * Support tickets: BUG-04 (managers got 403: wrong role name), BUG-18 (link to a
 * missing page) and input/ownership checks on create and resolve.
 */
const request = require('supertest');
const app = require('../app');
const { db, createUser, createHotel, authCookie } = require('./helpers/factory');

let guest, manager, otherManager, hotel;

beforeAll(async () => {
  guest = await createUser();
  manager = await createUser({ role: 'hotel_manager' });
  otherManager = await createUser({ role: 'hotel_manager' });
  hotel = await createHotel(manager.id, { is_active: true });
});

afterAll(() => db.destroy());

const ticket = (extra = {}) => ({ hotel_id: hotel.id, type: 'complaint', subject: 'Noisy room', description: 'AC rattles all night', ...extra });

it('a guest opens a ticket; the hotel manager is notified with a working link', async () => {
  const res = await request(app).post('/api/support').set('Cookie', authCookie(guest)).send(ticket());
  expect(res.status).toBe(201);
  // The notification is sent after the response, so wait for it.
  let note;
  for (let i = 0; i < 20 && !note; i++) {
    note = await db('notifications').where({ user_id: manager.id }).orderBy('id', 'desc').first();
    if (!note) await new Promise((r) => setTimeout(r, 50));
  }
  expect(note).toBeDefined();
  expect(note.link).toBe('/admin');
});

it('rejects bad input with 400 instead of a database error', async () => {
  const cookie = authCookie(guest);
  for (const bad of [{ type: 'rant' }, { subject: '' }, { description: undefined }, { hotel_id: 999999 }]) {
    const res = await request(app).post('/api/support').set('Cookie', cookie).send(ticket(bad));
    expect([400, 404]).toContain(res.status);
  }
});

it('managers can list their tickets (BUG-04) and only see their own hotels', async () => {
  const res = await request(app).get('/api/support/manager/all').set('Cookie', authCookie(manager));
  expect(res.status).toBe(200);
  expect(res.body.data.length).toBeGreaterThan(0);

  const other = await request(app).get('/api/support/manager/all').set('Cookie', authCookie(otherManager));
  expect(other.status).toBe(200);
  expect(other.body.data).toHaveLength(0);
});

it('only the hotel manager can resolve, with a valid status', async () => {
  const created = await request(app).post('/api/support').set('Cookie', authCookie(guest)).send(ticket());
  const id = created.body.data.id;

  expect((await request(app).put(`/api/support/${id}/resolve`).set('Cookie', authCookie(otherManager)).send({ status: 'resolved' })).status).toBe(403);
  expect((await request(app).put(`/api/support/${id}/resolve`).set('Cookie', authCookie(manager)).send({ status: 'deleted' })).status).toBe(400);
  expect((await request(app).put('/api/support/999999/resolve').set('Cookie', authCookie(manager)).send({ status: 'resolved' })).status).toBe(404);

  const ok = await request(app).put(`/api/support/${id}/resolve`).set('Cookie', authCookie(manager)).send({ status: 'resolved', resolution_notes: 'Fixed the AC' });
  expect(ok.status).toBe(200);
  expect((await db('complaints_suggestions').where({ id }).first()).status).toBe('resolved');
});

it('rooms/mine and hotels/amenities are reachable (BUG-03)', async () => {
  const mine = await request(app).get('/api/rooms/mine').set('Cookie', authCookie(manager));
  expect(mine.status).toBe(200);
  expect(Array.isArray(mine.body.data)).toBe(true);
  const amenities = await request(app).get('/api/hotels/amenities');
  expect(amenities.status).toBe(200);
});
