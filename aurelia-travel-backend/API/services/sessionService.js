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

module.exports = { issueSession, clearSession, cookieOptions, COOKIE_NAME };
