// Runs once before the whole suite: rebuild the test schema from zero.
const guardTestDb = require('./helpers/guardTestDb');

module.exports = async () => {
  guardTestDb(); // MUST run before anything connects to the database
  const knex = require('knex');
  const knexConfig = require('../knexfile');
  const db = knex(knexConfig.test);
  try {
    await db.migrate.rollback(undefined, true); // all batches
    await db.migrate.latest();
  } finally {
    await db.destroy();
  }
};
