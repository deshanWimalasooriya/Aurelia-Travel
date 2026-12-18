/**
 * BUG-22: notifications were created by 03_bookings_crm without a `link`
 * column, and 07_notifications_system (which has one) skipped because the
 * table already existed. Links were therefore never stored. Adds the column
 * only if it is missing, so databases created either way end up the same.
 *
 * @param { import("knex").Knex } knex
 */
exports.up = async function (knex) {
  if (!(await knex.schema.hasColumn('notifications', 'link'))) {
    await knex.schema.alterTable('notifications', (table) => {
      table.string('link').nullable();
    });
  }
};

/**
 * Drops the column. On a database where 07 created it this also removes 07's
 * column; that only loses stored links, which is harmless on a rollback.
 *
 * @param { import("knex").Knex } knex
 */
exports.down = async function (knex) {
  if (await knex.schema.hasColumn('notifications', 'link')) {
    await knex.schema.alterTable('notifications', (table) => {
      table.dropColumn('link');
    });
  }
};
