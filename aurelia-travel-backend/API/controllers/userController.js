const userModel = require('../models/userModel');
const bookingModel = require('../models/bookingModel'); // Needed for Dashboard
const logService = require('../services/logService');
const bcrypt = require('bcrypt');
const { toPublicUser } = require('../utils/serializers');
const { issueSession } = require('../services/sessionService');
const { ROLES, ALL_ROLES } = require('../constants/roles');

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
const PROFILE_FIELDS = ['first_name', 'last_name', 'phone', 'bio', 'profile_image', 'address_line_1', 'city', 'country', 'postal_code'];
const ADMIN_ONLY_FIELDS = ['username', 'email'];
const MIN_PASSWORD = 8;

exports.updateUser = async (req, res) => {
    try {
        const id = Number(req.params.id);
        const actorId = req.user.userId;
        const actorIsAdmin = req.user.role === ROLES.ADMIN;
        const isSelf = id === Number(actorId);
        const body = req.body || {};

        if (!isSelf && !actorIsAdmin) {
            return res.status(403).json({ success: false, message: 'Access denied' });
        }

        const oldUser = await userModel.findById(id);
        if (!oldUser) return res.status(404).json({ success: false, message: 'User not found' });

        // Profile fields: anyone editing this profile. Empty values are ignored (as before).
        const updateData = {};
        for (const key of PROFILE_FIELDS) if (body[key]) updateData[key] = body[key];

        // Admin-only fields (BUG-06). role/is_active are ignored for non-admins.
        if (actorIsAdmin) {
            for (const key of ADMIN_ONLY_FIELDS) if (body[key]) updateData[key] = body[key];
            if (body.role !== undefined) {
                if (!ALL_ROLES.includes(body.role)) {
                    return res.status(400).json({ success: false, message: 'Invalid role' });
                }
                updateData.role = body.role;
            }
            if (body.is_active !== undefined) updateData.is_active = Boolean(body.is_active);
            // Safety rail: an admin can't lock themselves (and maybe the platform) out.
            if (isSelf && ((updateData.role && updateData.role !== ROLES.ADMIN) || updateData.is_active === false)) {
                return res.status(400).json({ success: false, message: 'You cannot demote or deactivate your own account' });
            }
        }

        // Password: changing your own needs the current one (a stolen session
        // alone must not be enough to take over the account). Admins may reset others'.
        if (body.password) {
            if (typeof body.password !== 'string' || body.password.length < MIN_PASSWORD) {
                return res.status(400).json({ success: false, message: `Password must be at least ${MIN_PASSWORD} characters.` });
            }
            if (isSelf && oldUser.password) {
                if (!body.current_password) {
                    return res.status(400).json({ success: false, message: 'Current password is required.' });
                }
                if (!(await bcrypt.compare(String(body.current_password), oldUser.password))) {
                    return res.status(403).json({ success: false, message: 'Current password is incorrect.' });
                }
            }
            updateData.password = await bcrypt.hash(body.password, 10);
        }

        if (Object.keys(updateData).length === 0) {
            return res.status(400).json({ success: false, message: 'No valid fields to update' });
        }

        const updatedUser = await userModel.update(id, updateData);

        // Audit log of exact changes when an admin edits someone else (BUG-06)
        if (actorIsAdmin && !isSelf) {
            const changes = Object.keys(updateData).map((key) =>
                key === 'password' ? 'Password reset' : `${key}: '${oldUser[key] ?? ''}' -> '${updateData[key]}'`);
            await logService.logAction(actorId, 'UPDATE_USER', 'Users', oldUser.username, changes.join(' | '), 'info');
        }

        res.status(200).json({ success: true, message: 'Profile updated', data: toPublicUser(updatedUser) });
    } catch (err) {
        if (err.code === 'ER_DUP_ENTRY' || err.errno === 1062) {
            return res.status(409).json({ success: false, message: 'Username or email already in use' });
        }
        console.error('updateUser failed:', err);
        res.status(500).json({ success: false, message: 'Could not update user' });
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
    // Admin-only (route guard). Same rules as sign-up, plus an explicit, valid role.
    const { username, email, password, role } = req.body || {};
    try {
        if (!username || !email || typeof password !== 'string' || password.length < MIN_PASSWORD || !ALL_ROLES.includes(role)) {
            return res.status(400).json({ success: false, message: `username, email, a valid role and a password of ${MIN_PASSWORD}+ characters are required` });
        }
        const hashedPassword = await bcrypt.hash(password, 10);
        await userModel.create({ username, email, password: hashedPassword, role, is_active: true });
        await logService.logAction(req.user.userId, 'CREATE_USER', 'Users', username, `Admin created new ${role} account.`, 'success');
        res.status(201).json({ success: true, message: 'User created' });
    } catch (err) {
        if (err.code === 'ER_DUP_ENTRY' || err.errno === 1062) {
            return res.status(409).json({ success: false, message: 'Username or email already in use' });
        }
        console.error('createUser failed:', err);
        res.status(500).json({ success: false, message: 'Could not create user' });
    }
};