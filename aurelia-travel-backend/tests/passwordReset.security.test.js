/**
 * SEC-06 / SEC-17: password reset must be expiring, rate-limited,
 * attempt-limited, stored hashed, and must not reveal which emails exist.
 */
require('./helpers/guardTestDb')();

const mockEmailService = {
  sendVerificationEmail: jest.fn().mockResolvedValue(undefined),
  sendPasswordResetEmail: jest.fn().mockResolvedValue(undefined),
};
jest.mock('../API/services/emailService', () => mockEmailService);

const request = require('supertest');
const bcrypt = require('bcrypt');
const app = require('../app');
const { db, createUser } = require('./helpers/factory');

afterAll(() => db.destroy());
beforeEach(() => mockEmailService.sendPasswordResetEmail.mockClear());

/** Request a reset and return the code that was "emailed". */
async function requestCode(email) {
  const before = mockEmailService.sendPasswordResetEmail.mock.calls.length;
  const res = await request(app).post('/api/auth/forgot-password').send({ email });
  expect(res.status).toBe(200);
  // The email is sent after the response (so timing doesn't reveal accounts); wait for it.
  for (let i = 0; i < 40 && mockEmailService.sendPasswordResetEmail.mock.calls.length === before; i++) {
    await new Promise((r) => setTimeout(r, 25));
  }
  const call = mockEmailService.sendPasswordResetEmail.mock.calls.at(-1);
  return call && call[1];
}

describe('forgot-password', () => {
  it('gives the same answer for unknown emails (no account enumeration)', async () => {
    const user = await createUser();
    const known = await request(app).post('/api/auth/forgot-password').send({ email: user.email });
    const unknown = await request(app).post('/api/auth/forgot-password').send({ email: 'nobody@example.test' });

    expect(unknown.status).toBe(known.status);
    expect(unknown.body).toEqual(known.body);
  });

  it('stores only a hash of the code, never the code itself', async () => {
    const user = await createUser();
    const code = await requestCode(user.email);
    const row = await db('users').where({ id: user.id }).first();

    expect(code).toMatch(/^\d{6}$/);
    expect(row.reset_otp).toBeTruthy();
    expect(row.reset_otp).not.toContain(code);
  });
});

describe('reset-password', () => {
  it('rejects an expired code', async () => {
    const user = await createUser();
    const code = await requestCode(user.email);
    await db('users').where({ id: user.id }).update({ reset_otp_expiry: new Date(Date.now() - 60_000) });

    const res = await request(app)
      .post('/api/auth/reset-password')
      .send({ email: user.email, code, newPassword: 'N3w-Password!' });
    expect(res.status).toBe(400);
  });

  it('locks the code after 5 wrong attempts (no brute force)', async () => {
    const user = await createUser();
    const code = await requestCode(user.email);
    const wrong = code === '000000' ? '111111' : '000000';

    for (let i = 0; i < 5; i++) {
      await request(app).post('/api/auth/verify-reset-code').send({ email: user.email, code: wrong });
    }
    const res = await request(app)
      .post('/api/auth/reset-password')
      .send({ email: user.email, code, newPassword: 'N3w-Password!' });
    expect(res.status).toBe(400); // even the right code no longer works
  });

  it('works with a valid code, then the code cannot be reused', async () => {
    const user = await createUser();
    const code = await requestCode(user.email);

    const verify = await request(app).post('/api/auth/verify-reset-code').send({ email: user.email, code });
    expect(verify.status).toBe(200);

    const reset = await request(app)
      .post('/api/auth/reset-password')
      .send({ email: user.email, code, newPassword: 'N3w-Password!' });
    expect(reset.status).toBe(200);
    const row = await db('users').where({ id: user.id }).first();
    expect(await bcrypt.compare('N3w-Password!', row.password)).toBe(true);

    const reuse = await request(app)
      .post('/api/auth/reset-password')
      .send({ email: user.email, code, newPassword: 'An0ther-Pass!' });
    expect(reuse.status).toBe(400);
  });

  it('enforces the password policy', async () => {
    const user = await createUser();
    const code = await requestCode(user.email);
    const res = await request(app)
      .post('/api/auth/reset-password')
      .send({ email: user.email, code, newPassword: 'short' });
    expect(res.status).toBe(400);
  });
});
