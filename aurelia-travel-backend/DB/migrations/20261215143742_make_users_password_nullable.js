/**
 * BUG-19: accounts created with Google sign-in have no password, but
 * users.password was NOT NULL, so every new Google sign-up failed.
 *
 * @param { import("knex").Knex } knex
 */
exports.up = function (knex) {
  return knex.schema.alterTable('users', (table) => {
    table.string('password').nullable().alter();
  });
};

/**
 * Rolling back requires every user to have a password again. Google-only
 * accounts get an unusable placeholder (not a valid bcrypt hash), so they can
 * still only sign in with Google.
 *
 * @param { import("knex").Knex } knex
 */
exports.down = async function (knex) {
  await knex('users').whereNull('password').update({ password: '!google-only-account' });
  await knex.schema.alterTable('users', (table) => {
    table.string('password').notNullable().alter();
  });
};
