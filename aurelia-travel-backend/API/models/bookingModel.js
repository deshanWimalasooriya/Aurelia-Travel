const crypto = require('crypto');
const knex = require('../../config/db');

// Booking reference, e.g. "BKG-8X92KQ". Crypto-random so references aren't guessable.
const REF_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const generateReference = () =>
    'BKG-' + Array.from(crypto.randomBytes(8), (b) => REF_ALPHABET[b % REF_ALPHABET.length]).join('');

// An error whose message is safe to show the client.
const clientError = (status, message) => Object.assign(new Error(message), { status, expose: true });
exports.clientError = clientError;

// Columns that must never leave the server.
const withoutSecrets = (row) => {
    if (!row) return row;
    const { guest_token_hash, ...safe } = row; // eslint-disable-line no-unused-vars
    return safe;
};
const listWithoutSecrets = (rows) => rows.map(withoutSecrets);

// 1. CREATE BOOKING
// Reserves inventory with atomic conditional decrements, then inserts the booking,
// all in one transaction. Status and payment status are fixed here: a new booking is
// always 'pending' and unpaid until a real payment provider or the hotel confirms it.
exports.createBooking = async (bookingData) => {
    return knex.transaction(async (trx) => {
        const today = new Date().toISOString().slice(0, 10);
        if (bookingData.check_in < today) {
            throw clientError(400, 'Check-in date cannot be in the past.');
        }
        if (bookingData.check_out <= bookingData.check_in) {
            throw clientError(400, 'Check-out date must be after check-in date.');
        }

        const requestedQty = bookingData.room_count || 1;

        // STEP A: every night in [check_in, check_out) must exist and have stock
        const nights = await trx('room_availability')
            .where('room_id', bookingData.room_id)
            .where('date', '>=', bookingData.check_in)
            .where('date', '<', bookingData.check_out)
            .orderBy('date', 'asc');

        if (nights.length !== bookingData.number_of_nights) {
            throw clientError(409, 'Room is not available for these dates.');
        }
        if (nights.some((day) => day.is_blocked || day.available_quantity < requestedQty)) {
            throw clientError(409, 'Room is no longer available for these dates.');
        }

        // STEP B: atomic optimistic lock per night
        for (const day of nights) {
            const updatedRows = await trx('room_availability')
                .where('id', day.id)
                .where('available_quantity', '>=', requestedQty)
                .decrement('available_quantity', requestedQty);
            if (updatedRows === 0) {
                throw clientError(409, 'Someone just booked this room for one of these dates. Please try different dates.');
            }
        }

        // STEP C: insert (room_count is stored too)
        const reference = generateReference();
        const [bookingId] = await trx('bookings').insert({
            ...bookingData,
            booking_reference: reference,
            status: 'pending',
            payment_status: 'pending',
        });

        return { bookingId, reference };
    });
};

// 2. GET MY BOOKINGS (User Dashboard - Detailed)
exports.getDetailedBookingsByUserId = (userId) => {
    return knex('bookings')
        .join('hotels', 'bookings.hotel_id', 'hotels.id')
        .join('rooms', 'bookings.room_id', 'rooms.id')
        .select(
            'bookings.*',
            'hotels.name as hotel_name',
            'hotels.main_image as hotel_image', 
            'hotels.city as hotel_city',
            'rooms.title as room_title',
            'rooms.room_type'
        )
        .where('bookings.user_id', userId)
        .orderBy('bookings.check_in', 'desc')
        .then(listWithoutSecrets);
};

// 3. GET MANAGER BOOKINGS (Dashboard)
exports.getBookingsByManagerId = (managerId) => {
    return knex('bookings')
        .join('hotels', 'bookings.hotel_id', 'hotels.id')
        .join('rooms', 'bookings.room_id', 'rooms.id')
        // Left join: guest bookings have no user row but must still show up.
        .leftJoin('users', 'bookings.user_id', 'users.id')
        .select(
            'bookings.*',
            'hotels.name as hotel_name',
            'rooms.title as room_title',
            knex.raw("COALESCE(users.username, CONCAT_WS(' ', bookings.guest_first_name, bookings.guest_last_name)) as guest_name"),
            knex.raw('COALESCE(users.email, bookings.guest_email) as guest_email'),
            'users.profile_image as guest_image'
        )
        .where('hotels.manager_id', managerId)
        .orderBy('bookings.check_in', 'asc')
        .then(listWithoutSecrets);
};

// 4. GET SINGLE BOOKING (Detailed)
exports.getBookingById = (id) => {
    return knex('bookings')
        .join('hotels', 'bookings.hotel_id', 'hotels.id')
        .join('rooms', 'bookings.room_id', 'rooms.id')
        .select(
            'bookings.*',
            'hotels.name as hotel_name',
            'rooms.title as room_title',
            'hotels.manager_id' // Needed for permission check
        )
        .where('bookings.id', id)
        .first()
        .then(withoutSecrets);
};

// 5b. Atomic status transition: only succeeds if the booking is still in `from`.
// Returns true if this call made the change (so a double-submit can't apply twice).
exports.transitionStatus = async (id, from, to, extra = {}) => {
    const updated = await knex('bookings')
        .where({ id })
        .whereIn('status', Array.isArray(from) ? from : [from])
        .update({ status: to, ...extra, updated_at: knex.fn.now() });
    return updated === 1;
};

// Raw row (includes guest_token_hash); never send this to a client.
exports.getRawBookingById = (id) => knex('bookings').where({ id }).first();

// 6. ADMIN & HELPERS
exports.getAllBookings = () => knex('bookings').select('*').then(listWithoutSecrets);
exports.deleteBooking = (id) => knex('bookings').where({ id }).del();
exports.getBookingsByHotelId = (hotelId) => knex('bookings').where({ hotel_id: hotelId }).then(listWithoutSecrets);
