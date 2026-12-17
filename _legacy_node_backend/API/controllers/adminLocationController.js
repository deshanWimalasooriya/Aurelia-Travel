const knex = require('../../config/db');

/**
 * Safely parses JSON array columns returned from MySQL/Knex.
 */
function parseJsonArray(val) {
  if (Array.isArray(val)) return val;
  if (typeof val === 'string' && val.trim()) {
    try {
      const parsed = JSON.parse(val);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return val.split(',').map(s => s.trim()).filter(Boolean);
    }
  }
  return [];
}

/**
 * Normalizes a database row into a consistent API shape for the Locations Manager & ML Export.
 */
function formatLocationRow(row) {
  return {
    id: row.id,
    name: row.name,
    city: row.city || row.district || '',
    province: row.province || '',
    district: row.district || row.city || '',
    category: row.category || 'Nature',
    description: row.description || '',
    latitude: Number(row.latitude),
    longitude: Number(row.longitude),
    estimated_duration_mins: Number(row.estimated_duration_mins || row.estimated_time_spent_mins || 90),
    entry_fee_usd: Number(row.entry_fee_usd || 0),
    image_url: row.image_url || '',
    rating: Number(row.rating || 4.5),
    vibe_tags: parseJsonArray(row.vibe_tags),
    ideal_partners: parseJsonArray(row.ideal_partners),
    budget_tier: row.budget_tier || 'mid',
    requires_own_vehicle: Boolean(row.requires_own_vehicle),
    road_accessibility: row.road_accessibility || 'easy',
    best_time_of_day: row.best_time_of_day || 'any',
    crowd_level: row.crowd_level || 'medium',
    popularity_score: Number(row.popularity_score || 7.5),
    is_active: row.is_active !== undefined ? Boolean(row.is_active) : true,
    created_at: row.created_at,
    updated_at: row.updated_at
  };
}

/**
 * Shared filter query builder for GET and Export endpoints.
 */
function applyLocationFilters(query, { province, district, category, search, includeInactive }) {
  if (includeInactive !== 'true') {
    query = query.where(function () {
      this.where('is_active', true).orWhereNull('is_active');
    });
  }

  if (province && province !== 'All' && province !== 'All Provinces') {
    query = query.whereRaw('LOWER(province) = LOWER(?)', [province.trim()]);
  }

  if (district && district !== 'All' && district !== 'All Districts') {
    query = query.where(function () {
      this.whereRaw('LOWER(district) = LOWER(?)', [district.trim()])
          .orWhereRaw('LOWER(city) = LOWER(?)', [district.trim()]);
    });
  }

  if (category && category !== 'All' && category !== 'All Categories') {
    query = query.whereRaw('LOWER(category) = LOWER(?)', [category.trim()]);
  }

  if (search && search.trim()) {
    const term = `%${search.trim().toLowerCase()}%`;
    query = query.where(function () {
      this.whereRaw('LOWER(name) LIKE ?', [term])
          .orWhereRaw('LOWER(city) LIKE ?', [term])
          .orWhereRaw('LOWER(COALESCE(district, \'\')) LIKE ?', [term])
          .orWhereRaw('LOWER(COALESCE(province, \'\')) LIKE ?', [term]);
    });
  }

  return query;
}

/**
 * GET /api/admin/locations
 * Lists filtered locations along with Province & District count statistics.
 */
exports.getLocations = async (req, res) => {
  try {
    const { province, district, category, search, includeInactive } = req.query;

    let listQuery = knex('tourist_places').select('*');
    listQuery = applyLocationFilters(listQuery, { province, district, category, search, includeInactive });
    const rows = await listQuery.orderBy('popularity_score', 'desc').orderBy('id', 'desc');

    // Compute counts across active records
    const allActiveRows = await knex('tourist_places')
      .select('province', 'district', 'city')
      .where(function () {
        this.where('is_active', true).orWhereNull('is_active');
      });

    const byProvince = {};
    const byDistrict = {};
    for (const r of allActiveRows) {
      const p = r.province || 'Unspecified';
      const d = r.district || r.city || 'Unspecified';
      byProvince[p] = (byProvince[p] || 0) + 1;
      byDistrict[d] = (byDistrict[d] || 0) + 1;
    }

    return res.status(200).json({
      success: true,
      data: rows.map(formatLocationRow),
      stats: {
        totalActive: allActiveRows.length,
        filteredCount: rows.length,
        byProvince,
        byDistrict
      }
    });
  } catch (err) {
    console.error('❌ [AdminLocations GET Error]:', err);
    return res.status(500).json({
      success: false,
      message: 'Failed to retrieve Sri Lanka locations',
      error: err.message
    });
  }
};

