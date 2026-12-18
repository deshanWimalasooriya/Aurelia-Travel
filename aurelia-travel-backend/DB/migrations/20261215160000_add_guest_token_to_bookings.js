/**
 * SEC-09: a guest (not logged in) booking can only be confirmed by whoever
 * created it. On creation the server hands that browser a random token in an
 * httpOnly cookie and stores only its SHA-256 hash here. Confirming clears it,
 * so the token is single-use.
 *
 * @param { import("knex").Knex } knex
 */
exports.up = function (knex) {
  return knex.schema.alterTable('bookings', (table) => {
    table.string('guest_token_hash', 64).nullable();
  });
};

/** @param { import("knex").Knex } knex */
exports.down = function (knex) {
  return knex.schema.alterTable('bookings', (table) => {
    table.dropColumn('guest_token_hash');
  });
};
