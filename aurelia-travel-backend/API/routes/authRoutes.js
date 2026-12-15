const express = require('express');
const router = express.Router();
const authController = require('../controllers/authController');
const { verifyToken } = require('../middleware/authMiddleware');
const { loginLimiter, registerLimiter, otpLimiter } = require('../middleware/rateLimiter');

// --- Sign-up / sign-in (rate limited per endpoint, see rateLimiter.js) ---
router.post('/register', registerLimiter, authController.register);
router.post('/login', loginLimiter, authController.login);
router.post('/google', loginLimiter, authController.googleLogin);
router.post('/logout', authController.logout);

// --- Session check (called on every page load: never rate limited) ---
router.get('/me', verifyToken, authController.getCurrentUser);

// --- Two-factor authentication ---
router.post('/2fa/generate', verifyToken, authController.generate2FA);
router.post('/2fa/verify-enable', verifyToken, otpLimiter, authController.verifyAndEnable2FA);
// Second login step: requires the short-lived pre-auth cookie set by /login.
router.post('/verify-2fa-login', otpLimiter, authController.verify2FALogin);

// --- Email verification ---
router.get('/verify-email/:token', authController.verifyEmail);
router.post('/resend-verification', verifyToken, otpLimiter, authController.resendVerificationEmail);

// --- Password reset ---
router.post('/forgot-password', otpLimiter, authController.forgotPassword);
router.post('/verify-reset-code', otpLimiter, authController.verifyResetCode);
router.post('/reset-password', otpLimiter, authController.resetPassword);

module.exports = router;
