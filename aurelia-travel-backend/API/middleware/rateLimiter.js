/**
 * Rate limits (per client IP). Limits are configurable through config/env so
 * tests can raise them; production defaults are deliberately strict.
 *
 * Apply them to the specific credential endpoints, NOT to a whole router:
 * /api/auth/me is called on every page load and must never lock users out.
 */
const { rateLimit } = require('express-rate-limit');
const config = require('../../config/env');

const make = (windowMs, max, message, extra = {}) =>
  rateLimit({
    windowMs,
    max,
    standardHeaders: true,
    legacyHeaders: false,
    message: { success: false, message },
    ...extra,
  });

const FIFTEEN_MIN = 15 * 60 * 1000;

// Failed logins only: successful logins don't count against the user.
const loginLimiter = make(
  FIFTEEN_MIN,
  config.rateLimits.login,
  'Too many failed sign-in attempts. Please try again in 15 minutes.',
  { skipSuccessfulRequests: true }
);

const registerLimiter = make(
  60 * 60 * 1000,
  config.rateLimits.register,
  'Too many accounts created from this network. Please try again later.'
);

// Password reset codes, email verification resend, 2FA codes.
const otpLimiter = make(
  FIFTEEN_MIN,
  config.rateLimits.otp,
  'Too many verification attempts. Please try again in 15 minutes.'
);

const generalLimiter = make(
  60 * 1000,
  config.rateLimits.general,
  'You are sending requests too quickly. Please slow down.'
);

// Bookings reserve inventory, and guests can create them without an account,
// so cap how many one client can make (stops one IP holding every room).
const bookingLimiter = make(
  60 * 60 * 1000,
  config.rateLimits.booking,
  'Too many booking attempts from this network. Please try again later.'
);

// Backwards-compatible name.
const authLimiter = loginLimiter;

module.exports = { loginLimiter, registerLimiter, otpLimiter, generalLimiter, bookingLimiter, authLimiter };
