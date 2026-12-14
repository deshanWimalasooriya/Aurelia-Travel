/**
 * Regression tests for runtime crashes found by ESLint no-undef in Phase 0.
 */
require('./helpers/guardTestDb')();

const request = require('supertest');
const app = require('../app');
const { db, createUser, createHotel, authCookie } = require('./helpers/factory');

afterAll(() => db.destroy());

describe('PUT /api/platform/hotels/:id/status (admin)', () => {
  it('updates the status and notifies the hotel manager', async () => {
    const admin = await createUser({ role: 'admin' });
    const manager = await createUser({ role: 'hotel_manager' });
    const hotel = await createHotel(manager.id, { is_active: false });

    const res = await request(app)
      .put(`/api/platform/hotels/${hotel.id}/status`)
      .set('Cookie', authCookie(admin))
      .send({ is_active: true });

    expect(res.status).toBe(200);
    expect((await db('hotels').where({ id: hotel.id }).first()).is_active).toBeTruthy();

    // Notification is sent after the response; give it a moment.
    let note;
    for (let i = 0; i < 20 && !note; i++) {
      note = await db('notifications').where({ user_id: manager.id }).first();
      if (!note) await new Promise((r) => setTimeout(r, 50));
    }
    expect(note).toBeDefined();
    expect(note.title).toMatch(/Live/);
  });

  it('is forbidden for non-admins', async () => {
    const manager = await createUser({ role: 'hotel_manager' });
    const hotel = await createHotel(manager.id);
    const res = await request(app)
      .put(`/api/platform/hotels/${hotel.id}/status`)
      .set('Cookie', authCookie(manager))
      .send({ is_active: true });
    expect(res.status).toBe(403);
  });
});

describe('user management (BUG-06)', () => {
  it('admin can deactivate a user (was a 500 from an undefined variable)', async () => {
    const admin = await createUser({ role: 'admin' });
    const target = await createUser();

    const res = await request(app).delete(`/api/users/${target.id}`).set('Cookie', authCookie(admin));

    expect(res.status).toBe(200);
    expect((await db('users').where({ id: target.id }).first()).is_active).toBeFalsy();
  });

  it('deleting a missing user returns 404', async () => {
    const admin = await createUser({ role: 'admin' });
    const res = await request(app).delete('/api/users/999999').set('Cookie', authCookie(admin));
    expect(res.status).toBe(404);
  });

  it('admin edit of a user is written to the activity log', async () => {
    const admin = await createUser({ role: 'admin' });
    const target = await createUser({ city: 'Kandy' });

    const res = await request(app)
      .put(`/api/users/${target.id}`)
      .set('Cookie', authCookie(admin))
      .send({ city: 'Ella' });

    expect(res.status).toBe(200);
    expect(res.body.data.city).toBe('Ella');
    const log = await db('activity_logs').orderBy('id', 'desc').first();
    expect(log).toBeDefined();
    expect(JSON.stringify(log)).toMatch(/Kandy.*Ella/);
  });

  it('a user cannot edit someone else', async () => {
    const attacker = await createUser();
    const victim = await createUser();
    const res = await request(app)
      .put(`/api/users/${victim.id}`)
      .set('Cookie', authCookie(attacker))
      .send({ city: 'Hacked' });
    expect(res.status).toBe(403);
  });
});
