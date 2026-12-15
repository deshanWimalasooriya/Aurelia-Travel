const reviewModel = require('../models/reviewModel');
const hotelModel = require('../models/hotelModel'); 
const { sendNotification } = require('./notificationController');
const { canManageHotel } = require('../utils/ownership');

const MAX_TITLE = 150;
const MAX_TEXT = 2000;

// SEC-11: the hotel comes from the booking, the booking must be the caller's own
// finished stay, and the rating must be an integer 1-5.
exports.addReview = async (req, res) => {
    try {
        const userId = req.user.userId;
        const { booking_id, comment, title } = req.body || {};
        const rating = Number(req.body && req.body.rating);

        if (!booking_id) return res.status(400).json({ success: false, message: 'Booking ID required' });
        if (!Number.isInteger(rating) || rating < 1 || rating > 5) {
            return res.status(400).json({ success: false, message: 'Rating must be a whole number from 1 to 5' });
        }
        if ((title && String(title).length > MAX_TITLE) || (comment && String(comment).length > MAX_TEXT)) {
            return res.status(400).json({ success: false, message: 'Review is too long' });
        }

        // 1. Ownership + finished stay
        const stay = await reviewModel.getReviewableBooking(userId, booking_id);
        if (!stay) {
            return res.status(403).json({ success: false, message: 'You can only review your own completed stays.' });
        }

        // 2. Duplicate check
        if (await reviewModel.hasReview(userId, stay.id)) {
            return res.status(409).json({ success: false, message: 'You have already reviewed this stay.' });
        }

        // 3. Save, then recalculate the rating of the booking's hotel
        await reviewModel.create({
            user_id: userId,
            hotel_id: stay.hotel_id,
            booking_id: stay.id,
            rating,
            comment: comment ? String(comment) : null,
            title: title ? String(title) : null,
            is_approved: true,
        });
        await reviewModel.updateHotelRating(stay.hotel_id);

        res.status(201).json({ success: true, message: 'Review posted successfully' });

        // 4. Notify the manager (best-effort, after the response)
        try {
            const hotel = await hotelModel.getById(stay.hotel_id);
            if (hotel && hotel.manager_id) {
                await sendNotification(hotel.manager_id, 'New Guest Review',
                    `Received a ${rating}-star review for ${hotel.name}.`, 'info', '/admin/reviews');
            }
        } catch (notifyErr) {
            console.error('Review notification failed:', notifyErr);
        }
    } catch (err) {
        if (res.headersSent) return console.error('Review post-processing error:', err);
        console.error('addReview failed:', err);
        res.status(500).json({ success: false, message: 'Could not post review' });
    }
};

// ... (Keep your other existing functions: getHotelReviews, getManagerReviews, replyToReview) ...

exports.getHotelReviews = async (req, res) => {
    try {
        const reviews = await reviewModel.findByHotelId(req.params.hotelId);
        res.json({ success: true, data: reviews });
    } catch (err) {
        res.status(500).json({ success: false, error: err.message });
    }
};

// ✅ NEW: Manager Get Reviews
exports.getManagerReviews = async (req, res) => {
    try {
        const reviews = await reviewModel.findByManagerId(req.user.userId);
        res.json({ success: true, data: reviews });
    } catch (err) {
        res.status(500).json({ success: false, error: err.message });
    }
};

// Manager reply: only the reviewed hotel's manager, or an admin (SEC-11).
exports.replyToReview = async (req, res) => {
    try {
        const { id } = req.params;
        const reply = typeof (req.body && req.body.reply) === 'string' ? req.body.reply.trim() : '';
        if (!reply || reply.length > MAX_TEXT) {
            return res.status(400).json({ success: false, message: 'Reply must be 1 to 2000 characters' });
        }

        const review = await reviewModel.findById(id);
        if (!review) return res.status(404).json({ success: false, message: 'Review not found' });

        const hotel = await hotelModel.getById(review.hotel_id);
        if (!canManageHotel(req.user, hotel)) {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }

        await reviewModel.addReply(review.id, reply);
        res.json({ success: true, message: 'Reply posted' });
    } catch (err) {
        console.error('replyToReview failed:', err);
        res.status(500).json({ success: false, message: 'Could not post reply' });
    }
};

// Add this to API/controllers/reviewController.js

// ✅ NEW: Traveler Get Their Own Reviews
exports.getMyReviews = async (req, res) => {
    try {
        const userId = req.user.userId;
        const reviews = await reviewModel.findByUserId(userId);
        
        res.json({ success: true, data: reviews });
    } catch (err) {
        res.status(500).json({ success: false, error: err.message });
    }
};