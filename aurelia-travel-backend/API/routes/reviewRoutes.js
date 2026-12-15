const express = require('express');
const router = express.Router();
const reviewController = require('../controllers/reviewController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');

// Public: Read reviews for a hotel
router.get('/hotel/:hotelId', reviewController.getHotelReviews);

// Protected User: Write review
router.post('/', verifyToken, reviewController.addReview);

// ✅ NEW: Protected User: Read their own reviews
router.get('/mine', verifyToken, reviewController.getMyReviews);

// ✅ NEW: Manager Routes
router.get('/manager', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), reviewController.getManagerReviews);
router.put('/:id/reply', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), reviewController.replyToReview);

module.exports = router;