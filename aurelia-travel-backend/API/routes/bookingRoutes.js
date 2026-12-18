const express = require('express');
const router = express.Router();
const bookingController = require('../controllers/bookingController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { bookingLimiter } = require('../middleware/rateLimiter');

// GUEST ROUTES (no login). BUG-02: these must not sit behind verifyToken.
// A guest booking is always unowned (user_id NULL), even if a session cookie is
// present; confirming it needs the single-use cookie issued at creation (SEC-09).
const asGuest = (req, res, next) => { req.user = undefined; next(); };
router.post('/guest', bookingLimiter, asGuest, bookingController.createBooking);
router.put('/guest/:id/confirm', bookingLimiter, bookingController.confirmGuestBooking);

// 1. CONSUMER ROUTES
router.get('/my-bookings', verifyToken, bookingController.getMyBookings);
router.post('/', verifyToken, bookingLimiter, bookingController.createBooking);
router.put('/:id/confirm', verifyToken, bookingController.confirmUserBooking);



// 2. MANAGER ROUTES
router.get('/manager/all', verifyToken, checkRole('admin', 'hotel_manager'), bookingController.getManagerBookings);
router.put('/:id/status', verifyToken, checkRole('admin', 'hotel_manager'), bookingController.updateBookingStatus);

// 3. ADMIN / GENERIC
router.get('/', verifyToken, checkRole('admin'), bookingController.getAllBookings);
router.get('/:id', verifyToken, bookingController.getBookingById);
router.delete('/:id', verifyToken, checkRole('admin'), bookingController.deleteBooking);
router.get('/hotel/:hotelId', verifyToken, checkRole('admin', 'hotel_manager'), bookingController.getBookingsByHotelId);

module.exports = router;