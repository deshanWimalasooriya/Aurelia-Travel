const bookingModel = require('../models/bookingModel');
const roomModel = require('../models/roomModel');
const hotelModel = require('../models/hotelModel');
const platformModel = require('../models/platformModel');
const crypto = require('crypto');
const config = require('../../config/env');
const { canManageHotel } = require('../utils/ownership');

// Import the helper
const { sendNotification } = require('./notificationController');

// --- helpers -------------------------------------------------------------

const DAY_MS = 24 * 60 * 60 * 1000;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PAYMENT_METHODS = ['card', 'arrival'];
const MAX_ROOMS_PER_BOOKING = 10;
const MAX_NIGHTS = 60;
const GUEST_COOKIE_MAX_AGE = 24 * 60 * 60 * 1000;

const hashToken = (token) => crypto.createHash('sha256').update(String(token)).digest('hex');
const guestCookieName = (bookingId) => `guest_booking_${bookingId}`;
const guestCookieOptions = () => ({
    httpOnly: true,
    secure: config.isProd,
    sameSite: 'lax',
    path: '/api/bookings/guest',
});

const parseIsoDate = (value) => {
    if (typeof value !== 'string' || !ISO_DATE.test(value)) return null;
    const d = new Date(`${value}T00:00:00Z`);
    return Number.isNaN(d.getTime()) || d.toISOString().slice(0, 10) !== value ? null : d;
};

const intInRange = (value, min, max, fallback) => {
    if (value === undefined || value === null || value === '') return fallback;
    const n = Number(value);
    return Number.isInteger(n) && n >= min && n <= max ? n : NaN;
};

const shortText = (value, max) =>
    value === undefined || value === null ? null : String(value).trim().slice(0, max) || null;

// 1. CREATE BOOKING (logged-in user, or guest via /guest)
// SEC-03: status, payment status and price are decided here, never by the client.
// No payment provider is integrated yet, so every booking starts pending/unpaid.
exports.createBooking = async (req, res) => {
    const isGuest = !req.user;
    try {
        const userId = isGuest ? null : req.user.userId;
        const b = req.body || {};

        // A. Validation
        const checkIn = parseIsoDate(b.check_in);
        const checkOut = parseIsoDate(b.check_out);
        if (!b.room_id || !checkIn || !checkOut) {
            return res.status(400).json({ success: false, message: 'room_id, check_in and check_out (YYYY-MM-DD) are required' });
        }
        const nights = Math.round((checkOut - checkIn) / DAY_MS);
        if (nights < 1 || nights > MAX_NIGHTS) {
            return res.status(400).json({ success: false, message: 'Check-out must be 1 to 60 nights after check-in' });
        }
        const qty = intInRange(b.room_count, 1, MAX_ROOMS_PER_BOOKING, 1);
        const adults = intInRange(b.adults, 1, 50, 1);
        const children = intInRange(b.children, 0, 50, 0);
        if ([qty, adults, children].some(Number.isNaN)) {
            return res.status(400).json({ success: false, message: 'Invalid room count or guest numbers' });
        }
        const paymentMethod = PAYMENT_METHODS.includes(b.payment_provider) ? b.payment_provider : 'arrival';

        const guest = {
            guest_first_name: shortText(b.guest_first_name, 100),
            guest_last_name: shortText(b.guest_last_name, 100),
            guest_email: shortText(b.guest_email, 255),
            guest_country: shortText(b.guest_country, 100),
            guest_phone: shortText(b.guest_phone, 50),
            arrival_time: shortText(b.arrival_time, 50),
            special_requests: shortText(b.special_requests, 1000),
        };
        if (guest.guest_email && !EMAIL.test(guest.guest_email)) {
            return res.status(400).json({ success: false, message: 'Invalid email address' });
        }
        if (isGuest && (!guest.guest_first_name || !guest.guest_last_name || !guest.guest_email)) {
            return res.status(400).json({ success: false, message: 'Name and email are required for guest bookings' });
        }

        // B. Fetch room and hotel; only live listings can be booked
        const room = await roomModel.getRoomById(b.room_id);
        const hotel = room ? await hotelModel.getById(room.hotel_id) : null;
        if (!room || !hotel || room.is_active === 0 || room.is_active === false || !hotel.is_active) {
            return res.status(404).json({ success: false, message: 'Room not found' });
        }

        // C. Price on the server (client total_price is ignored)
        const totalPrice = Number(room.base_price_per_night) * nights * qty;
        const settings = await platformModel.getSettings();
        const globalRate = settings && settings.commission_rate ? Number(settings.commission_rate) : 5;
        const lockedCommission = totalPrice * (globalRate / 100);

        const guestToken = isGuest ? crypto.randomBytes(32).toString('base64url') : null;

        const bookingData = {
            user_id: userId,
            hotel_id: room.hotel_id,
            room_id: room.id,
            room_count: qty,
            check_in: b.check_in,
            check_out: b.check_out,
            number_of_nights: nights,
            adults,
            children,
            room_price: totalPrice,
            tax_amount: 0,
            service_charge: 0,
            total_price: totalPrice,
            commission: lockedCommission,
            payment_method: paymentMethod,
            guest_token_hash: guestToken ? hashToken(guestToken) : null,
            ...guest,
        };

        // D. Reserve inventory and insert, in one transaction
        const result = await bookingModel.createBooking(bookingData);

        if (guestToken) {
            res.cookie(guestCookieName(result.bookingId), guestToken, { ...guestCookieOptions(), maxAge: GUEST_COOKIE_MAX_AGE });
        }
        res.status(201).json({
            success: true,
            message: 'Booking process initiated!',
            bookingId: result.bookingId,
            reference: result.reference,
        });

        // E. Notifications are best-effort; the response has already been sent.
        try {
            if (userId) {
                await sendNotification(userId, 'Booking Status',
                    `Your booking process for ${room.title || 'the hotel'} has started.`, 'success', '/profile');
            }
            if (hotel.manager_id) {
                await sendNotification(hotel.manager_id, 'New Reservation',
                    `You have a new booking request for ${room.title}.`, 'info', '/admin/bookings');
            }
        } catch (notifyErr) {
            console.error('Booking notification failed:', notifyErr);
        }
    } catch (err) {
        if (res.headersSent) return console.error('Booking post-processing error:', err);
        if (err.expose) return res.status(err.status).json({ success: false, message: err.message });
        console.error('Booking Error:', err);
        res.status(500).json({ success: false, message: 'Could not create booking' });
    }
};

