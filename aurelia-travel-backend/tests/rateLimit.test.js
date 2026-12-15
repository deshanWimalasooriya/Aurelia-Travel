/**
 * The suite runs with high limits (see .env.test.example). This file
 * re-creates the app with strict limits to prove the limiters really block.
 */
require('./helpers/guardTestDb')();

const saved = { ...process.env };
process.env.RATE_LIMIT_LOGIN = '3';
process.env.RATE_LIMIT_OTP = '3';

jest.mock('../API/services/emailService', () => ({
  sendVerificationEmail: jest.fn().mockResolvedValue(undefined),
  sendPasswordResetEmail: jest.fn().mockResolvedValue(undefined),
}));

const request = require('supertest');
const app = require('../app');
const db = require('../config/db');

afterAll(async () => {
  process.env = saved;
  await db.destroy();
});

describe('rate limiting', () => {
  it('blocks repeated failed logins (SEC-06)', async () => {
    const statuses = [];
    for (let i = 0; i < 4; i++) {
      const res = await request(app).post('/api/auth/login').send({ email: 'x@example.test', password: 'wrong-pass' });
      statuses.push(res.status);
    }
    expect(statuses.slice(0, 3)).toEqual([401, 401, 401]);
    expect(statuses[3]).toBe(429);
  });

  it('blocks repeated reset-code guesses (SEC-06)', async () => {
    const statuses = [];
    for (let i = 0; i < 4; i++) {
      const res = await request(app).post('/api/auth/verify-reset-code').send({ email: 'x@example.test', code: '123456' });
      statuses.push(res.status);
    }
    expect(statuses[3]).toBe(429);
  });

  it('never rate limits the session check used on every page load', async () => {
    for (let i = 0; i < 10; i++) {
      const res = await request(app).get('/api/auth/me');
      expect(res.status).toBe(401); // not logged in, but never 429
    }
  });
});
