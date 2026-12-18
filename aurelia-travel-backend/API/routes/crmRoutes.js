const express = require('express');
const router = express.Router();
const crmController = require('../controllers/crmController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');

// User Routes
router.post('/', verifyToken, crmController.createTicket);
router.get('/my-tickets', verifyToken, crmController.getMyTickets);

// Manager Routes
router.get('/manager/all', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), crmController.getManagerTickets);
router.put('/:id/resolve', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), crmController.resolveTicket);

module.exports = router;