// 2. GET MY BOOKINGS (Consumer)
exports.getMyBookings = async (req, res) => {
    try {
        const bookings = await bookingModel.getDetailedBookingsByUserId(req.user.userId);
        
        // Format for frontend
        const formatted = bookings.map(b => ({
            id: b.id,
            reference: b.booking_reference,
            checkIn: b.check_in,
            checkOut: b.check_out,
            totalPrice: b.total_price,
            status: b.status,
            hotel: { 
                id: b.hotel_id,  
                name: b.hotel_name, 
                image: b.hotel_image, 
                city: b.hotel_city 
            },
            room: { title: b.room_title, type: b.room_type }
        }));

        res.json({ success: true, data: formatted });
    } catch (err) {
        res.status(500).json({ success: false, error: err.message });
    }
};
// 3. MANAGER DASHBOARD: Get Reservations
exports.getManagerBookings = async (req, res) => {
    try {
        const bookings = await bookingModel.getBookingsByManagerId(req.user.userId);
        res.json({ success: true, data: bookings });
    } catch (err) {
        res.status(500).json({ success: false, error: err.message });
    }
};

// 4. MANAGER ACTION: approve / cancel / complete
// Only these transitions exist; anything else is rejected (no client-chosen status).
const MANAGER_TRANSITIONS = {
    confirmed: ['pending'],
    cancelled: ['pending', 'confirmed'],
    completed: ['confirmed'],
};

exports.updateBookingStatus = async (req, res) => {
    try {
        const { id } = req.params;
        const { status } = req.body || {};
        if (!Object.prototype.hasOwnProperty.call(MANAGER_TRANSITIONS, status)) {
            return res.status(400).json({ success: false, message: 'Invalid status' });
        }

        const booking = await bookingModel.getBookingById(id);
        if (!booking) return res.status(404).json({ success: false, message: 'Booking not found' });

        const hotel = await hotelModel.getById(booking.hotel_id);
        if (!canManageHotel(req.user, hotel)) {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }

        const changed = await bookingModel.transitionStatus(id, MANAGER_TRANSITIONS[status], status);
        if (!changed) {
            return res.status(409).json({ success: false, message: `Cannot change a ${booking.status} booking to ${status}` });
        }
        const updated = await bookingModel.getBookingById(id);
        res.json({ success: true, message: `Status updated to ${status}`, data: updated });
    } catch (err) {
        console.error('updateBookingStatus failed:', err);
        res.status(500).json({ success: false, message: 'Could not update booking' });
    }
};

