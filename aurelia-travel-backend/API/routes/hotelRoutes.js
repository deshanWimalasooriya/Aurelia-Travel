const express = require("express");
const router = express.Router();
const hotelController = require("../controllers/hotelController");
const { verifyToken, checkRole } = require('../middleware/authMiddleware');
const { ROLES } = require('../constants/roles');
const { verifyAgentKey } = require('../middleware/agentKeyMiddleware');
const agentController = require('../controllers/agentController');

// Server-to-server: the Python trip agent looks up real, bookable rooms here.
// Must stay above "/:id" or Express would treat "availability" as an id.
router.get("/availability", verifyAgentKey, agentController.hotelAvailability);

// Public Routes
router.get("/", hotelController.getAllHotels);
router.get("/newest", hotelController.getNewest);
router.get("/top-rated", hotelController.getTopRated);
router.get("/amenities", hotelController.getAmenitiesList); // static: must stay above "/:id" (BUG-03)

// Manager Routes
router.get("/mine", verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), hotelController.getMyHotels);

// Dynamic ID Routes
router.get("/:id", hotelController.getHotelById);
// ✅ NEW: Admin Route to get hotels by specific Manager ID
router.get("/manager/:managerId", verifyToken, checkRole(ROLES.ADMIN), hotelController.getHotelsByManagerId);

// Protected CRUD
router.post("/", verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), hotelController.create);
router.put("/:id", verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), hotelController.update);
router.delete("/:id", verifyToken, checkRole(ROLES.ADMIN, ROLES.MANAGER), hotelController.delete);

// Hotel amenities by hotel id
router.get("/:id/amenities", hotelController.getAmenitiesByHotelId);

module.exports = router;