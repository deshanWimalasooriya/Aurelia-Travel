const roomModel = require('../models/roomModel');
const hotelModel = require('../models/hotelModel');
const { canManageHotel, pick } = require('../utils/ownership');

// Columns a hotel manager may change on a room. hotel_id is handled separately.
const ROOM_EDITABLE_FIELDS = [
    'title', 'room_type', 'description', 'base_price_per_night', 'total_quantity',
    'max_adults', 'max_children', 'capacity', 'size_sqm', 'view_type', 'bed_type',
    'has_breakfast', 'is_refundable', 'smoking_allowed', 'main_image', 'is_active',
    'bathroom_type', 'custom_features', 'room_amenities', 'bathroom_amenities',
];

// 1. PUBLIC ROUTES
exports.getAllRooms = async (req, res) => {
    try {
        const rooms = await roomModel.getAllRooms();
        res.json({ success: true, data: rooms });
    } catch (err) { res.status(500).json({ error: err.message }); }
};

exports.getRoomById = async (req, res) => {
    try {
        const room = await roomModel.getRoomById(req.params.id);
        if (!room) return res.status(404).json({ message: 'Room not found' });
        res.json({ success: true, data: room });
    } catch (err) { res.status(500).json({ error: err.message }); }
};

exports.getRoomsByHotelId = async (req, res) => {
    try {
        const rooms = await roomModel.getRoomsByHotelId(req.params.hotelId);
        res.json({ success: true, data: rooms });
    } catch (err) { res.status(500).json({ error: err.message }); }
};

// 2. MANAGER: Create Room (Auto-Inventory)
exports.createRoom = async (req, res) => {
    try {
        const initializeRoomAvailability = async (trx, roomId, startDate) => {
            const availabilityRows = [];
            const start = new Date(startDate);

            for (let i = 0; i < 365; i++) {
                let date = new Date(start);
                date.setDate(start.getDate() + i);
                
                availabilityRows.push({
                    room_id: roomId,
                    date: date.toISOString().split('T')[0], // YYYY-MM-DD
                    available_quantity: 1, // Default to 1, or your room's total capacity
                    is_blocked: false
                });
            }

            await trx('room_availability').insert(availabilityRows);
        };
        const { 
            hotel_id, title, room_type, base_price_per_night, 
            total_quantity, images, description,
            max_adults, max_children, size_sqm, view_type, bed_type,
            has_breakfast, is_refundable, smoking_allowed,
            // --- NEW FIELDS ADDED HERE ---
            bathroom_type, custom_features, room_amenities, bathroom_amenities
        } = req.body;

        const hotel = await hotelModel.getById(hotel_id);
        if (!hotel) return res.status(404).json({ message: "Hotel not found" });
        if (req.user.role !== 'admin' && String(hotel.manager_id) !== String(req.user.userId)) {
            return res.status(403).json({ message: "Access denied." });
        }

        let primaryUrl = null;
        if (images && images.length > 0) {
            const primaryObj = images.find(img => img.isPrimary);
            primaryUrl = primaryObj ? primaryObj.url : (images[0].url || images[0]);
        }

        const roomData = {
            hotel_id, title, room_type, description,
            base_price_per_night,
            total_quantity: total_quantity || 1,
            max_adults: max_adults || 2,
            max_children: max_children || 0,
            capacity: (Number(max_adults)||2) + (Number(max_children)||0),
            size_sqm, 
            bed_type,
            has_breakfast: has_breakfast ? 1 : 0,
            is_refundable: is_refundable ? 1 : 0,
            smoking_allowed: smoking_allowed ? 1 : 0,
            main_image: primaryUrl,
            
            // --- MAP NEW FIELDS TO DATABASE ---
            view_type: view_type || 'none',
            bathroom_type: bathroom_type || 'Private En-suite',
            custom_features: custom_features || null,
            room_amenities: room_amenities ? JSON.stringify(room_amenities) : JSON.stringify([]),
            bathroom_amenities: bathroom_amenities ? JSON.stringify(bathroom_amenities) : JSON.stringify([])
        };

        const newRoomId = await roomModel.createRoom(roomData, images); 
        const newRoom = await roomModel.getRoomById(newRoomId);

        res.status(201).json({ success: true, message: "Room created & Inventory generated", data: newRoom });

    } catch (err) {
        console.error("Create Room Error:", err);
        res.status(500).json({ error: err.message });
    }
};

// 3. MANAGER: Get My Rooms
exports.getMyRooms = async (req, res) => {
    try {
        const rooms = await roomModel.getRoomsByManagerId(req.user.userId);
        res.json({ success: true, data: rooms });
    } catch (err) { res.status(500).json({ error: err.message }); }
};

// 4. UPDATE
exports.updateRoom = async (req, res) => {
    try {
        // 1. Check if room exists
        const room = await roomModel.getRoomById(req.params.id);
        if(!room) return res.status(404).json({message: "Room not found"});
        
        // 2. Verify Ownership
        const hotel = await hotelModel.getById(room.hotel_id);
        if (!canManageHotel(req.user, hotel)) {
            return res.status(403).json({ message: "Access denied" });
        }

        // 3. Prepare Data: allow-listed columns only, never the raw body (SEC-10)
        const { images, ...rest } = req.body;
        const roomData = pick(rest, ROOM_EDITABLE_FIELDS);

        // Moving a room is allowed only into another hotel the caller manages.
        if (rest.hotel_id !== undefined && String(rest.hotel_id) !== String(room.hotel_id)) {
            const target = await hotelModel.getById(rest.hotel_id);
            if (!canManageHotel(req.user, target)) {
                return res.status(403).json({ message: "Access denied" });
            }
            roomData.hotel_id = target.id;
        }

        // JSON columns: store arrays/objects as JSON text.
        for (const key of ['room_amenities', 'bathroom_amenities']) {
            if (roomData[key] !== undefined && typeof roomData[key] !== 'string') {
                roomData[key] = JSON.stringify(roomData[key]);
            }
        }

        if (Object.keys(roomData).length === 0 && !(images && images.length)) {
            return res.status(400).json({ message: "No valid fields to update" });
        }

        // Convert booleans
        if (roomData.has_breakfast !== undefined) roomData.has_breakfast = roomData.has_breakfast ? 1 : 0;
        if (roomData.is_refundable !== undefined) roomData.is_refundable = roomData.is_refundable ? 1 : 0;
        if (roomData.smoking_allowed !== undefined) roomData.smoking_allowed = roomData.smoking_allowed ? 1 : 0;

        // Update main_image based on primary selection in images array
        if (images && images.length > 0) {
            const primaryObj = images.find(img => img.isPrimary);
            roomData.main_image = primaryObj ? primaryObj.url : (images[0].url || images[0]);
        }

        // 4. Update in Model
        await roomModel.updateRoom(req.params.id, roomData, images);
        
        res.json({ success: true, message: "Room updated successfully" });

    } catch (err) {
        console.error('updateRoom failed:', err);
        res.status(500).json({ success: false, message: "Could not update room" });
    }
};


// 5. DELETE
exports.deleteRoom = async (req, res) => {
    try {
        const room = await roomModel.getRoomById(req.params.id);
        if(!room) return res.status(404).json({message: "Room not found"});

        const hotel = await hotelModel.getById(room.hotel_id);
        if (!canManageHotel(req.user, hotel)) {
            return res.status(403).json({ message: "Access denied" });
        }

        await roomModel.deleteRoom(req.params.id);
        res.json({ success: true, message: "Deleted" });
    } catch (err) {
        console.error('deleteRoom failed:', err);
        res.status(500).json({ success: false, message: "Could not delete room" });
    }
};

