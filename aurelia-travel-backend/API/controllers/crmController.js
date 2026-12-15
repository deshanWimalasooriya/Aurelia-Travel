const complaintModel = require('../models/complaintModel');
const hotelModel = require('../models/hotelModel');
const bookingModel = require('../models/bookingModel');
const { sendNotification } = require('./notificationController');
const { canManageHotel } = require('../utils/ownership');

const TICKET_TYPES = ['complaint', 'suggestion', 'inquiry', 'praise'];
const RESOLVE_STATUSES = ['in_progress', 'resolved', 'closed'];
const text = (v, max) => (typeof v === 'string' && v.trim() ? v.trim().slice(0, max) : null);

// The manager dashboard has no support page yet, so notifications open the dashboard.
const MANAGER_SUPPORT_LINK = '/admin';

// 1. USER: Create Complaint/Suggestion
exports.createTicket = async (req, res) => {
    try {
        const userId = req.user.userId;
        const { hotel_id, type, booking_id } = req.body || {};
        const subject = text(req.body && req.body.subject, 255);
        const description = text(req.body && req.body.description, 5000);

        if (!hotel_id || !subject || !description || !TICKET_TYPES.includes(type)) {
            return res.status(400).json({ success: false, message: 'hotel_id, type, subject and description are required' });
        }

        const hotel = await hotelModel.getById(hotel_id);
        if (!hotel) return res.status(404).json({ success: false, message: 'Hotel not found' });

        // A linked booking must be the caller's own booking at this hotel.
        let linkedBooking = null;
        if (booking_id) {
            linkedBooking = await bookingModel.getBookingById(booking_id);
            if (!linkedBooking || String(linkedBooking.user_id) !== String(userId) || String(linkedBooking.hotel_id) !== String(hotel.id)) {
                return res.status(400).json({ success: false, message: 'Invalid booking for this hotel' });
            }
        }

        const newTicket = await complaintModel.create({
            user_id: userId,
            hotel_id: hotel.id,
            booking_id: linkedBooking ? linkedBooking.id : null,
            type,
            subject,
            description,
            priority: 'normal'
        });

        res.status(201).json({ success: true, message: 'Ticket created', data: newTicket });

        if (hotel.manager_id) {
            sendNotification(hotel.manager_id, 'New Support Ticket', `User submitted a ticket: ${subject}`, 'warning', MANAGER_SUPPORT_LINK)
                .catch((e) => console.error('Ticket notification failed:', e));
        }
    } catch (err) {
        if (res.headersSent) return console.error('createTicket post-processing error:', err);
        console.error('createTicket failed:', err);
        res.status(500).json({ success: false, message: 'Could not create ticket' });
    }
};

// 2. USER: Get My History
exports.getMyTickets = async (req, res) => {
    try {
        const tickets = await complaintModel.findByUserId(req.user.userId);
        res.json({ success: true, data: tickets });
    } catch (err) {
        console.error('Support list failed:', err);
        res.status(500).json({ success: false, message: 'Could not load tickets' });
    }
};

// 3. MANAGER: Get Hotel Complaints
exports.getManagerTickets = async (req, res) => {
    try {
        const tickets = await complaintModel.findByManagerId(req.user.userId);
        res.json({ success: true, data: tickets });
    } catch (err) {
        console.error('Support list failed:', err);
        res.status(500).json({ success: false, message: 'Could not load tickets' });
    }
};

// 4. MANAGER: Resolve Ticket (hotel's manager or admin only)
exports.resolveTicket = async (req, res) => {
    try {
        const { id } = req.params;
        const { status } = req.body || {};
        const resolutionNotes = text(req.body && req.body.resolution_notes, 5000);
        if (!RESOLVE_STATUSES.includes(status)) {
            return res.status(400).json({ success: false, message: `status must be one of ${RESOLVE_STATUSES.join(', ')}` });
        }

        const ticket = await complaintModel.findById(id);
        if (!ticket) return res.status(404).json({ success: false, message: 'Ticket not found' });

        const hotel = await hotelModel.getById(ticket.hotel_id);
        if (!canManageHotel(req.user, hotel)) {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }

        await complaintModel.updateStatus(ticket.id, status, resolutionNotes);
        res.json({ success: true, message: `Ticket marked as ${status}` });

        sendNotification(ticket.user_id, 'Ticket Updated', `Your ticket #${ticket.ticket_number} is now ${status.replace('_', ' ')}.`, 'success', '/profile')
            .catch((e) => console.error('Ticket notification failed:', e));
    } catch (err) {
        if (res.headersSent) return console.error('resolveTicket post-processing error:', err);
        console.error('resolveTicket failed:', err);
        res.status(500).json({ success: false, message: 'Could not update ticket' });
    }
};
