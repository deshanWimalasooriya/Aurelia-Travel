/**
 * BUG-21: traveller dashboard. Plan 2.1 / BUG-01: live chat end to end
 * (REST message -> stored -> pushed over the socket to the right user).
 */
const http = require('http');
const request = require('supertest');
const { io: connect } = require('socket.io-client');
const app = require('../app');
const socketServer = require('../API/socket');
const { db, createUser, createHotel, createRoom, authCookie, isoDay } = require('./helpers/factory');

let traveller, admin, server, url;
const sockets = [];

const connectAs = (user) =>
  new Promise((resolve, reject) => {
    const s = connect(url, { transports: ['websocket'], reconnection: false, extraHeaders: { Cookie: authCookie(user) } });
    sockets.push(s);
    s.once('connect', () => resolve(s));
    s.once('connect_error', reject);
  });

const next = (s, event, ms = 1000) =>
  new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    s.once(event, (d) => { clearTimeout(t); resolve(d); });
  });

beforeAll(async () => {
  traveller = await createUser();
  admin = await createUser({ role: 'admin' });
  server = http.createServer(app);
  socketServer.init(server);
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  url = `http://127.0.0.1:${server.address().port}`;
});

afterAll(async () => {
  sockets.forEach((s) => s.disconnect());
  await socketServer.close();
  await new Promise((r) => server.close(r));
  await db.destroy();
});

describe('traveller dashboard (BUG-21)', () => {
  it('returns stats from the traveller\'s own bookings', async () => {
    const manager = await createUser({ role: 'hotel_manager' });
    const hotel = await createHotel(manager.id, { is_active: true });
    const room = await createRoom(hotel.id);
    const base = { user_id: traveller.id, hotel_id: hotel.id, room_id: room.id, number_of_nights: 2, room_price: 200, total_price: 200 };
    await db('bookings').insert([
      { ...base, booking_reference: 'D-1', check_in: isoDay(-10), check_out: isoDay(-8), status: 'completed' },
      { ...base, booking_reference: 'D-2', check_in: isoDay(10), check_out: isoDay(12), status: 'confirmed' },
      { ...base, booking_reference: 'D-3', check_in: isoDay(20), check_out: isoDay(22), status: 'cancelled' },
    ]);

    const res = await request(app).get('/api/users/dashboard').set('Cookie', authCookie(traveller));
    expect(res.status).toBe(200);
    expect(res.body.stats).toEqual({ totalTrips: 3, upcomingTrips: 1, completedTrips: 1, totalSpent: 400 });
    expect(JSON.stringify(res.body)).not.toMatch(/guest_token_hash/);
  });
});

describe('live chat', () => {
  it('a traveller message reaches admins live; the reply reaches only that traveller', async () => {
    const adminSocket = await connectAs(admin);
    const travellerSocket = await connectAs(traveller);
    const bystander = await connectAs(await createUser());

    const toAdmin = next(adminSocket, 'chat_message');
    const sent = await request(app).post('/api/chat').set('Cookie', authCookie(traveller)).send({ message: 'Is breakfast included?' });
    expect(sent.status).toBe(200);
    expect((await toAdmin).message).toBe('Is breakfast included?');

    const toTraveller = next(travellerSocket, 'chat_message');
    const leak = next(bystander, 'chat_message', 300);
    const reply = await request(app).post('/api/chat').set('Cookie', authCookie(admin)).send({ message: 'Yes it is', receiverId: traveller.id });
    expect(reply.status).toBe(200);
    expect((await toTraveller).message).toBe('Yes it is');
    expect(await leak).toBeNull();
  });

  it('rejects empty or oversized messages and replies to unknown users', async () => {
    const cookie = authCookie(traveller);
    expect((await request(app).post('/api/chat').set('Cookie', cookie).send({ message: '   ' })).status).toBe(400);
    expect((await request(app).post('/api/chat').set('Cookie', cookie).send({ message: 'x'.repeat(2001) })).status).toBe(400);
    const res = await request(app).post('/api/chat').set('Cookie', authCookie(admin)).send({ message: 'hi', receiverId: 999999 });
    expect(res.status).toBe(404);
  });
});
