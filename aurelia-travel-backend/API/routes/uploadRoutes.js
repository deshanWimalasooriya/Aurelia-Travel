const express = require('express');
const multer = require('multer');
const router = express.Router();
const config = require('../../config/env');
const { cloudinary, upload, sniffImage, ALLOWED_FORMATS } = require('../config/cloudinary');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');

const FOLDER = 'aurelia_travel';
const DIRECT_FOLDER = 'aurelia_travel_properties';

// Run a multer middleware and turn its errors into 4xx JSON instead of a 500.
const accept = (multerMiddleware) => (req, res, next) =>
    multerMiddleware(req, res, (err) => {
        if (!err) return next();
        if (err instanceof multer.MulterError) {
            const status = err.code === 'LIMIT_FILE_SIZE' ? 413 : 400;
            const message = err.code === 'LIMIT_FILE_SIZE' ? 'Each image must be 5 MB or smaller'
                : err.code === 'LIMIT_FILE_COUNT' ? 'Too many files'
                : err.message || 'Invalid upload';
            return res.status(status).json({ success: false, message });
        }
        next(err);
    });

// Upload one verified image buffer to Cloudinary as an image (never 'auto').
const toCloudinary = (file, mime) =>
    cloudinary.uploader.upload(`data:${mime};base64,${file.buffer.toString('base64')}`, {
        folder: FOLDER,
        resource_type: 'image',
    });

// Single image (profile pictures etc.)
router.post('/', verifyToken, accept(upload.single('image')), async (req, res) => {
    try {
        if (!req.file) return res.status(400).json({ success: false, message: 'No file uploaded' });
        const mime = sniffImage(req.file.buffer);
        if (!mime) return res.status(400).json({ success: false, message: 'Only JPEG, PNG or WebP images are allowed' });

        const result = await toCloudinary(req.file, mime);
        res.json({ success: true, url: result.secure_url });
    } catch (err) {
        console.error('Upload Error:', err);
        res.status(500).json({ success: false, message: 'Image upload failed' });
    }
});

// Bulk upload for hotels and rooms (up to 10 images)
router.post('/bulk', verifyToken, accept(upload.array('images', 10)), async (req, res) => {
    try {
        if (!req.files || req.files.length === 0) {
            return res.status(400).json({ success: false, message: 'No files uploaded' });
        }
        const mimes = req.files.map((f) => sniffImage(f.buffer));
        if (mimes.some((m) => !m)) {
            return res.status(400).json({ success: false, message: 'Only JPEG, PNG or WebP images are allowed' });
        }

        const results = await Promise.all(req.files.map((f, i) => toCloudinary(f, mimes[i])));
        const images = results.map((r, i) => ({ url: r.secure_url, isPrimary: i === 0 }));
        res.json({ success: true, images });
    } catch (err) {
        console.error('Bulk Upload Error:', err);
        res.status(500).json({ success: false, message: 'Bulk image upload failed' });
    }
});

// Signature for direct browser -> Cloudinary uploads (property images).
// allowed_formats is part of the signature, so Cloudinary rejects other types.
router.get('/signature', verifyToken, checkRole(ROLES.MANAGER, ROLES.ADMIN), (req, res) => {
    try {
        const timestamp = Math.round(Date.now() / 1000);
        const params = { timestamp, folder: DIRECT_FOLDER, allowed_formats: ALLOWED_FORMATS };
        const signature = cloudinary.utils.api_sign_request(params, config.cloudinary.apiSecret);

        res.json({
            success: true,
            signature,
            timestamp,
            folder: DIRECT_FOLDER,
            allowedFormats: ALLOWED_FORMATS,
            cloudName: config.cloudinary.cloudName,
            apiKey: config.cloudinary.apiKey, // public identifier; the secret never leaves the server
        });
    } catch (error) {
        console.error('Signature Generation Error:', error);
        res.status(500).json({ success: false, message: 'Could not generate signature' });
    }
});

module.exports = router;
