/**
 * Phase 0 smoke tests: prove the app boots, talks to the DB, and the core
 * auth flow works end to end. Security regression tests are added per finding
 * in Phase 1 (see docs/DEVELOPMENT_PLAN.md).
 */
require('./helpers/guardTestDb')();

// Never send real email from tests.
jest.mock('../API/services/emailService', () => ({
  sendVerificationEmail: jest.fn().mockResolvedValue(undefined),
  sendPasswordResetEmail: jest.fn().mockResolvedValue(undefined),
}));

const request = require('supertest');
const app = require('../app');
const db = require('../config/db');

afterAll(() => db.destroy());

describe('health', () => {
  it('reports the database as up', async () => {
    const res = await request(app).get('/health');
    expect(res.status).toBe(200);
    expect(res.body).toEqual({ status: 'ok', db: 'up' });
  });
});

describe('unknown routes', () => {
  it('return a JSON 404 without internals', async () => {
    const res = await request(app).get('/api/does-not-exist');
    expect(res.status).toBe(404);
    expect(res.body).toEqual({ success: false, message: 'Not found' });
  });
});

describe('public hotel list', () => {
  it('returns an array', async () => {
    const res = await request(app).get('/api/hotels');
    expect(res.status).toBe(200);
    expect(res.body.success).toBe(true);
    expect(Array.isArray(res.body.data)).toBe(true);
  });
});

describe('auth flow: register -> login -> me -> logout', () => {
  const agent = request.agent(app); // keeps the httpOnly cookie between calls
  const user = { username: 'smoke_user', email: 'smoke@example.test', password: 'Sm0ke-Test-Pass!' };

  it('registers a new user', async () => {
    const res = await agent.post('/api/auth/register').send(user);
    expect(res.status).toBe(201);
    expect(res.body.user.email).toBe(user.email);
    expect(res.body.user).not.toHaveProperty('password');
  });

  it('rejects a wrong password', async () => {
    const res = await agent.post('/api/auth/login').send({ email: user.email, password: 'wrong' });
    expect(res.status).toBe(401);
  });

  it('logs in and sets an httpOnly cookie', async () => {
    const res = await agent.post('/api/auth/login').send({ email: user.email, password: user.password });
    expect(res.status).toBe(200);
    const cookie = (res.headers['set-cookie'] || []).join(';');
    expect(cookie).toMatch(/token=/);
    expect(cookie).toMatch(/HttpOnly/i);
  });

  it('returns the current user without secrets', async () => {
    const res = await agent.get('/api/auth/me');
    expect(res.status).toBe(200);
    expect(res.body.data.email).toBe(user.email);
    expect(res.body.data).not.toHaveProperty('password');
  });

  it('rejects requests without a session', async () => {
    const res = await request(app).get('/api/auth/me');
    expect(res.status).toBe(401);
  });

  it('rejects a token signed with the old insecure fallback secret (SEC-08)', async () => {
    const forged = require('jsonwebtoken').sign({ userId: 1, role: 'admin' }, 'secret');
    const res = await request(app).get('/api/auth/me').set('Cookie', `token=${forged}`);
    expect(res.status).toBe(401);
  });
});
