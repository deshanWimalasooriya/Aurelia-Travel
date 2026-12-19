import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import api from '../services/api';
import { Calendar, Star, X, Ticket } from 'lucide-react';
import BookingCard from '../components/ui/BookingCard';
import './styles/my-bookings.css';

const MyBookings = () => {
    const navigate = useNavigate();
    const [bookings, setBookings] = useState([]);
    const [loading, setLoading] = useState(true);

    // Review Modal States
    const [showReviewModal, setShowReviewModal] = useState(false);
    const [reviewTarget, setReviewTarget] = useState(null); 
    const [reviewForm, setReviewForm] = useState({ rating: 5, title: '', comment: '' });

    useEffect(() => {
        const fetchBookings = async () => {
            try {
                setLoading(true);
                const response = await api.get('/bookings/my-bookings');
                let data = [];
                if (Array.isArray(response.data)) data = response.data;
                else if (response.data && Array.isArray(response.data.data)) data = response.data.data;
                setBookings(data);
            } catch (err) {
                console.error("Failed to fetch bookings:", err);
            } finally {
                setLoading(false);
            }
        };
        fetchBookings();
    }, []);

    const handleCancelled = (id) =>
        setBookings(prev => prev.map(b => (b.id === id ? { ...b, status: 'cancelled', can_cancel: false } : b)));

    const handleOpenReview = (booking) => {
        const targetHotelId = booking.hotel?.id || booking.hotel_id;
        const targetHotelName = booking.hotel?.name || booking.hotel_name || "Hotel";
        if (!targetHotelId) {
            alert("Unable to load hotel details for this review."); return;
        }
        setReviewTarget({ bookingId: booking.id, hotelId: targetHotelId, hotelName: targetHotelName });
        setReviewForm({ rating: 5, title: '', comment: '' });
        setShowReviewModal(true);
    };

    const handleSubmitReview = async (e) => {
        e.preventDefault();
        if (!reviewTarget?.hotelId) return;
        try {
            await api.post('/reviews', { ...reviewForm, booking_id: reviewTarget.bookingId, hotel_id: reviewTarget.hotelId });
            alert("Thank you for your review!");
            setShowReviewModal(false);
        } catch (err) { alert(err.response?.data?.message || "Failed to submit review."); }
    };

    return (
        <div className="my-bookings-page">
            <div className="container compact-container">
                <div className="page-header">
                    <h1 className="page-title"><Ticket size={28} className="icon-primary"/> Your Journeys</h1>
                    <p className="page-subtitle">View and manage your upcoming and past reservations.</p>
                </div>

                <div className="bookings-feed">
                    {loading ? (
                        <div className="loading-state">Loading your itineraries...</div>
                    ) : bookings.length === 0 ? (
                        <div className="empty-state-card">
                            <div className="empty-icon-bg"><Calendar size={40} className="icon-muted"/></div>
                            <h3>No upcoming trips</h3>
                            <p>You don't have any bookings yet. Start planning your next escape!</p>
                            <button className="btn-primary" onClick={() => navigate('/hotel-showcase')} style={{marginTop: '20px'}}>
                                Explore Hotels
                            </button>
                        </div>
                    ) : (
                        bookings.map(booking => (
                            <BookingCard key={booking.id} booking={booking} onReview={handleOpenReview} onCancelled={handleCancelled} />
                        ))
                    )}
                </div>
            </div>

            {/* REVIEW MODAL */}
            <AnimatePresence>
                {showReviewModal && (
                    <div className="modal-overlay" onClick={() => setShowReviewModal(false)}>
                        <motion.div className="modal-content" onClick={e => e.stopPropagation()} initial={{ scale: 0.95, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 0.95, opacity: 0 }}>
                            <div className="modal-header-row">
                                <h3>Review: {reviewTarget?.hotelName}</h3>
                                <button className="modal-close-icon" onClick={() => setShowReviewModal(false)}><X size={20}/></button>
                            </div>
                            <form onSubmit={handleSubmitReview} className="payment-modal-form">
                                <div className="form-group">
                                    <label>Your Rating</label>
                                    <div style={{display:'flex', gap:'5px', marginTop:'5px'}}>
                                        {[1,2,3,4,5].map(star => (
                                            <Star 
                                                key={star} size={32} 
                                                fill={star <= reviewForm.rating ? "#f59e0b" : "none"} 
                                                color={star <= reviewForm.rating ? "#f59e0b" : "var(--border-subtle)"}
                                                style={{cursor:'pointer', transition:'all 0.2s'}}
                                                onClick={() => setReviewForm({...reviewForm, rating: star})}
                                            />
                                        ))}
                                    </div>
                                </div>
                                <div className="form-group">
                                    <label>Summary</label>
                                    <input className="form-input" maxLength={150} placeholder="e.g., Amazing stay!" value={reviewForm.title} onChange={e => setReviewForm({...reviewForm, title: e.target.value})} required />
                                </div>
                                <div className="form-group">
                                    <label>Details</label>
                                    <textarea className="form-input" placeholder="Tell others about your experience..." rows="4" value={reviewForm.comment} onChange={e => setReviewForm({...reviewForm, comment: e.target.value})} required />
                                </div>
                                <button type="submit" className="btn-primary full-width" style={{marginTop:'20px'}}>Submit Review</button>
                            </form>
                        </motion.div>
                    </div>
                )}
            </AnimatePresence>
        </div>
    );
};

export default MyBookings;