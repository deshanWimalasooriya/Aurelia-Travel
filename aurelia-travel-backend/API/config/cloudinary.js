/**
 * Cloudinary client + multer for image uploads.
 *
 * SEC-13: uploads are held in memory, so size and count are capped, and only
 * JPEG/PNG/WebP are accepted. multer's mimetype comes from the client, so the
 * route also checks the file's magic bytes (sniffImage) before uploading, and
 * Cloudinary is told resource_type 'image' (never 'auto', which would host
 * HTML/SVG/PDF on our account).
 */
const cloudinary = require('cloudinary').v2;
const multer = require('multer');
const config = require('../../config/env');

cloudinary.config({
  cloud_name: config.cloudinary.cloudName,
  api_key: config.cloudinary.apiKey,
  api_secret: config.cloudinary.apiSecret,
});

const MAX_FILE_BYTES = 5 * 1024 * 1024; // 5 MB per image
const MAX_FILES = 10;
const ALLOWED_MIME = new Set(['image/jpeg', 'image/png', 'image/webp']);
const ALLOWED_FORMATS = 'jpg,jpeg,png,webp'; // for signed direct uploads

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: MAX_FILE_BYTES, files: MAX_FILES, fields: 20 },
  fileFilter: (req, file, cb) => {
    if (ALLOWED_MIME.has(file.mimetype)) return cb(null, true);
    const err = new multer.MulterError('LIMIT_UNEXPECTED_FILE', file.fieldname);
    err.message = 'Only JPEG, PNG or WebP images are allowed';
    cb(err);
  },
});

/** Real type from the first bytes, or null if it is not an allowed image. */
function sniffImage(buffer) {
  if (!buffer || buffer.length < 12) return null;
  if (buffer[0] === 0xff && buffer[1] === 0xd8 && buffer[2] === 0xff) return 'image/jpeg';
  if (buffer.subarray(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]))) return 'image/png';
  if (buffer.toString('ascii', 0, 4) === 'RIFF' && buffer.toString('ascii', 8, 12) === 'WEBP') return 'image/webp';
  return null;
}

module.exports = { cloudinary, upload, sniffImage, ALLOWED_FORMATS, MAX_FILE_BYTES, MAX_FILES };
