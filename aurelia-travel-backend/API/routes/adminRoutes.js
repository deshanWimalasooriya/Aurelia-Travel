const express = require('express');
const router = express.Router();
const adminController = require('../controllers/adminController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');

// All Admin routes require 'admin' role
router.use(verifyToken, checkRole(ROLES.ADMIN));

router.get('/stats', adminController.getDashboardStats);
router.get('/bookings', adminController.getRecentBookings);
router.get('/analytics', adminController.getAnalyticsData);

// ✅ NEW ROUTE
router.get('/finance', adminController.getFinanceRecords);

module.exports = router;