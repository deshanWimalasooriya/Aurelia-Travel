const express = require('express');
const router = express.Router();
const roomController = require('../controllers/roomController');
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');

// Static paths first: Express matches in order, so '/:id' would swallow '/mine' (BUG-03).
router.get('/', roomController.getAllRooms);
router.get('/mine', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), roomController.getMyRooms);
router.get('/hotel/:hotelId', roomController.getRoomsByHotelId);
router.get('/:id', roomController.getRoomById);

// Protected CRUD
router.post('/', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), roomController.createRoom);
router.put('/:id', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), roomController.updateRoom);
router.delete('/:id', verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), roomController.deleteRoom);

module.exports = router;