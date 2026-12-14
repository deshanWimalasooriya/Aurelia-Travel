/**
 * Builds the Express application (no network listening here).
 * server.js starts it; tests import it directly with Supertest.
 */
const express = require('express');
const cookieParser = require('cookie-parser');
const cors = require('cors');

const config = require('./config/env');
const db = require('./config/db');
const { verifyToken } = require('./API/middleware/authMiddleware');
const { authLimiter, generalLimiter } = require('./API/middleware/rateLimiter');

const app = express();

// --- Middleware ---
app.disable('x-powered-by'); // don't advertise the framework
app.use(cors({
  origin: config.frontendUrl,
  credentials: true, // allow the httpOnly auth cookie
  methods: ['GET', 'POST', 'PUT', 'DELETE', 'OPTIONS'],
  allowedHeaders: ['Content-Type', 'Authorization'],
}));
app.use(cookieParser());
app.use(express.urlencoded({ extended: true, limit: '1mb' }));
app.use(express.json({ limit: '1mb' }));

// --- Health check (load balancers, uptime monitors, CI smoke test) ---
app.get('/health', async (req, res) => {
  let timer;
  try {
    await Promise.race([
      db.raw('SELECT 1'),
      new Promise((_, reject) => { timer = setTimeout(() => reject(new Error('timeout')), 3000); }),
    ]);
    res.json({ status: 'ok', db: 'up' });
  } catch {
    // No error details: this endpoint is public.
    res.status(503).json({ status: 'degraded', db: 'down' });
  } finally {
    clearTimeout(timer);
  }
});

// --- Routes ---
app.use('/api/auth', authLimiter, require('./API/routes/authRoutes'));

app.use('/api/hotels', generalLimiter, require('./API/routes/hotelRoutes'));
app.use('/api/rooms', generalLimiter, require('./API/routes/roomRoutes'));
app.use('/api/amenities', generalLimiter, require('./API/routes/amenityRoutes'));

app.use('/api/finance', require('./API/routes/financeRoutes'));
app.use('/api/notifications', require('./API/routes/notificationRoutes'));
app.use('/api/wishlist', require('./API/routes/wishlistRoutes'));
app.use('/api/reviews', require('./API/routes/reviewRoutes'));
app.use('/api/chat', require('./API/routes/chatRoutes'));
app.use('/api/upload', require('./API/routes/uploadRoutes'));
app.use('/api/smart-plan', require('./API/routes/smartPlanRoutes'));
app.use('/api/trips', require('./API/routes/tripRoutes'));

app.use('/api/users', verifyToken, require('./API/routes/userRoutes'));
app.use('/api/bookings', verifyToken, require('./API/routes/bookingRoutes')); // BUG-02: blocks guest routes (fixed in Phase 2)
app.use('/api/wallet', verifyToken, require('./API/routes/walletRoutes'));
app.use('/api/support', verifyToken, require('./API/routes/crmRoutes'));

app.use('/api/admin', verifyToken, require('./API/routes/adminRoutes'));
app.use('/api/platform', require('./API/routes/platformRoutes'));

// --- Fallbacks ---
app.use((req, res) => {
  res.status(404).json({ success: false, message: 'Not found' });
});

// Last-resort error handler: log details server-side, never leak them (SEC-16).
// eslint-disable-next-line no-unused-vars
app.use((err, req, res, next) => {
  console.error('Unhandled error:', err);
  if (res.headersSent) return;
  const status = err.status || err.statusCode || 500;
  res.status(status).json({
    success: false,
    message: status < 500 ? err.message : 'Internal server error',
  });
});

module.exports = app;
