const express = require('express');
const router = express.Router();
const authController = require('../controllers/authController');
const { verifyToken, optionalVerifyToken } = require('../middleware/authMiddleware');

// Public Routes
router.post('/register', authController.register);
router.post('/login', authController.login);
// NEW Google Auth Route
router.post('/google', authController.googleLogin);
router.post('/logout', authController.logout);

// Session Check (Returns { success: false, data: null } cleanly for unauthenticated visitors)
router.get('/me', optionalVerifyToken, authController.getCurrentUser);

// --- TWO-FACTOR AUTHENTICATION ROUTES ---

// 1. Generate the QR Code (Requires the user to be logged in)
router.post('/2fa/generate', verifyToken, authController.generate2FA);

// 2. Verify the 6-digit code and permanently enable 2FA
router.post('/2fa/verify-enable', verifyToken, authController.verifyAndEnable2FA);

// 3. Login verification for 2FA (Public route, user isn't logged in yet)
router.post('/verify-2fa-login', authController.verify2FALogin);

// Add this under router.post('/login', ...);
router.get('/verify-email/:token', authController.verifyEmail);
// Add this inside API/routes/authRoutes.js (under your protected routes)
router.post('/resend-verification', verifyToken, authController.resendVerificationEmail);

// API/routes/authRoutes.js
router.post('/forgot-password', authController.forgotPassword);
router.post('/verify-reset-code', authController.verifyResetCode);
router.post('/reset-password', authController.resetPassword);

// router.post('/whatsapp/request-otp', verifyToken, authController.requestWhatsAppOTP);
// router.post('/whatsapp/verify-otp', verifyToken, authController.verifyWhatsAppOTP);

module.exports = router;