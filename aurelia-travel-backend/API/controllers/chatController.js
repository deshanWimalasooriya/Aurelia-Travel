const chatModel = require('../models/chatModel');
const userModel = require('../models/userModel');
const { emitToUser } = require('../socket');

exports.getHistory = async (req, res) => {
    try {
        const targetUserId = req.user.role === 'admin' && req.query.userId ? req.query.userId : req.user.userId;
        const messages = await chatModel.getChatHistory(targetUserId);
        
        await chatModel.markAsRead(targetUserId, req.user.role === 'admin' ? 'admin' : 'user');
        res.json({ success: true, data: messages });
    } catch(err) { console.error('Chat error:', err); res.status(500).json({ success: false, message: 'Chat request failed' }); }
};

exports.getActiveChats = async (req, res) => {
    try {
        const chats = await chatModel.getActiveChats();
        res.json({ success: true, data: chats });
    } catch(err) { console.error('Chat error:', err); res.status(500).json({ success: false, message: 'Chat request failed' }); }
};

const MAX_MESSAGE = 2000;

exports.sendMessage = async (req, res) => {
    try {
        const raw = req.body && req.body.message;
        const message = typeof raw === 'string' ? raw.trim() : '';
        if (!message || message.length > MAX_MESSAGE) {
            return res.status(400).json({ success: false, message: `Message must be 1 to ${MAX_MESSAGE} characters` });
        }

        const senderType = req.user.role === 'admin' ? 'admin' : 'user';
        let targetUserId = req.user.userId;
        if (senderType === 'admin') {
            const target = req.body.receiverId ? await userModel.findById(req.body.receiverId) : null;
            if (!target) return res.status(404).json({ success: false, message: 'Recipient not found' });
            targetUserId = target.id;
        }

        const newMsg = await chatModel.saveMessage({ user_id: targetUserId, sender: senderType, message });

        // Real-time push (best-effort): admin replies go to that user, user messages to all admins.
        if (senderType === 'admin') {
            emitToUser(targetUserId, 'chat_message', newMsg);
        } else {
            const admins = await userModel.getAdmins();
            admins.forEach((admin) => emitToUser(admin.id, 'chat_message', newMsg));
        }

        res.json({ success: true, data: newMsg });
    } catch (err) {
        console.error('sendMessage failed:', err);
        res.status(500).json({ success: false, message: 'Could not send message' });
    }
};

exports.getUnreadCount = async (req, res) => {
    try {
        const result = await chatModel.getUnreadCount(req.user.userId, req.user.role);
        res.json({ success: true, count: result.count || 0 });
    } catch(err) {
        console.error('Chat unread count failed:', err);
        res.status(500).json({ success: false, message: 'Chat request failed' });
    }
};