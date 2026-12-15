const userModel = require('../models/userModel');
const bookingModel = require('../models/bookingModel'); // Needed for Dashboard
const logService = require('../services/logService');
const bcrypt = require('bcrypt');
const jwt = require('jsonwebtoken');
const config = require('../../config/env');
const { toPublicUser } = require('../utils/serializers');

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
exports.getTravelerDashboard = async (req, res) => {
    try {
        const userId = req.user.userId;
        
        // We use bookingModel here (assuming it exists or will be updated in Phase 3)
        // If your bookingModel isn't updated yet, this might return empty, which is fine.
        const bookings = await bookingModel.getBookingsByUserId(userId);

        const stats = {
            totalTrips: bookings.length,
            upcomingTrips: bookings.filter(b => new Date(b.check_in) > new Date()).length,
            completedTrips: bookings.filter(b => b.status === 'completed').length,
            // Calculate total only for confirmed/paid bookings
            totalSpent: bookings
                .filter(b => b.status === 'confirmed' || b.status === 'completed')
                .reduce((acc, curr) => acc + parseFloat(curr.total_price || 0), 0)
        };

        res.json({ success: true, stats, recentBookings: bookings.slice(0, 5) });

    } catch (err) {
        console.error("Dashboard Error:", err);
        res.status(500).json({ error: err.message });
    }
};

// 4. MANAGER UPGRADE (Preserved)
// 4. MANAGER UPGRADE (Updated to issue a new token)
exports.upgradeToManager = async (req, res) => {
    try {
        const userId = req.user.userId;
        await userModel.update(userId, { role: 'hotel_manager' }); 

        // 1. Generate a brand new token with the new role
        const token = jwt.sign(
            { userId: userId, email: req.user.email, role: 'hotel_manager' },
            config.jwt.secret,
            { expiresIn: '24h' }
        );

        // 2. Set the new token in the user's browser cookie
        res.cookie('token', token, {
            httpOnly: true,
            secure: false, // Make sure this is false for localhost development
            sameSite: 'lax',
            maxAge: 24 * 60 * 60 * 1000 // 1 Day
        });

        res.status(200).json({ success: true, message: 'Upgraded to Hotel Manager', role: 'hotel_manager' });
    } catch (err) {
        res.status(500).json({ error: err.message });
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