/**
 * SEC-06: store a SHA-256 hash of the reset code (64 hex chars) instead of
 * the plain 6-digit code, and count wrong attempts so it cannot be brute-forced.
 *
 * @param { import("knex").Knex } knex
 */
exports.up = async function (knex) {
  // Any outstanding plain-text codes are invalidated; users simply request a new one.
  await knex('users').update({ reset_otp: null, reset_otp_expiry: null });
  await knex.schema.alterTable('users', (table) => {
    table.string('reset_otp', 64).nullable().alter();
    table.integer('reset_otp_attempts').unsigned().notNullable().defaultTo(0);
  });
};

/** @param { import("knex").Knex } knex */
exports.down = async function (knex) {
  await knex('users').update({ reset_otp: null, reset_otp_expiry: null });
  await knex.schema.alterTable('users', (table) => {
    table.dropColumn('reset_otp_attempts');
    table.string('reset_otp', 10).nullable().alter();
  });
};
