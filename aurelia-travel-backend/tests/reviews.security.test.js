/**
 * SEC-11: reviews must come from the guest's own finished stay, for the hotel
 * of that booking; ratings are 1-5; only the hotel's manager may reply.
 */
const request = require('supertest');
const app = require('../app');
const { db, createUser, createHotel, createRoom, authCookie, isoDay } = require('./helpers/factory');

let guest, stranger, manager, otherManager, hotel, otherHotel, room;

async function booking(overrides = {}) {
  const [id] = await db('bookings').insert({
    user_id: guest.id,
    hotel_id: hotel.id,
    room_id: room.id,
    booking_reference: `T-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    check_in: isoDay(-5),
    check_out: isoDay(-2),
    number_of_nights: 3,
    room_price: 300,
    total_price: 300,
    status: 'completed',
    ...overrides,
  });
  return id;
}

const post = (user, body) => request(app).post('/api/reviews').set('Cookie', authCookie(user)).send(body);

beforeAll(async () => {
  guest = await createUser();
  stranger = await createUser();
  manager = await createUser({ role: 'hotel_manager' });
  otherManager = await createUser({ role: 'hotel_manager' });
  hotel = await createHotel(manager.id, { is_active: true });
  otherHotel = await createHotel(otherManager.id, { is_active: true });
  room = await createRoom(hotel.id);
});

afterAll(() => db.destroy());

it('takes hotel_id from the booking, not the body', async () => {
  const bookingId = await booking();
  const res = await post(guest, { booking_id: bookingId, hotel_id: otherHotel.id, rating: 5, comment: 'Lovely' });
  expect(res.status).toBe(201);
  const review = await db('reviews').where({ booking_id: bookingId }).first();
  expect(review.hotel_id).toBe(hotel.id);
  const other = await db('hotels').where({ id: otherHotel.id }).first();
  expect(Number(other.total_reviews || 0)).toBe(0);
});

it('rejects ratings outside 1-5 and non-integers', async () => {
  for (const rating of [0, 6, -1, 4.5, 'abc', 100]) {
    const res = await post(guest, { booking_id: await booking(), rating });
    expect(res.status).toBe(400);
  }
});

it('refuses stays that have not happened or were cancelled', async () => {
  const future = await booking({ status: 'confirmed', check_in: isoDay(5), check_out: isoDay(7) });
  expect((await post(guest, { booking_id: future, rating: 4 })).status).toBe(403);
  const pending = await booking({ status: 'pending' });
  expect((await post(guest, { booking_id: pending, rating: 4 })).status).toBe(403);
  const cancelled = await booking({ status: 'cancelled' });
  expect((await post(guest, { booking_id: cancelled, rating: 4 })).status).toBe(403);
});

it('accepts a confirmed booking whose check-out has passed', async () => {
  const past = await booking({ status: 'confirmed' });
  expect((await post(guest, { booking_id: past, rating: 4 })).status).toBe(201);
});

it("refuses reviewing someone else's booking, and duplicates", async () => {
  const id = await booking();
  expect((await post(stranger, { booking_id: id, rating: 1 })).status).toBe(403);
  expect((await post(guest, { booking_id: id, rating: 3 })).status).toBe(201);
  expect((await post(guest, { booking_id: id, rating: 3 })).status).toBe(409);
});

it('only the hotel manager (or admin) can reply', async () => {
  const id = await booking();
  await post(guest, { booking_id: id, rating: 5 });
  const review = await db('reviews').where({ booking_id: id }).first();

  const hijack = await request(app).put(`/api/reviews/${review.id}/reply`).set('Cookie', authCookie(otherManager)).send({ reply: 'spam' });
  expect(hijack.status).toBe(403);
  expect((await db('reviews').where({ id: review.id }).first()).hotel_response).toBeNull();

  const missing = await request(app).put('/api/reviews/999999/reply').set('Cookie', authCookie(manager)).send({ reply: 'x' });
  expect(missing.status).toBe(404);

  const ok = await request(app).put(`/api/reviews/${review.id}/reply`).set('Cookie', authCookie(manager)).send({ reply: 'Thank you!' });
  expect(ok.status).toBe(200);
  expect((await db('reviews').where({ id: review.id }).first()).hotel_response).toBe('Thank you!');
});
