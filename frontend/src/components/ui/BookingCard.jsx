import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import { BedDouble, Clock, CreditCard, MapPin, MessageSquare, Users, X } from 'lucide-react';
import api from '../../services/api';
import { countNights, formatDay, formatDeadline, paymentLabel } from '../../utils/bookingDisplay';

const FALLBACK_IMAGE = 'https://images.unsplash.com/photo-1566073771259-6a8506099945?w=600&q=80';

/** One of the guest's own bookings, with its cancel step. */
export default function BookingCard({ booking, onReview, onCancelled }) {
    const navigate = useNavigate();
    const [confirming, setConfirming] = useState(false);
    const nights = countNights(booking.check_in, booking.check_out);
    const guests = booking.guests || 1;
    const rooms = booking.room_count || 1;

    return (
        <div className="booking-ticket-card">
            <div className="btc-image">
                <img src={booking.hotel_image || FALLBACK_IMAGE} alt="" />
                <div className="btc-status-badge">{booking.status}</div>
            </div>

            <div className="btc-content">
                <div className="btc-header">
                    <div>
                        <h3 className="btc-hotel-name">{booking.hotel_name || 'Hotel Reservation'}</h3>
                        {booking.hotel_city && <span className="btc-location"><MapPin size={14}/> {booking.hotel_city}</span>}
                    </div>
                    <div className="btc-price-block">
                        <span className="price-label">Total Amount</span>
                        <span className="price-value">${Number(booking.total_price || 0).toLocaleString()}</span>
                    </div>
                </div>

                <div className="btc-room-info">
                    <span className="room-badge"><BedDouble size={14}/> {booking.room_name || 'Room'}{rooms > 1 ? ` × ${rooms}` : ''}</span>
                    <span className="guest-badge"><Users size={14}/> {guests} {guests === 1 ? 'Guest' : 'Guests'}</span>
                </div>

                <div className="btc-dates-row">
                    <div className="date-box"><span className="date-value">{formatDay(booking.check_in)}</span></div>
                    <span className="nights-pill"><Clock size={12}/> {nights} {nights === 1 ? 'Night' : 'Nights'}</span>
                    <div className="date-box"><span className="date-value">{formatDay(booking.check_out)}</span></div>
                </div>

                {booking.status === 'confirmed' && booking.cancel_until && (
                    <div className="btc-cancel-note">
                        {booking.can_cancel
                            ? `Free cancellation until ${formatDeadline(booking.cancel_until)}`
                            : 'The free cancellation period has ended. Contact the hotel to make changes.'}
                    </div>
                )}

                <div className="btc-footer">
                    <div className="payment-info">
                        <CreditCard size={14}/> Payment: <strong>{paymentLabel(booking)}</strong>
                    </div>
                    <div className="btc-actions">
                        {booking.can_cancel && (
                            <button className="btn-cancel-small" onClick={() => setConfirming(true)}>Cancel Booking</button>
                        )}
                        <button className="btn-ghost-small" onClick={() => navigate(`/hotel/${booking.hotel_id}`)}>View Hotel</button>
                        {(booking.status === 'completed' || booking.status === 'confirmed') && (
                            <button className="btn-primary-small" onClick={() => onReview(booking)}>
                                <MessageSquare size={14} /> Review
                            </button>
                        )}
                    </div>
                </div>
            </div>

            {confirming && (
                <CancelDialog booking={booking} onClose={() => setConfirming(false)} onCancelled={onCancelled} />
            )}
        </div>
    );
}

function CancelDialog({ booking, onClose, onCancelled }) {
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');

    useEffect(() => {
        const onKey = (e) => { if (e.key === 'Escape' && !busy) onClose(); };
        document.addEventListener('keydown', onKey);
        return () => document.removeEventListener('keydown', onKey);
    }, [busy, onClose]);

    const handleCancel = async () => {
        setBusy(true);
        setError('');
        try {
            await api.delete(`/bookings/${booking.id}`);
            onClose();
            onCancelled(booking.id);
        } catch (err) {
            setError(err.response?.data?.message || "We couldn't cancel this booking. Please try again.");
            setBusy(false);
        }
    };

    // Rendered on <body>: the profile page animates its sections, which would trap "position: fixed".
    return createPortal(
        <div className="modal-overlay" onClick={() => { if (!busy) onClose(); }}>
            <div className="modal-content" role="alertdialog" aria-modal="true" aria-labelledby="cancel-title"
                aria-describedby="cancel-text" onClick={(e) => e.stopPropagation()}>
                <div className="modal-header-row">
                    <h3 id="cancel-title">Cancel this booking?</h3>
                    <button className="modal-close-icon" aria-label="Close" onClick={onClose} disabled={busy}><X size={20}/></button>
                </div>
                <p id="cancel-text">
                    <strong>{booking.hotel_name}</strong>, {formatDay(booking.check_in)} to {formatDay(booking.check_out)}
                    {booking.booking_reference ? ` (${booking.booking_reference})` : ''}. Your room will be released
                    and this can&apos;t be undone.
                </p>
                {error && <p className="btc-cancel-error" role="alert">{error}</p>}
                <div className="btc-cancel-actions">
                    <button className="btn-keep" onClick={onClose} disabled={busy} autoFocus>Keep Booking</button>
                    <button className="btn-cancel-confirm" onClick={handleCancel} disabled={busy}>
                        {busy ? 'Cancelling...' : 'Yes, Cancel Booking'}
                    </button>
                </div>
            </div>
        </div>,
        document.body
    );
}
