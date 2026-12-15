/**
 * SEC-05: sockets require a session and clients cannot pick rooms or push
 * events to other users. BUG-01: emitToUser/notifyUser exist and deliver.
 */
const http = require('http');
const { io: connect } = require('socket.io-client');
const app = require('../app');
const socketServer = require('../API/socket');
const { db, createUser, authCookie } = require('./helpers/factory');

let server, url, alice, bob;
const open = [];

const client = (cookie) => {
  const s = connect(url, {
    transports: ['websocket'],
    reconnection: false,
    extraHeaders: cookie ? { Cookie: cookie } : {},
  });
  open.push(s);
  return s;
};

const outcome = (s) =>
  new Promise((resolve) => {
    s.once('connect', () => resolve('connected'));
    s.once('connect_error', (err) => resolve(`error:${err.message}`));
  });

const received = (s, event, ms = 300) =>
  new Promise((resolve) => {
    const t = setTimeout(() => resolve(null), ms);
    s.once(event, (data) => { clearTimeout(t); resolve(data); });
  });

beforeAll(async () => {
  alice = await createUser();
  bob = await createUser();
  server = http.createServer(app);
  socketServer.init(server);
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  url = `http://127.0.0.1:${server.address().port}`;
});

afterEach(() => { while (open.length) open.pop().disconnect(); });

afterAll(async () => {
  await socketServer.close();
  await new Promise((r) => server.close(r));
  await db.destroy();
});

it('rejects a connection without a session', async () => {
  expect(await outcome(client())).toBe('error:unauthorized');
});

it('rejects a forged or deactivated session', async () => {
  expect(await outcome(client('token=not-a-jwt'))).toBe('error:unauthorized');
  const gone = await createUser({ is_active: false });
  expect(await outcome(client(authCookie(gone)))).toBe('error:unauthorized');
});

it('delivers notifyUser only to that user', async () => {
  const a = client(authCookie(alice));
  const b = client(authCookie(bob));
  expect(await outcome(a)).toBe('connected');
  expect(await outcome(b)).toBe('connected');

  const toAlice = received(a, 'notification');
  const toBob = received(b, 'notification');
  expect(socketServer.notifyUser(alice.id, { title: 'hi' })).toBe(true);

  expect(await toAlice).toEqual({ title: 'hi' });
  expect(await toBob).toBeNull();
});

it('ignores client attempts to join rooms or relay events', async () => {
  const attacker = client(authCookie(bob));
  const victim = client(authCookie(alice));
  expect(await outcome(attacker)).toBe('connected');
  expect(await outcome(victim)).toBe('connected');

  const leak = received(attacker, 'notification');
  const spoof = received(victim, 'receive_message');
  attacker.emit('register_user', alice.id);
  attacker.emit('send_message', { receiverId: alice.id, message: 'spoof' });
  attacker.emit('send_notification', { userId: alice.id, title: 'spoof' });
  await new Promise((r) => setTimeout(r, 100));
  socketServer.notifyUser(alice.id, { title: 'private' });

  expect(await leak).toBeNull();
  expect(await spoof).toBeNull();
});
