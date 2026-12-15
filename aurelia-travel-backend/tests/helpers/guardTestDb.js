/**
 * Safety guard: the test suite rolls back and re-runs every migration, which
 * DELETES ALL DATA in the target database. Refuse to touch anything that is not
 * clearly a disposable local test database (e.g. the real TiDB Cloud DB).
 */
const path = require('path');

module.exports = function guardTestDb() {
  // Optional local overrides (git-ignored). Never overrides variables already set.
  require('dotenv').config({ path: path.resolve(__dirname, '..', '..', '.env.test'), quiet: true });

  const { NODE_ENV, DB_NAME = '', DB_HOST = '' } = process.env;
  const problems = [];
  if (NODE_ENV !== 'test') problems.push(`NODE_ENV must be "test" (got "${NODE_ENV}")`);
  if (!/test/i.test(DB_NAME)) problems.push(`DB_NAME must contain "test" (got "${DB_NAME}")`);
  if (!['127.0.0.1', 'localhost'].includes(DB_HOST)) problems.push(`DB_HOST must be local (got "${DB_HOST}")`);
  if (problems.length) {
    throw new Error(
      'Refusing to run tests against a non-test database:\n  - ' + problems.join('\n  - ') +
      '\nSet NODE_ENV=test and point DB_* at a throwaway local database.'
    );
  }
};
