const express = require('express');
const router = express.Router();
const chatController = require('../controllers/chatController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');

router.use(verifyToken);
router.get('/', chatController.getHistory);
router.get('/active', checkRole(ROLES.ADMIN), chatController.getActiveChats);
router.post('/', chatController.sendMessage);
router.get('/unread-count', chatController.getUnreadCount);

module.exports = router;