/**
 * POST /api/admin/locations
 * Creates a new visiting location with ML metadata.
 */
exports.createLocation = async (req, res) => {
  try {
    const {
      name,
      city,
      province,
      district,
      category = 'Nature',
      description = '',
      latitude,
      longitude,
      estimated_duration_mins = 90,
      entry_fee_usd = 0,
      image_url = '',
      rating = 4.5,
      vibe_tags = ['Nature'],
      ideal_partners = ['Solo', 'Couple', 'Friends', 'Family'],
      budget_tier = 'mid',
      requires_own_vehicle = false,
      road_accessibility = 'easy',
      best_time_of_day = 'any',
      crowd_level = 'medium',
      popularity_score = 7.5,
      is_active = true
    } = req.body;

    if (!name || !province || !district || latitude === undefined || longitude === undefined) {
      return res.status(400).json({
        success: false,
        message: 'Name, province, district, latitude, and longitude are required.'
      });
    }

    const latNum = Number(latitude);
    const lngNum = Number(longitude);
    if (!Number.isFinite(latNum) || !Number.isFinite(lngNum)) {
      return res.status(400).json({
        success: false,
        message: 'Latitude and longitude must be valid numbers.'
      });
    }

    const durationVal = Math.max(15, parseInt(estimated_duration_mins, 10) || 90);
    const insertPayload = {
      name: name.trim(),
      city: (city || district).trim(),
      province: province.trim(),
      district: district.trim(),
      category: category.trim(),
      description: description ? String(description).trim() : '',
      latitude: latNum,
      longitude: lngNum,
      estimated_time_spent_mins: durationVal,
      estimated_duration_mins: durationVal,
      entry_fee_usd: Math.max(0, Number(entry_fee_usd) || 0),
      image_url: image_url ? String(image_url).trim() : '',
      rating: Math.min(5, Math.max(1, Number(rating) || 4.5)),
      vibe_tags: JSON.stringify(parseJsonArray(vibe_tags)),
      ideal_partners: JSON.stringify(parseJsonArray(ideal_partners)),
      budget_tier,
      requires_own_vehicle: Boolean(requires_own_vehicle),
      road_accessibility,
      best_time_of_day,
      crowd_level,
      popularity_score: Math.min(10, Math.max(0, Number(popularity_score) || 7.5)),
      is_active: Boolean(is_active)
    };

    const [insertedId] = await knex('tourist_places').insert(insertPayload);
    const created = await knex('tourist_places').where('id', insertedId).first();

    return res.status(201).json({
      success: true,
      message: 'Visiting location created successfully',
      data: formatLocationRow(created)
    });
  } catch (err) {
    console.error('❌ [AdminLocations CREATE Error]:', err);
    return res.status(500).json({
      success: false,
      message: 'Failed to create visiting location',
      error: err.message
    });
  }
};

/**
 * PUT /api/admin/locations/:id
 * Updates an existing location's details, coordinates, or ML features.
 */
