/**
 * Security regression tests for authentication (Phase 1).
 * Each test reproduces an attack from docs/AUDIT_FINDINGS.md.
 */
require('./helpers/guardTestDb')();

jest.mock('../API/services/emailService', () => ({
  sendVerificationEmail: jest.fn().mockResolvedValue(undefined),
  sendPasswordResetEmail: jest.fn().mockResolvedValue(undefined),
}));

const request = require('supertest');
const app = require('../app');
const { db } = require('./helpers/factory');

afterAll(() => db.destroy());

let n = 0;
const newUser = (extra = {}) => {
  n += 1;
  return { username: `sec_${Date.now()}_${n}`, email: `sec_${Date.now()}_${n}@example.test`, password: 'Str0ng-Pass!', ...extra };
};

describe('SEC-01: register must not accept a client-chosen role', () => {
  it.each(['admin', 'hotel_manager'])('ignores role=%s and creates a normal user', async (role) => {
    const body = newUser({ role });
    const res = await request(app).post('/api/auth/register').send(body);

    expect(res.status).toBe(201);
    expect(res.body.user.role).toBe('user');
    const row = await db('users').where({ email: body.email }).first();
    expect(row.role).toBe('user');
  });
});
