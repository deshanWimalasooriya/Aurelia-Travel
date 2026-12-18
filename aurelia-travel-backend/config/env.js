/**
 * Central, validated configuration.
 *
 * Every other module reads settings from here instead of process.env, so:
 *  - a missing or weak secret stops the server at boot, not silently at runtime
 *  - there are no insecure fallbacks such as JWT_SECRET || 'secret' (SEC-08)
 *  - there is one place to see every setting the app depends on
 */
const path = require('path');

// In test mode load ONLY .env.test, never the real .env. Otherwise a command
// like `NODE_ENV=test knex migrate:rollback` would silently target the real
// database (e.g. TiDB) and destroy it. Variables already set in the shell win.
const envFile = process.env.NODE_ENV === 'test' ? '.env.test' : '.env';
require('dotenv').config({ path: path.resolve(__dirname, '..', envFile), quiet: true });

const env = process.env;
const NODE_ENV = env.NODE_ENV || 'development';
const isProd = NODE_ENV === 'production';
const isTest = NODE_ENV === 'test';

const errors = [];
const required = (name) => {
  const value = env[name];
  if (value === undefined || String(value).trim() === '') errors.push(`${name} is required`);
  return value;
};

// --- Auth ---
const jwtSecret = required('JWT_SECRET');
if (jwtSecret && jwtSecret.length < 32) {
  errors.push('JWT_SECRET must be at least 32 characters (generate: node -e "console.log(require(\'crypto\').randomBytes(48).toString(\'hex\'))")');
}
if (jwtSecret && /^(secret|change-me|changeme)$/i.test(jwtSecret)) {
  errors.push('JWT_SECRET is a placeholder value');
}

// --- Database ---
required('DB_HOST');
required('DB_USER');
required('DB_NAME');

// --- URLs (required in production so we never fall back to localhost there) ---
if (isProd) {
  required('FRONTEND_URL');
  required('API_PUBLIC_URL');
}

if (errors.length) {
  // Thrown (not process.exit) so tests and the knex CLI see a clear error.
  throw new Error(`Invalid configuration:\n  - ${errors.join('\n  - ')}\nSee aurelia-travel-backend/.env.example`);
}

const config = Object.freeze({
  nodeEnv: NODE_ENV,
  isProd,
  isTest,
  port: Number(env.PORT) || 5000,
  frontendUrl: env.FRONTEND_URL || 'http://localhost:5173',
  apiPublicUrl: env.API_PUBLIC_URL || `http://localhost:${Number(env.PORT) || 5000}`,

  jwt: Object.freeze({
    secret: jwtSecret,
    expiresIn: env.JWT_EXPIRES_IN || '24h',
  }),

  db: Object.freeze({
    host: env.DB_HOST,
    port: Number(env.DB_PORT) || 3306,
    user: env.DB_USER,
    password: env.DB_PASS ?? env.DB_PASSWORD ?? '',
    name: env.DB_NAME,
  }),

  // Requests per window per IP (see API/middleware/rateLimiter.js).
  rateLimits: Object.freeze({
    login: Number(env.RATE_LIMIT_LOGIN) || 10,       // failed sign-ins / 15 min
    register: Number(env.RATE_LIMIT_REGISTER) || 10, // sign-ups / hour
    otp: Number(env.RATE_LIMIT_OTP) || 10,           // reset/2FA/verification codes / 15 min
    general: Number(env.RATE_LIMIT_GENERAL) || 300,  // public API calls / minute
    booking: Number(env.RATE_LIMIT_BOOKING) || 20,   // booking creations+confirms / hour
  }),

  smtp: Object.freeze({ user: env.SMTP_USER, pass: env.SMTP_PASS }),
  googleClientId: env.GOOGLE_CLIENT_ID,
  cloudinary: Object.freeze({
    cloudName: env.CLOUDINARY_CLOUD_NAME,
    apiKey: env.CLOUDINARY_API_KEY,
    apiSecret: env.CLOUDINARY_API_SECRET,
  }),
  ai: Object.freeze({ geminiKey: env.GEMINI_API_KEY, openaiKey: env.OPENAI_API_KEY }),
  agent: Object.freeze({
    url: env.AGENT_URL || 'http://localhost:8000',
    apiKey: env.AGENT_API_KEY,
    hotelPriceCurrency: env.HOTEL_PRICE_CURRENCY || 'USD',
  }),
});

module.exports = config;