exports.updateLocation = async (req, res) => {
  try {
    const locationId = parseInt(req.params.id, 10);
    if (!locationId) {
      return res.status(400).json({ success: false, message: 'Invalid location ID.' });
    }

    const existing = await knex('tourist_places').where('id', locationId).first();
    if (!existing) {
      return res.status(404).json({ success: false, message: 'Visiting location not found.' });
    }

    const body = req.body;
    const durationVal =
      body.estimated_duration_mins !== undefined
        ? Math.max(15, parseInt(body.estimated_duration_mins, 10) || 90)
        : undefined;

    const updatePayload = {};
    if (body.name !== undefined) updatePayload.name = String(body.name).trim();
    if (body.province !== undefined) updatePayload.province = String(body.province).trim();
    if (body.district !== undefined) {
      updatePayload.district = String(body.district).trim();
      if (body.city === undefined) updatePayload.city = String(body.district).trim();
    }
    if (body.city !== undefined) updatePayload.city = String(body.city).trim();
    if (body.category !== undefined) updatePayload.category = String(body.category).trim();
    if (body.description !== undefined) updatePayload.description = String(body.description).trim();
    if (body.latitude !== undefined) updatePayload.latitude = Number(body.latitude);
    if (body.longitude !== undefined) updatePayload.longitude = Number(body.longitude);
    if (durationVal !== undefined) {
      updatePayload.estimated_duration_mins = durationVal;
      updatePayload.estimated_time_spent_mins = durationVal;
    }
    if (body.entry_fee_usd !== undefined) updatePayload.entry_fee_usd = Math.max(0, Number(body.entry_fee_usd) || 0);
    if (body.image_url !== undefined) updatePayload.image_url = String(body.image_url).trim();
    if (body.rating !== undefined) updatePayload.rating = Math.min(5, Math.max(1, Number(body.rating) || 4.5));
    if (body.vibe_tags !== undefined) updatePayload.vibe_tags = JSON.stringify(parseJsonArray(body.vibe_tags));
    if (body.ideal_partners !== undefined) updatePayload.ideal_partners = JSON.stringify(parseJsonArray(body.ideal_partners));
    if (body.budget_tier !== undefined) updatePayload.budget_tier = body.budget_tier;
    if (body.requires_own_vehicle !== undefined) updatePayload.requires_own_vehicle = Boolean(body.requires_own_vehicle);
    if (body.road_accessibility !== undefined) updatePayload.road_accessibility = body.road_accessibility;
    if (body.best_time_of_day !== undefined) updatePayload.best_time_of_day = body.best_time_of_day;
    if (body.crowd_level !== undefined) updatePayload.crowd_level = body.crowd_level;
    if (body.popularity_score !== undefined) updatePayload.popularity_score = Math.min(10, Math.max(0, Number(body.popularity_score) || 7.5));
    if (body.is_active !== undefined) updatePayload.is_active = Boolean(body.is_active);

    await knex('tourist_places').where('id', locationId).update(updatePayload);
    const updated = await knex('tourist_places').where('id', locationId).first();

    return res.status(200).json({
      success: true,
      message: 'Visiting location updated successfully',
      data: formatLocationRow(updated)
    });
  } catch (err) {
    console.error('❌ [AdminLocations UPDATE Error]:', err);
    return res.status(500).json({
      success: false,
      message: 'Failed to update visiting location',
      error: err.message
    });
  }
};

/**
 * DELETE /api/admin/locations/:id
 * Soft-deletes a location (is_active = false) or hard deletes when ?hard=true.
 */
exports.deleteLocation = async (req, res) => {
  try {
    const locationId = parseInt(req.params.id, 10);
    if (!locationId) {
      return res.status(400).json({ success: false, message: 'Invalid location ID.' });
    }

    const existing = await knex('tourist_places').where('id', locationId).first();
    if (!existing) {
      return res.status(404).json({ success: false, message: 'Visiting location not found.' });
    }

    if (req.query.hard === 'true') {
      await knex('tourist_places').where('id', locationId).del();
    } else {
      await knex('tourist_places').where('id', locationId).update({ is_active: false });
    }

    return res.status(200).json({
      success: true,
      message: 'Visiting location removed successfully'
    });
  } catch (err) {
    console.error('❌ [AdminLocations DELETE Error]:', err);
    return res.status(500).json({
      success: false,
      message: 'Failed to delete visiting location',
      error: err.message
    });
  }
};

/**
 * GET /api/admin/locations/export
 * Exports active locations as clean JSON or CSV (?format=csv) for ML training.
 */
exports.exportMLDataset = async (req, res) => {
  try {
    const { format = 'csv', province, district, category } = req.query;

    let query = knex('tourist_places').select('*');
    query = applyLocationFilters(query, { province, district, category });
    const rows = await query.orderBy('id', 'asc');
    const formatted = rows.map(formatLocationRow);

    if (String(format).toLowerCase() === 'json') {
      return res.status(200).json({
        success: true,
        count: formatted.length,
        data: formatted
      });
    }

    const headers = [
      'id', 'name', 'province', 'district', 'city', 'category',
      'latitude', 'longitude', 'estimated_duration_mins', 'entry_fee_usd',
      'rating', 'vibe_tags', 'ideal_partners', 'budget_tier',
      'requires_own_vehicle', 'road_accessibility', 'best_time_of_day',
      'crowd_level', 'popularity_score'
    ];

    const escapeCsv = (v) => {
      const str = Array.isArray(v) ? v.join('|') : String(v ?? '');
      if (str.includes(',') || str.includes('"') || str.includes('\n')) {
        return `"${str.replace(/"/g, '""')}"`;
      }
      return str;
    };

    const csvLines = [
      headers.join(','),
      ...formatted.map(row => headers.map(h => escapeCsv(row[h])).join(','))
    ];

    res.setHeader('Content-Type', 'text/csv; charset=utf-8');
    res.setHeader('Content-Disposition', 'attachment; filename="srilanka_ml_locations.csv"');
    return res.status(200).send(csvLines.join('\n'));
  } catch (err) {
    console.error('❌ [AdminLocations EXPORT Error]:', err);
    return res.status(500).json({
      success: false,
      message: 'Failed to export ML dataset',
      error: err.message
    });
  }
};
