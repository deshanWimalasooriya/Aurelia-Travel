/**
 * SEC-02 / BUG-05: user profile reads must be scoped and never expose secrets.
 */
require('./helpers/guardTestDb')();

const request = require('supertest');
const app = require('../app');
const { db, createUser, authCookie } = require('./helpers/factory');
const { SENSITIVE_USER_FIELD } = require('../API/utils/serializers');

afterAll(() => db.destroy());

const expectNoSecrets = (obj) => {
  for (const key of Object.keys(obj)) expect(key).not.toMatch(SENSITIVE_USER_FIELD);
};

describe('GET /api/users/:id (SEC-02)', () => {
  it('does not let a user read another user (account takeover via reset_otp)', async () => {
    const attacker = await createUser();
    const victim = await createUser({ reset_otp: '123456', two_factor_secret: 'JBSWY3DPEHPK3PXP' });

    const res = await request(app).get(`/api/users/${victim.id}`).set('Cookie', authCookie(attacker));

    expect(res.status).toBe(403);
    expect(JSON.stringify(res.body)).not.toMatch(/123456|JBSWY3DPEHPK3PXP/);
  });

  it('lets a user read their own profile without secrets', async () => {
    const me = await createUser({ reset_otp: '654321', verification_token: 'abc', two_factor_secret: 'S3CR3T' });
    const res = await request(app).get(`/api/users/${me.id}`).set('Cookie', authCookie(me));

    expect(res.status).toBe(200);
    expect(res.body.data.id).toBe(me.id);
    expectNoSecrets(res.body.data);
  });

  it('lets an admin read any user without secrets', async () => {
    const admin = await createUser({ role: 'admin' });
    const other = await createUser({ reset_otp: '111111' });
    const res = await request(app).get(`/api/users/${other.id}`).set('Cookie', authCookie(admin));

    expect(res.status).toBe(200);
    expectNoSecrets(res.body.data);
  });
});

describe('GET /api/users/me (BUG-05)', () => {
  it('returns the current user without secrets', async () => {
    const me = await createUser({ reset_otp: '222222' });
    const res = await request(app).get('/api/users/me').set('Cookie', authCookie(me));

    expect(res.status).toBe(200);
    expect(res.body.data.email).toBe(me.email);
    expectNoSecrets(res.body.data);
  });
});

describe('PUT /api/users/:id response (SEC-02)', () => {
  it('does not echo secrets back after an update', async () => {
    const me = await createUser({ reset_otp: '333333', two_factor_secret: 'XYZ' });
    const res = await request(app).put(`/api/users/${me.id}`).set('Cookie', authCookie(me)).send({ city: 'Galle' });

    expect(res.status).toBe(200);
    expectNoSecrets(res.body.data);
  });
});

describe('GET /api/auth/me', () => {
  it('does not expose secrets', async () => {
    const me = await createUser({ two_factor_secret: 'ABC', reset_otp: '444444' });
    const res = await request(app).get('/api/auth/me').set('Cookie', authCookie(me));

    expect(res.status).toBe(200);
    expectNoSecrets(res.body.data);
  });
});
