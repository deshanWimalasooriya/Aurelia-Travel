/**
 * SEC-13: uploads accept only real JPEG/PNG/WebP images within size/count
 * limits, and go to Cloudinary as resource_type 'image'. Cloudinary is mocked.
 */
const request = require('supertest');
const app = require('../app');
const { cloudinary } = require('../API/config/cloudinary');
const { db, createUser, authCookie } = require('./helpers/factory');

const PNG = Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.alloc(64)]);
const JPEG = Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), Buffer.alloc(64)]);
const HTML = Buffer.from('<html><script>alert(document.cookie)</script></html>');

let user, manager, uploadSpy;

beforeAll(async () => {
  user = await createUser();
  manager = await createUser({ role: 'hotel_manager' });
});

beforeEach(() => {
  uploadSpy = jest.spyOn(cloudinary.uploader, 'upload').mockResolvedValue({ secure_url: 'https://res.cloudinary.com/x/image/upload/v1/a.png' });
});

afterEach(() => jest.restoreAllMocks());
afterAll(() => db.destroy());

const single = (buf, filename, contentType) =>
  request(app).post('/api/upload').set('Cookie', authCookie(user)).attach('image', buf, { filename, contentType });

it('uploads a real PNG as resource_type image', async () => {
  const res = await single(PNG, 'a.png', 'image/png');
  expect(res.status).toBe(200);
  expect(uploadSpy).toHaveBeenCalledTimes(1);
  expect(uploadSpy.mock.calls[0][1].resource_type).toBe('image');
  expect(uploadSpy.mock.calls[0][0].startsWith('data:image/png;base64,')).toBe(true);
});

it('rejects non-image types', async () => {
  const res = await single(HTML, 'x.html', 'text/html');
  expect(res.status).toBe(400);
  expect(uploadSpy).not.toHaveBeenCalled();
});

it('rejects content that lies about being an image', async () => {
  const res = await single(HTML, 'x.png', 'image/png');
  expect(res.status).toBe(400);
  expect(uploadSpy).not.toHaveBeenCalled();
});

it('rejects SVG (can carry script)', async () => {
  const res = await single(Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"><script/></svg>'), 'x.svg', 'image/svg+xml');
  expect(res.status).toBe(400);
});

it('rejects files over 5 MB with 413', async () => {
  const big = Buffer.concat([JPEG, Buffer.alloc(5 * 1024 * 1024)]);
  const res = await single(big, 'big.jpg', 'image/jpeg');
  expect(res.status).toBe(413);
  expect(uploadSpy).not.toHaveBeenCalled();
});

it('bulk: rejects more than 10 files and any non-image in the batch', async () => {
  let req = request(app).post('/api/upload/bulk').set('Cookie', authCookie(manager));
  for (let i = 0; i < 11; i++) req = req.attach('images', PNG, { filename: `${i}.png`, contentType: 'image/png' });
  expect((await req).status).toBe(400);

  const mixed = await request(app)
    .post('/api/upload/bulk')
    .set('Cookie', authCookie(manager))
    .attach('images', PNG, { filename: 'a.png', contentType: 'image/png' })
    .attach('images', HTML, { filename: 'b.jpg', contentType: 'image/jpeg' });
  expect(mixed.status).toBe(400);
  expect(uploadSpy).not.toHaveBeenCalled();
});

it('requires login, and the direct-upload signature is for managers only and pins formats', async () => {
  expect((await request(app).post('/api/upload').attach('image', PNG, 'a.png')).status).toBe(401);
  expect((await request(app).get('/api/upload/signature').set('Cookie', authCookie(user))).status).toBe(403);

  const sig = await request(app).get('/api/upload/signature').set('Cookie', authCookie(manager));
  expect(sig.status).toBe(200);
  expect(sig.body.allowedFormats).toBe('jpg,jpeg,png,webp');
  expect(JSON.stringify(sig.body)).not.toMatch(/secret/i);
});