// 5. GENERIC / ADMIN
exports.getAllBookings = async (req, res) => {
    try { const bookings = await bookingModel.getAllBookings(); res.json(bookings); }
    catch (err) { res.status(500).json({ error: err.message }); }
};

exports.getBookingById = async (req, res) => {
    try {
        const bookingId = req.params.id;
        const userId = req.user.userId; // Extracted from the JWT token

        const booking = await bookingModel.getBookingById(bookingId);

        if (!booking) {
            return res.status(404).json({ message: 'Booking not found' });
        }

        // SECURITY FIX: Check if the logged-in user owns this booking
        // OR if the user is an admin (assuming you have an 'admin' role check)
        if (booking.user_id !== userId && req.user.role !== 'admin') {
            return res.status(403).json({ message: 'Access denied: You do not own this booking' });
        }

        res.json(booking);
    } catch (err) {
        console.error(err);
        res.status(500).json({ error: 'Server error fetching booking' });
    }
};

exports.deleteBooking = async (req, res) => {
    try { await bookingModel.deleteBooking(req.params.id); res.json({ message: "Deleted" }); }
    catch (err) { res.status(500).json({ error: err.message }); }
};

// Preserved for compatibility if needed
exports.getBookingsByHotelId = async (req, res) => {
    try {
        // SEC-12: only the hotel's manager (or an admin) may list its bookings.
        const hotel = await hotelModel.getById(req.params.hotelId);
        if (!hotel) return res.status(404).json({ success: false, message: 'Hotel not found' });
        if (!canManageHotel(req.user, hotel)) {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }
        const bookings = await bookingModel.getBookingsByHotelId(hotel.id);
        res.json(bookings);
    } catch (err) {
        console.error('getBookingsByHotelId failed:', err);
        res.status(500).json({ success: false, message: 'Could not load bookings' });
    }
};

// Guest confirm (SEC-09): needs the single-use token cookie set when the guest
// created the booking. Without it, or for a booking that belongs to a user, 403.
exports.confirmGuestBooking = async (req, res) => {
    const { id } = req.params;
    try {
        const token = req.cookies && req.cookies[guestCookieName(id)];
        const booking = token ? await bookingModel.getRawBookingById(id) : null;

        const valid = booking && booking.user_id === null && booking.guest_token_hash &&
            crypto.timingSafeEqual(Buffer.from(booking.guest_token_hash), Buffer.from(hashToken(token)));
        if (!valid) {
            return res.status(403).json({ success: false, message: 'This booking cannot be confirmed from this browser' });
        }

        const changed = await bookingModel.transitionStatus(id, 'pending', 'confirmed', { guest_token_hash: null });
        res.clearCookie(guestCookieName(id), guestCookieOptions());
        if (!changed) return res.status(409).json({ success: false, message: 'Booking is no longer pending' });

        res.json({ success: true, message: 'Guest Booking confirmed!' });
    } catch (err) {
        console.error('confirmGuestBooking failed:', err);
        res.status(500).json({ success: false, message: 'Could not confirm booking' });
    }
};

// Logged-in confirm: the owner moves their own pending booking to confirmed.
// ('completed' means the stay is over; only the hotel sets that.)
exports.confirmUserBooking = async (req, res) => {
    try {
        const { id } = req.params;
        const booking = await bookingModel.getBookingById(id);
        if (!booking) return res.status(404).json({ success: false, message: 'Booking not found' });
        if (String(booking.user_id) !== String(req.user.userId)) {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }
        const changed = await bookingModel.transitionStatus(id, 'pending', 'confirmed');
        if (!changed) return res.status(409).json({ success: false, message: 'Booking is no longer pending' });

        const updated = await bookingModel.getBookingById(id);
        res.json({ success: true, message: 'Booking confirmed!', data: updated });
    } catch (err) {
        console.error('confirmUserBooking failed:', err);
        res.status(500).json({ success: false, message: 'Could not confirm booking' });
    }
};
