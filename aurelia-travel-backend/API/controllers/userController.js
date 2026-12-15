const userModel = require('../models/userModel');
const bookingModel = require('../models/bookingModel'); // Needed for Dashboard
const logService = require('../services/logService');
const bcrypt = require('bcrypt');
const { toPublicUser } = require('../utils/serializers');
const { issueSession } = require('../services/sessionService');

// 1a. GET CURRENT USER
exports.getMe = async (req, res) => {
    try {
        const user = await userModel.findById(req.user.userId);
        if (!user) return res.status(404).json({ success: false, message: 'User not found' });
        res.json({ success: true, data: toPublicUser(user) });
    } catch (err) {
        console.error('getMe error:', err);
        res.status(500).json({ success: false, message: 'Could not load profile' });
    }
};

// 1b. GET USER BY ID (self or admin only, never secrets) (SEC-02)
exports.getUserById = async (req, res) => {
    try {
        const isSelf = Number(req.params.id) === req.user.userId;
        if (!isSelf && req.user.role !== 'admin') {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }
        const user = await userModel.findById(req.params.id);
        if (!user) return res.status(404).json({ success: false, message: 'User not found' });
        res.json({ success: true, data: toPublicUser(user) });
    } catch (err) {
        console.error('getUserById error:', err);
        res.status(500).json({ success: false, message: 'Could not load user' });
    }
};

// 2. UPDATE USER (Protected & Filtered)
exports.updateUser = async (req, res) => {
    try {
        const { id } = req.params;
        const currentUserId = req.user.userId;
        const currentUserRole = req.user.role;

        // Permission Check
        if (parseInt(id) !== currentUserId && currentUserRole !== 'admin') {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }

        const { 
            first_name, last_name, phone, bio,
            address_line_1, city, country, postal_code, profile_image,
            password, role, is_active // Optional
        } = req.body;

        const updateData = {};

        // Profile Fields
        if (first_name) updateData.first_name = first_name;
        if (last_name) updateData.last_name = last_name;
        if (phone) updateData.phone = phone;
        if (bio) updateData.bio = bio;
        if (profile_image) updateData.profile_image = profile_image;

        // Address Fields
        if (address_line_1) updateData.address_line_1 = address_line_1;
        if (city) updateData.city = city;
        if (country) updateData.country = country;
        if (postal_code) updateData.postal_code = postal_code;

        // Password Change
        if (password) {
            updateData.password = await bcrypt.hash(password, 10);
        }

        // ⚠️ REMOVED: card_number, cvv, expiry_date logic (PCI Compliance)

        if (Object.keys(updateData).length === 0) {
            return res.status(400).json({ success: false, message: 'No valid fields to update' });
        }

        const oldUser = await userModel.findById(id);
        if (!oldUser) return res.status(404).json({ success: false, message: 'User not found' });

        const updatedUser = await userModel.update(id, updateData);
        delete updatedUser.password;

        // Audit log of exact changes when an admin edits a user (BUG-06)
        if (currentUserRole === 'admin') {
            const changes = [];
            for (const key in updateData) {
                if (key === 'password') changes.push('Password reset');
                else if (oldUser[key] != updateData[key]) {
                    changes.push(`${key}: '${oldUser[key] || ''}' -> '${updateData[key]}'`);
                }
            }
            if (changes.length > 0) {
                await logService.logAction(currentUserId, 'UPDATE_USER', 'Users', oldUser.username, changes.join(' | '), 'info');
            }
        }

        res.status(200).json({ success: true, message: 'Profile updated', data: toPublicUser(updatedUser) });

    } catch (err) {
        res.status(500).json({ success: false, error: err.message });
    }
};

