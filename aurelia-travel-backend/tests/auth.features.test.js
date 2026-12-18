/**
 * BUG-12 (duplicate registration notifications), BUG-13 (Google username
 * collisions), BUG-16 (hardcoded localhost in verify links and redirects).
 */
jest.mock('../API/services/emailService', () => ({
  sendVerificationEmail: jest.fn().mockResolvedValue({}),
  sendPasswordResetEmail: jest.fn().mockResolvedValue({}),
  buildVerifyUrl: jest.requireActual('../API/services/emailService').buildVerifyUrl,
}));

const request = require('supertest');
const { OAuth2Client } = require('google-auth-library');
const app = require('../app');
const config = require('../config/env');
const { buildVerifyUrl } = require('../API/services/emailService');
const { db, createUser } = require('./helpers/factory');

afterEach(() => jest.restoreAllMocks());
afterAll(() => db.destroy());

const waitFor = async (fn) => {
  for (let i = 0; i < 30; i++) {
    const v = await fn();
    if (v) return v;
    await new Promise((r) => setTimeout(r, 50));
  }
  return fn();
};

it('registration sends exactly one welcome notification (BUG-12)', async () => {
  await createUser({ role: 'admin' });
  const tag = Date.now().toString(36);
  const res = await request(app).post('/api/auth/register').send({ username: `reg_${tag}`, email: `reg_${tag}@example.test`, password: 'Str0ng-Pass!' });
  expect(res.status).toBe(201);
  await waitFor(async () => (await db('notifications').where({ user_id: res.body.user.id })).length > 0);
  await new Promise((r) => setTimeout(r, 200)); // give a duplicate time to appear
  expect(await db('notifications').where({ user_id: res.body.user.id })).toHaveLength(1);
});

describe('Google sign-in (BUG-13)', () => {
  const googleAs = (email, given) =>
    jest.spyOn(OAuth2Client.prototype, 'verifyIdToken').mockResolvedValue({
      getPayload: () => ({ email, given_name: given, family_name: 'Perera', picture: null, sub: email }),
    });

  it('two people with the same first name can both sign up', async () => {
    const tag = Date.now().toString(36);
    googleAs(`kamal1_${tag}@example.test`, 'Kamal');
    const a = await request(app).post('/api/auth/google').send({ token: 't' });
    jest.restoreAllMocks();
    googleAs(`kamal2_${tag}@example.test`, 'Kamal');
    const b = await request(app).post('/api/auth/google').send({ token: 't' });
    expect(a.status).toBe(200);
    expect(b.status).toBe(200);
    expect(a.body.user.username).not.toBe(b.body.user.username);
    expect(b.body.user.username).toMatch(/^kamal/);
  });

  it('refuses a deactivated account', async () => {
    const user = await createUser({ is_active: false });
    googleAs(user.email, 'Gone');
    expect((await request(app).post('/api/auth/google').send({ token: 't' })).status).toBe(403);
  });
});

describe('email verification URLs (BUG-16)', () => {
  it('the emailed link uses API_PUBLIC_URL', () => {
    expect(buildVerifyUrl('abc')).toBe(`${config.apiPublicUrl.replace(/\/+$/, '')}/api/auth/verify-email/abc`);
  });

  it('verifying redirects to FRONTEND_URL', async () => {
    const token = 'a'.repeat(64);
    const user = await createUser({ verification_token: token, is_verified: false });
    const ok = await request(app).get(`/api/auth/verify-email/${token}`);
    expect(ok.status).toBe(302);
    expect(ok.headers.location).toBe(`${config.frontendUrl}/profile?verified=1`);
    expect((await db('users').where({ id: user.id }).first()).is_verified).toBeTruthy();

    const bad = await request(app).get('/api/auth/verify-email/nope');
    expect(bad.headers.location).toBe(`${config.frontendUrl}/profile?error=invalid_token`);
  });
});
