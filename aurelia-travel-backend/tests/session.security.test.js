/**
 * SEC-15: sessions must reflect the user's CURRENT state, not a stale token.
 */
require('./helpers/guardTestDb')();

const request = require('supertest');
const bcrypt = require('bcrypt');
const app = require('../app');
const { db, createUser, authCookie } = require('./helpers/factory');

afterAll(() => db.destroy());

describe('SEC-15: stale tokens', () => {
  it('rejects the token of a user who was deactivated after logging in', async () => {
    const user = await createUser();
    const cookie = authCookie(user);
    await db('users').where({ id: user.id }).update({ is_active: false });

    const res = await request(app).get('/api/auth/me').set('Cookie', cookie);
    expect(res.status).toBe(401);
  });

  it('uses the role from the database, not the one inside the token', async () => {
    const admin = await createUser({ role: 'admin' });
    const cookie = authCookie(admin);
    await db('users').where({ id: admin.id }).update({ role: 'user' }); // demoted

    const res = await request(app).get('/api/platform/overview').set('Cookie', cookie);
    expect(res.status).toBe(403);
  });

  it('rejects tokens for users that no longer exist', async () => {
    const res = await request(app)
      .get('/api/auth/me')
      .set('Cookie', authCookie({ id: 99999999, email: 'ghost@example.test', role: 'admin' }));
    expect(res.status).toBe(401);
  });
});

describe('session cookie', () => {
  it('is HttpOnly and SameSite=Lax', async () => {
    const password = 'Str0ng-Pass!';
    const user = await createUser({ password: await bcrypt.hash(password, 4) });
    const res = await request(app).post('/api/auth/login').send({ email: user.email, password });

    expect(res.status).toBe(200);
    const cookie = res.headers['set-cookie'].find((c) => c.startsWith('token='));
    expect(cookie).toMatch(/HttpOnly/i);
    expect(cookie).toMatch(/SameSite=Lax/i);
  });
});

describe('upgrade-to-manager', () => {
  it('upgrades a traveller with a verified email', async () => {
    const user = await createUser({ is_verified: true });
    const res = await request(app).put('/api/users/upgrade-to-manager').set('Cookie', authCookie(user));
    expect(res.status).toBe(200);
    expect((await db('users').where({ id: user.id }).first()).role).toBe('hotel_manager');
  });

  it('refuses an unverified traveller (SEC-14)', async () => {
    const user = await createUser({ is_verified: false });
    const res = await request(app).put('/api/users/upgrade-to-manager').set('Cookie', authCookie(user));
    expect(res.status).toBe(403);
    expect((await db('users').where({ id: user.id }).first()).role).toBe('user');
  });

  it('never downgrades an admin', async () => {
    const admin = await createUser({ role: 'admin' });
    const res = await request(app).put('/api/users/upgrade-to-manager').set('Cookie', authCookie(admin));
    expect(res.status).toBe(200);
    expect((await db('users').where({ id: admin.id }).first()).role).toBe('admin');
  });
});

describe('login edge cases', () => {
  it('returns 401 (not 500) for a Google-only account without a password', async () => {
    const user = await createUser();
    // A Google-created account has no password hash (column nullable since BUG-19).
    await db('users').where({ id: user.id }).update({ password: null });
    const res = await request(app).post('/api/auth/login').send({ email: user.email, password: 'whatever1' });
    expect(res.status).toBe(401);
  });
});
