/**
 * SEC-21: the agent key guard (constant-time compare, fails closed).
 * The key is set before the app (and config) load; each Jest file has its own
 * module registry, so this does not leak into other test files.
 */
const KEY = 'test-agent-key-0123456789abcdef';
const previous = process.env.AGENT_API_KEY;
process.env.AGENT_API_KEY = KEY;

const request = require('supertest');
const app = require('../app');
const { db } = require('./helpers/factory');

afterAll(async () => {
  if (previous === undefined) delete process.env.AGENT_API_KEY;
  else process.env.AGENT_API_KEY = previous;
  await db.destroy();
});

const url = '/api/hotels/availability';

it('rejects a missing, wrong or truncated key', async () => {
  expect((await request(app).get(url)).status).toBe(401);
  expect((await request(app).get(url).set('X-Agent-Key', 'wrong')).status).toBe(401);
  expect((await request(app).get(url).set('Authorization', `Bearer ${KEY.slice(0, -1)}`)).status).toBe(401);
});

it('accepts the right key in either header', async () => {
  expect((await request(app).get(url).set('X-Agent-Key', KEY)).status).not.toBe(401);
  expect((await request(app).get(url).set('Authorization', `Bearer ${KEY}`)).status).not.toBe(401);
});
