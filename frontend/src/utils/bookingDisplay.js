const DAY_MS = 24 * 60 * 60 * 1000;

/** "2026-12-24" as that calendar day in every time zone (new Date() alone would read it as UTC). */
const parseDay = (value) => new Date(`${String(value).slice(0, 10)}T00:00:00`);

export const formatDay = (value) =>
    parseDay(value).toLocaleDateString('en-US', { weekday: 'short', month: 'short', day: 'numeric' });

export const countNights = (checkIn, checkOut) =>
    Math.max(1, Math.round((parseDay(checkOut) - parseDay(checkIn)) / DAY_MS)) || 1;

/** Hotels work in Sri Lanka time, so their deadlines are shown in it wherever the guest is. */
export const formatDeadline = (iso) =>
    new Date(iso).toLocaleString('en-GB', {
        timeZone: 'Asia/Colombo', day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
    }) + ' (Sri Lanka time)';

export const paymentLabel = (booking) => {
    if (booking.payment_status) return booking.payment_status;
    if (booking.status === 'cancelled' || booking.status === 'expired') return 'None due';
    return booking.payment_method === 'arrival' ? 'Pay at the hotel' : 'Not paid yet';
};
