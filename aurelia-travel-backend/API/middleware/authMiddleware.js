const { ALL_ROLES } = require('../constants/roles');
const jwt = require('jsonwebtoken');
const config = require('../../config/env');
const db = require('../../config/db');
const { clearSession } = require('../services/sessionService');

/**
 * Resolve a session token to the user's CURRENT identity, or null.
 * The token only proves who the user is; role and active status come from
 * the database so bans and role changes apply immediately (SEC-15).
 * Shared by HTTP middleware and Socket.io authentication.
 */
async function resolveSession(token) {
  if (!token) return null;
  let decoded;
  try {
    decoded = jwt.verify(token, config.jwt.secret, { algorithms: ['HS256'] });
  } catch {
    return null;
  }
  const user = await db('users')
    .where({ id: decoded.userId })
    .first('id', 'email', 'role', 'is_active');
  if (!user || !user.is_active) return null;
  return { userId: user.id, email: user.email, role: user.role };
}
exports.resolveSession = resolveSession;

// 1. VERIFY TOKEN (The Guard)
exports.verifyToken = async (req, res, next) => {
  // Several routers apply verifyToken twice (app-level + route-level); verify once.
  if (req.user && req.sessionVerified) return next();
  try {
    // Cookie first; Authorization: Bearer as a fallback for API clients.
    const token = req.cookies.token || req.headers.authorization?.split(' ')[1];
    if (!token) {
      return res.status(401).json({ success: false, message: 'Access denied. Please login.' });
    }

    const user = await resolveSession(token);
    if (!user) {
      clearSession(res);
      return res.status(401).json({ success: false, message: 'Invalid or expired session.' });
    }

    req.user = user; // { userId, email, role }
    req.sessionVerified = true;
    next();
  } catch (err) {
    next(err);
  }
};

// 2. CHECK ROLE (The Permission Check)
// Usage: router.get(..., checkRole('admin', 'hotel_manager'), ...)
exports.checkRole = (...allowedRoles) => {
  // Fail at startup on a typo such as 'HotelManager' (BUG-04), not with a silent 403.
  const unknown = allowedRoles.filter((role) => !ALL_ROLES.includes(role));
  if (unknown.length || allowedRoles.length === 0) {
    throw new Error(`checkRole: unknown role(s) ${JSON.stringify(unknown)}; use ROLES from API/constants/roles`);
  }
  return (req, res, next) => {
    if (!req.user || !allowedRoles.includes(req.user.role)) {
      return res.status(403).json({ 
        success: false, 
        message: 'Access forbidden. Insufficient permissions.' 
      });
    }
    next();
  };
};

// 3. CHECK OWNERSHIP (Optional Helper)
// Ensures a user can only edit their OWN profile/booking
exports.checkOwnership = (req, res, next) => {
  const resourceUserId = parseInt(req.params.id); // ID in URL
  const currentUserId = req.user.userId; // ID in Token
  
  if (req.user.role === 'admin') return next(); // Admin overrides

  if (resourceUserId !== currentUserId) {
    return res.status(403).json({ 
      success: false, 
      message: 'You can only manage your own resources.' 
    });
  }
  next();
};