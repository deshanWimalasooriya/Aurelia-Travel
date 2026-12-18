/**
 * The one place that creates and clears login sessions (SEC-15).
 *
 * The JWT only identifies the user. The current role and active flag are
 * re-read from the database on every request by verifyToken, so banning or
 * demoting a user takes effect immediately.
 */
const jwt = require('jsonwebtoken');
const config = require('../../config/env');

const COOKIE_NAME = 'token';

const cookieOptions = () => ({
  httpOnly: true,
  secure: config.isProd, // HTTPS-only in production
  sameSite: 'lax',
  path: '/',
});

/** Sign a session token for `user` and set it as an httpOnly cookie. */
function issueSession(res, user) {
  const token = jwt.sign(
    { userId: user.id, email: user.email, role: user.role },
    config.jwt.secret,
    { expiresIn: config.jwt.expiresIn, algorithm: 'HS256' }
  );
  const { exp } = jwt.decode(token);
  res.cookie(COOKIE_NAME, token, { ...cookieOptions(), maxAge: exp * 1000 - Date.now() });
  return token;
}

function clearSession(res) {
  res.clearCookie(COOKIE_NAME, cookieOptions());
}

// --- Two-factor login: proof that the password step succeeded (SEC-07) ---
const PREAUTH_COOKIE = 'preauth_2fa';
const PREAUTH_TTL_SECONDS = 5 * 60;
const preAuthCookieOptions = () => ({ ...cookieOptions(), path: '/api/auth' });

/** After a correct password for a 2FA account: short-lived, single-purpose cookie. */
function issuePreAuth(res, user) {
  const token = jwt.sign({ sub: String(user.id), purpose: '2fa' }, config.jwt.secret, {
    expiresIn: PREAUTH_TTL_SECONDS,
    algorithm: 'HS256',
  });
  res.cookie(PREAUTH_COOKIE, token, { ...preAuthCookieOptions(), maxAge: PREAUTH_TTL_SECONDS * 1000 });
}

/** Returns the user id proven by the password step, or null. */
function readPreAuth(req) {
  const token = req.cookies?.[PREAUTH_COOKIE];
  if (!token) return null;
  try {
    const payload = jwt.verify(token, config.jwt.secret, { algorithms: ['HS256'] });
    return payload.purpose === '2fa' ? Number(payload.sub) : null;
  } catch {
    return null;
  }
}

function clearPreAuth(res) {
  res.clearCookie(PREAUTH_COOKIE, preAuthCookieOptions());
}

module.exports = {
  issueSession,
  clearSession,
  cookieOptions,
  COOKIE_NAME,
  issuePreAuth,
  readPreAuth,
  clearPreAuth,
};
