/**
 * BUG-06 (admins can change role / is_active), password changes need the
 * current password, and admin safety rails (no self-demotion, valid roles).
 */
const bcrypt = require('bcrypt');
const request = require('supertest');
const app = require('../app');
const { db, createUser, authCookie } = require('./helpers/factory');

let admin;
beforeAll(async () => { admin = await createUser({ role: 'admin' }); });
afterAll(() => db.destroy());

const put = (actor, id, body) => request(app).put(`/api/users/${id}`).set('Cookie', authCookie(actor)).send(body);

describe('admin edits (BUG-06)', () => {
  it('an admin can change another user\'s role and active status, and it is audit-logged', async () => {
    const user = await createUser();
    const res = await put(admin, user.id, { role: 'hotel_manager', is_active: false });
    expect(res.status).toBe(200);
    const row = await db('users').where({ id: user.id }).first();
    expect(row.role).toBe('hotel_manager');
    expect(Boolean(row.is_active)).toBe(false);
    const log = await db('activity_logs').where({ admin_id: admin.id }).orderBy('id', 'desc').first();
    expect(log).toBeDefined();
  });

  it('rejects roles that do not exist', async () => {
    const user = await createUser();
    expect((await put(admin, user.id, { role: 'HotelManager' })).status).toBe(400);
    expect((await db('users').where({ id: user.id }).first()).role).toBe('user');
  });

  it('an admin cannot demote or deactivate themselves', async () => {
    expect((await put(admin, admin.id, { role: 'user' })).status).toBe(400);
    expect((await put(admin, admin.id, { is_active: false })).status).toBe(400);
    const row = await db('users').where({ id: admin.id }).first();
    expect(row.role).toBe('admin');
    expect(Boolean(row.is_active)).toBe(true);
  });

  it('non-admins cannot change role or status, even their own', async () => {
    const user = await createUser();
    const res = await put(user, user.id, { role: 'admin', is_active: true, first_name: 'Ana' });
    expect(res.status).toBe(200);
    const row = await db('users').where({ id: user.id }).first();
    expect(row.role).toBe('user');
    expect(row.first_name).toBe('Ana');
  });

  it('the platform endpoint cannot write arbitrary columns', async () => {
    const user = await createUser();
    await request(app).put(`/api/platform/users/${user.id}`).set('Cookie', authCookie(admin)).send({ two_factor_secret: 'EVIL', reset_otp: 'x', first_name: 'Ok' });
    const row = await db('users').where({ id: user.id }).first();
    expect(row.two_factor_secret).toBeNull();
    expect(row.reset_otp).toBeNull();
  });

  it('manage actions: unknown action is 400, never on yourself', async () => {
    const user = await createUser();
    const res = await request(app).post(`/api/platform/users/${user.id}/action`).set('Cookie', authCookie(admin)).send({ action: 'explode' });
    expect(res.status).toBe(400);
    const self = await request(app).post(`/api/platform/users/${admin.id}/action`).set('Cookie', authCookie(admin)).send({ action: 'ban' });
    expect(self.status).toBe(400);
  });
});

describe('password changes', () => {
  it('require the current password and at least 8 characters', async () => {
    const user = await createUser({ password: await bcrypt.hash('Old-Pass-123', 10) });
    expect((await put(user, user.id, { password: 'New-Pass-456' })).status).toBe(400);
    expect((await put(user, user.id, { password: 'New-Pass-456', current_password: 'wrong-one' })).status).toBe(403);
    expect((await put(user, user.id, { password: 'short', current_password: 'Old-Pass-123' })).status).toBe(400);

    const ok = await put(user, user.id, { password: 'New-Pass-456', current_password: 'Old-Pass-123' });
    expect(ok.status).toBe(200);
    const row = await db('users').where({ id: user.id }).first();
    expect(await bcrypt.compare('New-Pass-456', row.password)).toBe(true);
  });

  it('an admin can reset another user\'s password without theirs', async () => {
    const user = await createUser();
    expect((await put(admin, user.id, { password: 'Reset-Pass-789' })).status).toBe(200);
  });

  it('admin-created users need a valid role and a strong password', async () => {
    const post = (body) => request(app).post('/api/users').set('Cookie', authCookie(admin)).send(body);
    const tag = Date.now().toString(36);
    expect((await post({ username: `a_${tag}`, email: `a_${tag}@example.test`, password: 'short', role: 'user' })).status).toBe(400);
    expect((await post({ username: `b_${tag}`, email: `b_${tag}@example.test`, password: 'Str0ng-Pass!', role: 'superuser' })).status).toBe(400);
    expect((await post({ username: `c_${tag}`, email: `c_${tag}@example.test`, password: 'Str0ng-Pass!', role: 'hotel_manager' })).status).toBe(201);
  });
});
