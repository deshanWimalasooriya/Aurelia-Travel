/**
 * SEC-07: the 2FA step must require proof that the password step succeeded.
 */
require('./helpers/guardTestDb')();

const request = require('supertest');
const bcrypt = require('bcrypt');
const speakeasy = require('speakeasy');
const app = require('../app');
const { db, createUser } = require('./helpers/factory');

afterAll(() => db.destroy());

const PASSWORD = 'Str0ng-Pass!';

async function createTwoFactorUser() {
  const secret = speakeasy.generateSecret().base32;
  const user = await createUser({
    password: await bcrypt.hash(PASSWORD, 4),
    is_two_factor_enabled: true,
    two_factor_secret: secret,
  });
  const code = () => speakeasy.totp({ secret, encoding: 'base32' });
  return { user, code };
}

const sessionCookie = (res) => (res.headers['set-cookie'] || []).find((c) => c.startsWith('token='));

describe('SEC-07: 2FA login', () => {
  it('rejects email + TOTP without the password step', async () => {
    const { user, code } = await createTwoFactorUser();
    const res = await request(app).post('/api/auth/verify-2fa-login').send({ email: user.email, token: code() });

    expect(res.status).toBe(401);
    expect(sessionCookie(res)).toBeUndefined();
  });

  it('password step does not create a session by itself', async () => {
    const { user } = await createTwoFactorUser();
    const res = await request(app).post('/api/auth/login').send({ email: user.email, password: PASSWORD });

    expect(res.status).toBe(200);
    expect(res.body.requires2FA).toBe(true);
    expect(sessionCookie(res)).toBeUndefined();
  });

  it('password + valid TOTP creates a session', async () => {
    const { user, code } = await createTwoFactorUser();
    const agent = request.agent(app);
    await agent.post('/api/auth/login').send({ email: user.email, password: PASSWORD });

    const res = await agent.post('/api/auth/verify-2fa-login').send({ email: user.email, token: code() });
    expect(res.status).toBe(200);
    expect(sessionCookie(res)).toBeDefined();

    const me = await agent.get('/api/auth/me');
    expect(me.status).toBe(200);
  });

  it('password + wrong TOTP is rejected', async () => {
    const { user } = await createTwoFactorUser();
    const agent = request.agent(app);
    await agent.post('/api/auth/login').send({ email: user.email, password: PASSWORD });

    const res = await agent.post('/api/auth/verify-2fa-login').send({ email: user.email, token: '000000' });
    expect(res.status).toBe(401);
  });

  it("a pre-auth cookie cannot be used to log in as another 2FA user", async () => {
    const a = await createTwoFactorUser();
    const b = await createTwoFactorUser();
    const agent = request.agent(app);
    await agent.post('/api/auth/login').send({ email: a.user.email, password: PASSWORD });

    const res = await agent.post('/api/auth/verify-2fa-login').send({ email: b.user.email, token: b.code() });
    expect(res.status).toBe(401);
  });
});
