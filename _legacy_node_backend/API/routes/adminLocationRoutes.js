const express = require('express');
const router = express.Router();
const adminLocationController = require('../controllers/adminLocationController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');

// Protected Super Admin Location Routes (/api/admin/locations)
router.use(verifyToken);
router.use(checkRole('admin'));

// Export ML Dataset (CSV / JSON) - placed above /:id so 'export' isn't treated as an ID
router.get('/export', adminLocationController.exportMLDataset);

// CRUD & Filtered Queries
router.get('/', adminLocationController.getLocations);
router.post('/', adminLocationController.createLocation);
router.put('/:id', adminLocationController.updateLocation);
router.delete('/:id', adminLocationController.deleteLocation);

module.exports = router;
