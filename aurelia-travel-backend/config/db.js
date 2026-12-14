const knex = require('knex');
const knexConfig = require('../knexfile');
const config = require('./env');

// One shared Knex instance for the whole app, picked by NODE_ENV.
const db = knex(knexConfig[config.nodeEnv] || knexConfig.development);

module.exports = db;
