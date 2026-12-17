/**
 * Knex Migration: 27_enhance_tourist_places_for_ml.js
 * Enhances tourist_places with Province/District geography and ML feature columns.
 *
 * @param { import("knex").Knex } knex
 * @returns { Promise<void> }
 */
exports.up = async function (knex) {
  const tableExists = await knex.schema.hasTable('tourist_places');

  if (!tableExists) {
    await knex.schema.createTable('tourist_places', (table) => {
      table.increments('id').primary();
      table.string('name', 255).notNullable();
      table.string('city', 100).notNullable().index();
      table.string('province', 100).nullable().index();
      table.string('district', 100).nullable().index();
      table.string('category', 100).notNullable().defaultTo('Nature').index();
      table.text('description').nullable();
      table.decimal('latitude', 10, 8).notNullable();
      table.decimal('longitude', 11, 8).notNullable();
      table.integer('estimated_time_spent_mins').defaultTo(90).notNullable();
      table.integer('estimated_duration_mins').defaultTo(90).notNullable();
      table.decimal('entry_fee_usd', 10, 2).defaultTo(0.00).notNullable().index();
      table.string('image_url', 500).nullable();
      table.decimal('rating', 3, 2).defaultTo(4.50).index();
      table.json('vibe_tags').nullable();
      table.json('ideal_partners').nullable();
      table.enu('budget_tier', ['budget', 'mid', 'luxury']).defaultTo('mid').notNullable();
      table.boolean('requires_own_vehicle').defaultTo(false).notNullable();
      table.enu('road_accessibility', ['easy', 'moderate', 'offroad']).defaultTo('easy').notNullable();
      table.enu('best_time_of_day', ['morning', 'afternoon', 'sunset', 'evening', 'any']).defaultTo('any').notNullable();
      table.enu('crowd_level', ['low', 'medium', 'high']).defaultTo('medium').notNullable();
      table.decimal('popularity_score', 4, 2).defaultTo(7.50).notNullable();
      table.boolean('is_active').defaultTo(true).notNullable().index();
      table.timestamps(true, true);
    });
    return;
  }

  // Safely add any missing base or ML columns to existing tourist_places table
  const colChecks = {
    province: await knex.schema.hasColumn('tourist_places', 'province'),
    district: await knex.schema.hasColumn('tourist_places', 'district'),
    vibe_tags: await knex.schema.hasColumn('tourist_places', 'vibe_tags'),
    ideal_partners: await knex.schema.hasColumn('tourist_places', 'ideal_partners'),
    budget_tier: await knex.schema.hasColumn('tourist_places', 'budget_tier'),
    requires_own_vehicle: await knex.schema.hasColumn('tourist_places', 'requires_own_vehicle'),
    road_accessibility: await knex.schema.hasColumn('tourist_places', 'road_accessibility'),
    best_time_of_day: await knex.schema.hasColumn('tourist_places', 'best_time_of_day'),
    crowd_level: await knex.schema.hasColumn('tourist_places', 'crowd_level'),
    popularity_score: await knex.schema.hasColumn('tourist_places', 'popularity_score'),
    is_active: await knex.schema.hasColumn('tourist_places', 'is_active'),
    estimated_duration_mins: await knex.schema.hasColumn('tourist_places', 'estimated_duration_mins'),
    latitude: await knex.schema.hasColumn('tourist_places', 'latitude'),
    longitude: await knex.schema.hasColumn('tourist_places', 'longitude'),
    category: await knex.schema.hasColumn('tourist_places', 'category'),
    entry_fee_usd: await knex.schema.hasColumn('tourist_places', 'entry_fee_usd'),
    rating: await knex.schema.hasColumn('tourist_places', 'rating'),
    description: await knex.schema.hasColumn('tourist_places', 'description'),
    image_url: await knex.schema.hasColumn('tourist_places', 'image_url')
  };

  await knex.schema.alterTable('tourist_places', (table) => {
    if (!colChecks.province) table.string('province', 100).nullable().index();
    if (!colChecks.district) table.string('district', 100).nullable().index();
    if (!colChecks.estimated_duration_mins) table.integer('estimated_duration_mins').defaultTo(90).notNullable();
    if (!colChecks.latitude) table.decimal('latitude', 10, 8).defaultTo(6.9271).notNullable();
    if (!colChecks.longitude) table.decimal('longitude', 11, 8).defaultTo(79.8612).notNullable();
    if (!colChecks.category) table.string('category', 100).defaultTo('Nature').notNullable();
    if (!colChecks.entry_fee_usd) table.decimal('entry_fee_usd', 10, 2).defaultTo(0.00).notNullable();
    if (!colChecks.rating) table.decimal('rating', 3, 2).defaultTo(4.50);
    if (!colChecks.description) table.text('description').nullable();
    if (!colChecks.image_url) table.string('image_url', 500).nullable();
    if (!colChecks.vibe_tags) table.json('vibe_tags').nullable();
    if (!colChecks.ideal_partners) table.json('ideal_partners').nullable();
    if (!colChecks.budget_tier) table.enu('budget_tier', ['budget', 'mid', 'luxury']).defaultTo('mid').notNullable();
    if (!colChecks.requires_own_vehicle) table.boolean('requires_own_vehicle').defaultTo(false).notNullable();
    if (!colChecks.road_accessibility) table.enu('road_accessibility', ['easy', 'moderate', 'offroad']).defaultTo('easy').notNullable();
    if (!colChecks.best_time_of_day) table.enu('best_time_of_day', ['morning', 'afternoon', 'sunset', 'evening', 'any']).defaultTo('any').notNullable();
    if (!colChecks.crowd_level) table.enu('crowd_level', ['low', 'medium', 'high']).defaultTo('medium').notNullable();
    if (!colChecks.popularity_score) table.decimal('popularity_score', 4, 2).defaultTo(7.50).notNullable();
    if (!colChecks.is_active) table.boolean('is_active').defaultTo(true).notNullable().index();
  });

  // Backfill estimated_duration_mins from legacy estimated_time_spent_mins if present
  const hasLegacyDuration = await knex.schema.hasColumn('tourist_places', 'estimated_time_spent_mins');
  if (hasLegacyDuration) {
    await knex('tourist_places')
      .whereNotNull('estimated_time_spent_mins')
      .update({ estimated_duration_mins: knex.ref('estimated_time_spent_mins') });
  }

  // Widen category from strict 5-value enum to VARCHAR(100) so Beach/Wildlife/Chill categories also store cleanly
  try {
    await knex.raw("ALTER TABLE `tourist_places` MODIFY COLUMN `category` VARCHAR(100) NOT NULL DEFAULT 'Nature'");
  } catch (err) {
    // Non-fatal on engines that don't need modification
    console.warn('Category widen skipped:', err.message);
  }
};

/**
 * @param { import("knex").Knex } knex
 * @returns { Promise<void> }
 */
exports.down = async function (knex) {
  const tableExists = await knex.schema.hasTable('tourist_places');
  if (!tableExists) return;

  const mlCols = [
    'province',
    'district',
    'vibe_tags',
    'ideal_partners',
    'budget_tier',
    'requires_own_vehicle',
    'road_accessibility',
    'best_time_of_day',
    'crowd_level',
    'popularity_score',
    'is_active',
    'estimated_duration_mins'
  ];

  for (const col of mlCols) {
    const exists = await knex.schema.hasColumn('tourist_places', col);
    if (exists) {
      await knex.schema.alterTable('tourist_places', (table) => {
        table.dropColumn(col);
      });
    }
  }
};
