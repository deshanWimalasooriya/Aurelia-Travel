import { useState, useEffect } from 'react';
import api from '../../services/api';
import { errorMessage } from '../../services/uploadImages';
import { Star, MessageSquare, Reply, Loader2 } from 'lucide-react';
import './styles/manager-reviews.css';

const ManagerReviews = () => {
    const [reviews, setReviews] = useState([]);
    const [loading, setLoading] = useState(true);
    const [replyingTo, setReplyingTo] = useState(null); 
    const [replyText, setReplyText] = useState("");

    const [loadError, setLoadError] = useState(false);
    const [posting, setPosting] = useState(false);

    const fetchReviews = async () => {
        try {
            const res = await api.get('/reviews/manager');
            setReviews(Array.isArray(res.data?.data) ? res.data.data : []);
            setLoadError(false);
        } catch (err) {
            console.error("Failed to load reviews", err);
            setLoadError(true);
        }
        finally { setLoading(false); }
    };

    useEffect(() => { fetchReviews(); }, []);

    const openReply = (review) => {
        setReplyText(review.hotel_response || "");
        setReplyingTo(review.id);
    };

    const handleSubmitReply = async (reviewId) => {
        if (!replyText.trim()) return;
        setPosting(true);
        try {
            const res = await api.put(`/reviews/${reviewId}/reply`, { reply: replyText });
            setReviews(prev => prev.map(r => r.id === reviewId ? res.data.data : r));
            setReplyingTo(null); setReplyText("");
        } catch (err) { alert(errorMessage(err, "Could not post your reply. Please try again.")); }
        finally { setPosting(false); }
    };

    if (loading) return <div className="loading-state"><Loader2 className="animate-spin"/> Loading feedback...</div>;

    return (
        <div className="mr-page fade-in">
            <div className="mr-header">
                <h1>Guest Reviews</h1>
                <p>Manage feedback across all your properties.</p>
            </div>

            <div className="mr-grid">
                {loadError ? (
                    <div className="empty-state-cell">
                        Could not load your reviews. <button className="btn-ghost" onClick={fetchReviews}>Try again</button>
                    </div>
                ) : reviews.length === 0 ? (
                    <div className="empty-state-cell">No reviews received yet.</div>
                ) : (
                    reviews.map((review) => (
                        <div key={review.id} className="mr-card">
                            <div className="mr-card-top">
                                <div className="mr-user-info">
                                    <div className="mr-avatar">
                                        {(review.guest_name || 'G').charAt(0).toUpperCase()}
                                    </div>
                                    <div>
                                        <h4 className="mr-name">{review.guest_name || 'Guest'}</h4>
                                        <span className="mr-stay">Stayed at <strong>{review.hotel_name}</strong></span>
                                    </div>
                                </div>
                                <div className="mr-rating-pill">
                                    <span className="mr-rating-num">{review.rating}</span> <Star size={14} fill="currentColor"/>
                                </div>
                            </div>

                            <div className="mr-content">
                                {review.title && <h5>{review.title}</h5>}
                                {review.comment && <p>"{review.comment}"</p>}
                                <span className="mr-date">{new Date(review.created_at).toLocaleDateString()}</span>
                            </div>

                            {review.hotel_response && replyingTo !== review.id && (
                                <div className="mr-response">
                                    <div className="mr-response-label"><Reply size={14}/> Response from Property</div>
                                    <p>{review.hotel_response}</p>
                                </div>
                            )}

                            <div className="mr-action-area">
                                {replyingTo === review.id ? (
                                    <div className="mr-reply-box">
                                        <textarea
                                            aria-label="Your reply"
                                            placeholder="Write a professional response. Everyone can read it on your hotel page."
                                            maxLength={2000}
                                            value={replyText}
                                            onChange={(e) => setReplyText(e.target.value)}
                                        />
                                        <div className="mr-reply-btns">
                                            <button className="btn-ghost" onClick={() => setReplyingTo(null)}>Cancel</button>
                                            <button className="btn-primary-compact" disabled={posting || !replyText.trim()} onClick={() => handleSubmitReply(review.id)}>
                                                {review.hotel_response ? 'Save Reply' : 'Post Reply'}
                                            </button>
                                        </div>
                                    </div>
                                ) : (
                                    <button className="btn-ghost" onClick={() => openReply(review)}>
                                        <MessageSquare size={16}/> {review.hotel_response ? 'Edit Reply' : 'Reply to Guest'}
                                    </button>
                                )}
                            </div>
                        </div>
                    ))
                )}
            </div>
        </div>
    );
};
export default ManagerReviews;