// Runs once before the whole suite: rebuild the test schema from zero.
//
// Tables are dropped rather than rolled back: some down() migrations correctly
// refuse to run once real rows exist (e.g. bookings.user_id NOT NULL with guest
// bookings present), and the previous run leaves rows behind. Rollback itself is
// still checked by CI on an empty database (see .github/workflows/ci.yml).
const guardTestDb = require('./helpers/guardTestDb');

module.exports = async () => {
  guardTestDb(); // MUST run before anything connects to the database
  const knex = require('knex');
  const knexConfig = require('../knexfile');
  const db = knex(knexConfig.test); // the getter re-checks: local host, *test* DB name
  try {
    const [rows] = await db.raw(
      "SELECT table_name AS name FROM information_schema.tables WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'"
    );
    // FOREIGN_KEY_CHECKS is per connection, so pin one connection for the drops.
    await db.transaction(async (trx) => {
      await trx.raw('SET FOREIGN_KEY_CHECKS = 0');
      for (const { name } of rows) {
        await trx.raw('DROP TABLE IF EXISTS ??', [name]);
      }
      await trx.raw('SET FOREIGN_KEY_CHECKS = 1');
    });
    await db.migrate.latest();
  } finally {
    await db.destroy();
  }
};
