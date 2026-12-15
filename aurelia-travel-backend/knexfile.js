const path = require('path');
const config = require('./config/env');

const isLocalHost = ['127.0.0.1', 'localhost'].includes(config.db.host);

const base = {
  client: 'mysql2',
  connection: {
    host: config.db.host,
    port: config.db.port,
    user: config.db.user,
    password: config.db.password,
    database: config.db.name,

    // Local MySQL/XAMPP: no TLS. TiDB Cloud / any remote host: TLS 1.2+ with
    // certificate verification (never disable rejectUnauthorized).
    ssl: isLocalHost ? false : { rejectUnauthorized: true, minVersion: 'TLSv1.2' },

    // Return MySQL DECIMAL (prices) as JS numbers, so "10.00" + 5 is not "10.005".
    typeCast(field, next) {
      if (field.type === 'DECIMAL' || field.type === 'NEWDECIMAL') {
        const value = field.string();
        return value === null ? null : Number(value);
      }
      return next();
    },
  },

  pool: {
    min: 0, // must be 0 for TiDB Serverless (it drops idle connections)
    max: 10,
    idleTimeoutMillis: 10000,
    acquireTimeoutMillis: 30000,
    propagateCreateError: false, // don't crash at boot if the DB is briefly unavailable
  },

  // Folder is "DB" (uppercase). Linux paths are case-sensitive (DB-02).
  migrations: { directory: path.join(__dirname, 'DB', 'migrations') },
  seeds: { directory: path.join(__dirname, 'DB', 'seeders') },
};

module.exports = {
  development: base,
  // Used by CI and `npm test`; point DB_NAME at a throwaway database.
  test: base,
  production: base,
};