// 3. TRAVELER DASHBOARD (Stats for the User)
// BUG-21: used a model function that never existed, so this was always a 500.
exports.getTravelerDashboard = async (req, res) => {
    try {
        const bookings = await bookingModel.getDetailedBookingsByUserId(req.user.userId);
        const today = new Date().toISOString().slice(0, 10);
        const isoDay = (d) => (d instanceof Date ? d.toISOString().slice(0, 10) : String(d).slice(0, 10));
        const active = (b) => b.status === 'pending' || b.status === 'confirmed';

        const stats = {
            totalTrips: bookings.length,
            upcomingTrips: bookings.filter((b) => active(b) && isoDay(b.check_in) > today).length,
            completedTrips: bookings.filter((b) => b.status === 'completed').length,
            // Money only counts for bookings that are going ahead or done.
            totalSpent: bookings
                .filter((b) => b.status === 'confirmed' || b.status === 'completed')
                .reduce((sum, b) => sum + Number(b.total_price || 0), 0),
        };

        res.json({ success: true, stats, recentBookings: bookings.slice(0, 5) });
    } catch (err) {
        console.error('Dashboard Error:', err);
        res.status(500).json({ success: false, message: 'Could not load dashboard' });
    }
};

// 4. MANAGER UPGRADE (traveller -> hotel_manager when listing a property)
exports.upgradeToManager = async (req, res) => {
    try {
        const { userId, role } = req.user;
        let user = await userModel.findById(userId);
        // SEC-14: self-service upgrade needs a verified email. New hotels still
        // need super-admin approval before they go live (hotels.is_active).
        if (role === 'user' && !user.is_verified) {
            return res.status(403).json({ success: false, message: 'Please verify your email before becoming a hotel manager.' });
        }
        // Only travellers are upgraded; never downgrade an admin (role is read from the DB).
        if (role === 'user') {
            await userModel.update(userId, { role: 'hotel_manager' });
            user = await userModel.findById(userId);
        }
        issueSession(res, user); // refresh the cookie so the token matches the new role

        res.status(200).json({ success: true, message: 'Upgraded to Hotel Manager', role: user.role });
    } catch (err) {
        console.error('upgradeToManager error:', err);
        res.status(500).json({ success: false, message: 'Upgrade failed' });
    }
};

// 5. GET CUSTOMERS (For Managers)
exports.getMyCustomers = async (req, res) => {
    try {
        const customers = await userModel.getCustomersByManagerId(req.user.userId);
        res.json(customers);
    } catch (err) {
        res.status(500).json({ error: err.message });
    }
};

// 6. DELETE (Soft Delete)
exports.deleteUser = async (req, res) => {
    try {
        const user = await userModel.findById(req.params.id);
        if (!user) return res.status(404).json({ success: false, message: 'User not found' });
        await userModel.softDelete(req.params.id);

        // ✅ LOGGING
        if (req.user.role === 'admin') {
            await logService.logAction(req.user.userId, 'DELETE_USER', 'Users', user ? user.username : `ID ${req.params.id}`, 'User account permanently deactivated.', 'error');
        }
        
        res.json({ success: true, message: "User deactivated" });
    } catch (err) {
        res.status(500).json({ error: err.message });
    }
};

// 7. GET ALL (Admin)
exports.getAllUsers = async (req, res) => {
    try {
        const users = await userModel.getAllUsers();
        res.json(users);
    } catch (err) {
        res.status(500).json({ error: err.message });
    }
};
// 8. CREATE (Admin)
exports.createUser = async (req, res) => {
    // Re-use auth controller logic or keep separate for Admin only
    // For now, redirecting to standard create logic
    const { username, email, password, role } = req.body;
    try {
        const hashedPassword = await bcrypt.hash(password, 10);
        await userModel.create({ username, email, password: hashedPassword, role });

        // ✅ LOGGING
        if (req.user.role === 'admin') {
            await logService.logAction(req.user.userId, 'CREATE_USER', 'Users', username, `Admin created new ${role} account.`, 'success');
        }

        res.status(201).json({ message: 'User created' });
    } catch (err) { res.status(500).json({ error: err.message }); }
};