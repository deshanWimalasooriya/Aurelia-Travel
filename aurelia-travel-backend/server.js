const http = require('http');

const config = require('./config/env'); // validates env first; throws on bad config
const app = require('./app');
const db = require('./config/db');
const { init: initSocket, close: closeSocket } = require('./API/socket');

const server = http.createServer(app);
initSocket(server);

db.raw('SELECT 1')
  .then(() => console.log('✅ Connected to MySQL (via Knex)'))
  .catch((err) => console.error('❌ Error connecting to MySQL:', err.message));

server.listen(config.port, () => {
  console.log(`🚀 Server running on port ${config.port} (${config.nodeEnv})`);
});

// Graceful shutdown: drop sockets, stop accepting requests, then close the DB pool.
const shutdown = (signal) => {
  console.log(`${signal} received, shutting down...`);
  closeSocket();
  server.close(() => {
    db.destroy().finally(() => process.exit(0));
  });
  setTimeout(() => process.exit(1), 10000).unref();
};
process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));
