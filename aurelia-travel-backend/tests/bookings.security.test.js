/**
 * Bookings: SEC-03 (client-trusted status/payment), SEC-09 (guest confirm by
 * any caller), BUG-02 (guest routes unreachable).
 */
const request = require('supertest');
const app = require('../app');
const { db, createUser, createHotel, createRoom, authCookie, openInventory, isoDay } = require('./helpers/factory');

let traveller, otherTraveller, manager, room;

const payload = (extra = {}) => ({
  room_id: room.id,
  check_in: isoDay(2),
  check_out: isoDay(4),
  adults: 2,
  children: 0,
  room_count: 1,
  payment_provider: 'arrival',
  payment_token: 'tok_cash_on_arrival',
  guest_first_name: 'Ana',
  guest_last_name: 'Perera',
  guest_email: 'ana@example.test',
  guest_country: 'Sri Lanka',
  guest_phone: '0771234567',
  ...extra,
});

const guestCookieFrom = (res) =>
  (res.headers['set-cookie'] || []).find((c) => c.startsWith('guest_booking_'))?.split(';')[0];

beforeAll(async () => {
  traveller = await createUser();
  otherTraveller = await createUser();
  manager = await createUser({ role: 'hotel_manager' });
  const hotel = await createHotel(manager.id, { is_active: true });
  room = await createRoom(hotel.id, { base_price_per_night: 120, total_quantity: 5 });
  await openInventory(room, { quantity: 5 });
});

afterAll(() => db.destroy());

describe('creating a booking (SEC-03)', () => {
  it('ignores client status, payment and price: always pending/unpaid, priced on the server', async () => {
    const res = await request(app)
      .post('/api/bookings')
      .set('Cookie', authCookie(traveller))
      .send(payload({ status: 'confirmed', payment_status: 'paid', total_price: 1, payment_provider: 'card', payment_token: 'tok_fake' }));
    expect(res.status).toBe(201);

    const row = await db('bookings').where({ id: res.body.bookingId }).first();
    expect(row.status).toBe('pending');
    expect(row.payment_status).toBe('pending');
    expect(Number(row.total_price)).toBe(240); // 2 nights x 120
    expect(row.user_id).toBe(traveller.id);

    const txs = await db('payment_transactions').where({ booking_id: row.id });
    expect(txs).toHaveLength(0); // nothing was charged, so nothing "succeeded"
  });

  it('rejects malformed input with 400', async () => {
    const cookie = authCookie(traveller);
    for (const bad of [{ check_in: 'not-a-date' }, { room_count: 0 }, { room_count: 99 }, { adults: 0 }, { check_out: isoDay(2) }]) {
      const res = await request(app).post('/api/bookings').set('Cookie', cookie).send(payload(bad));
      expect(res.status).toBe(400);
    }
  });

  it('answers 409 (not 500) when the room is sold out', async () => {
    const res = await request(app)
      .post('/api/bookings')
      .set('Cookie', authCookie(traveller))
      .send(payload({ check_in: isoDay(40), check_out: isoDay(41) })); // beyond opened inventory
    expect(res.status).toBe(409);
  });
});

describe('confirming a logged-in booking', () => {
  it('moves the owner\'s pending booking to confirmed, never "completed", and only once', async () => {
    const created = await request(app).post('/api/bookings').set('Cookie', authCookie(traveller)).send(payload());
    const id = created.body.bookingId;

    const other = await request(app).put(`/api/bookings/${id}/confirm`).set('Cookie', authCookie(otherTraveller));
    expect(other.status).toBe(403);

    const ok = await request(app).put(`/api/bookings/${id}/confirm`).set('Cookie', authCookie(traveller));
    expect(ok.status).toBe(200);
    expect((await db('bookings').where({ id }).first()).status).toBe('confirmed');

    const again = await request(app).put(`/api/bookings/${id}/confirm`).set('Cookie', authCookie(traveller));
    expect(again.status).toBe(409);
  });
});

describe('guest bookings (BUG-02, SEC-09)', () => {
  it('lets a guest create a booking without logging in', async () => {
    const res = await request(app).post('/api/bookings/guest').send(payload());
    expect(res.status).toBe(201);
    const row = await db('bookings').where({ id: res.body.bookingId }).first();
    expect(row.user_id).toBeNull();
    expect(row.status).toBe('pending');
  });

  it('requires guest contact details', async () => {
    const res = await request(app).post('/api/bookings/guest').send(payload({ guest_email: 'nope' }));
    expect(res.status).toBe(400);
  });

  it('only the creating browser can confirm, once', async () => {
    const created = await request(app).post('/api/bookings/guest').send(payload());
    const id = created.body.bookingId;
    const cookie = guestCookieFrom(created);
    expect(cookie).toBeDefined();
    expect(cookie).toContain(`guest_booking_${id}=`);
    expect(created.headers['set-cookie'].join(';')).toMatch(/HttpOnly/i);

    const anonymous = await request(app).put(`/api/bookings/guest/${id}/confirm`);
    expect(anonymous.status).toBe(403);

    const forged = await request(app).put(`/api/bookings/guest/${id}/confirm`).set('Cookie', `guest_booking_${id}=forged`);
    expect(forged.status).toBe(403);

    const ok = await request(app).put(`/api/bookings/guest/${id}/confirm`).set('Cookie', cookie);
    expect(ok.status).toBe(200);
    expect((await db('bookings').where({ id }).first()).status).toBe('confirmed');

    const replay = await request(app).put(`/api/bookings/guest/${id}/confirm`).set('Cookie', cookie);
    expect(replay.status).toBe(403);
  });

  it('cannot confirm a logged-in user\'s booking through the guest route', async () => {
    const created = await request(app).post('/api/bookings').set('Cookie', authCookie(traveller)).send(payload());
    const res = await request(app).put(`/api/bookings/guest/${created.body.bookingId}/confirm`);
    expect(res.status).toBe(403);
    expect((await db('bookings').where({ id: created.body.bookingId }).first()).status).toBe('pending');
  });

  it('still protects the rest of the bookings API', async () => {
    expect((await request(app).get('/api/bookings/my-bookings')).status).toBe(401);
    expect((await request(app).get('/api/bookings')).status).toBe(401);
  });
});

describe('manager status changes', () => {
  it('allows only known statuses and valid transitions', async () => {
    const created = await request(app)
      .post('/api/bookings')
      .set('Cookie', authCookie(traveller))
      .send(payload({ check_in: isoDay(10), check_out: isoDay(11) }));
    expect(created.status).toBe(201);
    const id = created.body.bookingId;
    const cookie = authCookie(manager);

    expect((await request(app).put(`/api/bookings/${id}/status`).set('Cookie', cookie).send({ status: 'refunded' })).status).toBe(400);
    expect((await request(app).put(`/api/bookings/${id}/status`).set('Cookie', cookie).send({ status: 'completed' })).status).toBe(409);
    expect((await request(app).put(`/api/bookings/${id}/status`).set('Cookie', cookie).send({ status: 'confirmed' })).status).toBe(200);

    const stranger = await createUser({ role: 'hotel_manager' });
    const res = await request(app).put(`/api/bookings/${id}/status`).set('Cookie', authCookie(stranger)).send({ status: 'cancelled' });
    expect(res.status).toBe(403);
  });
});
