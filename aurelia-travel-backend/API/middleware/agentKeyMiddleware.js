// Guards server-to-server routes that the Python trip agent calls.
// The agent sends the shared secret as "Authorization: Bearer <AGENT_API_KEY>"
// (its AURELIA_API_KEY setting) or as an "X-Agent-Key" header.
const crypto = require('crypto');
const config = require('../../config/env');

// Constant-time comparison (SEC-21). Hashing both sides first gives equal
// lengths, so timingSafeEqual never throws and length isn't leaked either.
const sameSecret = (a, b) =>
  crypto.timingSafeEqual(
    crypto.createHash('sha256').update(String(a)).digest(),
    crypto.createHash('sha256').update(String(b)).digest()
  );

exports.verifyAgentKey = (req, res, next) => {
  const expected = config.agent.apiKey;
  if (!expected) {
    return res.status(503).json({ success: false, message: 'Agent integration is not configured.' });
  }

  const bearer = req.headers.authorization?.startsWith('Bearer ')
    ? req.headers.authorization.slice(7)
    : null;
  const provided = bearer || req.headers['x-agent-key'];

  if (!provided || !sameSecret(provided, expected)) {
    return res.status(401).json({ success: false, message: 'Invalid agent key.' });
  }
  next();
};
