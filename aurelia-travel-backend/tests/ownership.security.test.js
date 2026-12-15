/**
 * Managers may only touch their own properties (SEC-04, SEC-10, SEC-12).
 */
require('./helpers/guardTestDb')();

const request = require('supertest');
const app = require('../app');
const { db, createUser, createHotel, createRoom, authCookie } = require('./helpers/factory');

afterAll(() => db.destroy());

let owner, intruder, admin, hotel, otherHotel, room;
beforeAll(async () => {
  owner = await createUser({ role: 'hotel_manager' });
  intruder = await createUser({ role: 'hotel_manager' });
  admin = await createUser({ role: 'admin' });
  hotel = await createHotel(owner.id, { is_active: false, is_featured: false });
  otherHotel = await createHotel(intruder.id);
  room = await createRoom(hotel.id);
});

describe('SEC-04: PUT /api/hotels/:id', () => {
  it("rejects a manager editing someone else's hotel", async () => {
    const res = await request(app).put(`/api/hotels/${hotel.id}`).set('Cookie', authCookie(intruder)).send({ name: 'Hijacked' });
    expect(res.status).toBe(403);
    expect((await db('hotels').where({ id: hotel.id }).first()).name).not.toBe('Hijacked');
  });

  it('lets the owner edit details', async () => {
    const res = await request(app).put(`/api/hotels/${hotel.id}`).set('Cookie', authCookie(owner)).send({ name: 'Sea View Galle' });
    expect(res.status).toBe(200);
    expect((await db('hotels').where({ id: hotel.id }).first()).name).toBe('Sea View Galle');
  });

  it('does not let the owner self-approve or self-feature', async () => {
    await request(app).put(`/api/hotels/${hotel.id}`).set('Cookie', authCookie(owner)).send({ is_active: true, is_featured: true });
    const row = await db('hotels').where({ id: hotel.id }).first();
    expect(row.is_active).toBeFalsy();
    expect(row.is_featured).toBeFalsy();
  });

  it('lets an admin feature a hotel', async () => {
    const res = await request(app).put(`/api/hotels/${hotel.id}`).set('Cookie', authCookie(admin)).send({ is_featured: true });
    expect(res.status).toBe(200);
    expect((await db('hotels').where({ id: hotel.id }).first()).is_featured).toBeTruthy();
  });

  it('returns 404 for a missing hotel', async () => {
    const res = await request(app).put('/api/hotels/99999999').set('Cookie', authCookie(owner)).send({ name: 'x' });
    expect(res.status).toBe(404);
  });
});

describe('SEC-10: PUT /api/rooms/:id', () => {
  it("does not let the owner move a room into another manager's hotel", async () => {
    const res = await request(app).put(`/api/rooms/${room.id}`).set('Cookie', authCookie(owner)).send({ hotel_id: otherHotel.id, title: 'Stolen' });
    expect(res.status).toBe(403);
    const row = await db('rooms').where({ id: room.id }).first();
    expect(row.hotel_id).toBe(hotel.id);
    expect(row.title).not.toBe('Stolen');
  });

  it('lets the owner move a room between their own hotels and edit allowed fields', async () => {
    const second = await createHotel(owner.id);
    const res = await request(app)
      .put(`/api/rooms/${room.id}`)
      .set('Cookie', authCookie(owner))
      .send({ hotel_id: second.id, title: 'Deluxe', room_amenities: ['wifi', 'tv'] });
    expect(res.status).toBe(200);
    const row = await db('rooms').where({ id: room.id }).first();
    expect(row.hotel_id).toBe(second.id);
    expect(row.title).toBe('Deluxe');
    await db('rooms').where({ id: room.id }).update({ hotel_id: hotel.id }); // restore for later tests
  });

  it('ignores unknown columns instead of writing them', async () => {
    const res = await request(app).put(`/api/rooms/${room.id}`).set('Cookie', authCookie(owner)).send({ id: 1, not_a_column: 'x' });
    expect(res.status).toBe(400);
  });

  it("rejects another manager's edit", async () => {
    const res = await request(app).put(`/api/rooms/${room.id}`).set('Cookie', authCookie(intruder)).send({ title: 'Mine now' });
    expect(res.status).toBe(403);
  });
});

describe('SEC-12: GET /api/bookings/hotel/:hotelId', () => {
  it("rejects a manager reading another hotel's bookings", async () => {
    const res = await request(app).get(`/api/bookings/hotel/${hotel.id}`).set('Cookie', authCookie(intruder));
    expect(res.status).toBe(403);
  });

  it('lets the owner read their bookings', async () => {
    const res = await request(app).get(`/api/bookings/hotel/${hotel.id}`).set('Cookie', authCookie(owner));
    expect(res.status).toBe(200);
  });
});
