const bcrypt = require('bcrypt');
const config = require('../../config/env');
const { toPublicUser } = require('../utils/serializers');
const { issueSession, clearSession, issuePreAuth, readPreAuth, clearPreAuth } = require('../services/sessionService');
const crypto = require('crypto');
const speakeasy = require('speakeasy');
const qrcode = require('qrcode');
const { OAuth2Client } = require('google-auth-library');

const userModel = require('../models/userModel');
const { sendNotification, notifyAdmins } = require('./notificationController');
const emailService = require('../services/emailService');
const connection = require('../../config/db'); // Your Knex instance

// Initialize the Google Client
const client = new OAuth2Client(config.googleClientId);


// ==========================================
// 1. EMAIL VERIFICATION
// ==========================================
exports.verifyEmail = async (req, res) => {
    // BUG-16: redirect to the configured frontend, not a hardcoded localhost.
    const profileUrl = (error) => `${config.frontendUrl}/profile${error ? `?error=${error}` : '?verified=1'}`;
    try {
        const { token } = req.params;
        const user = /^[a-f0-9]{64}$/.test(token) ? await userModel.findByVerificationToken(token) : null;
        if (!user) return res.redirect(profileUrl('invalid_token'));

        await userModel.update(user.id, { is_verified: true, verification_token: null });
        res.redirect(profileUrl());
    } catch (err) {
        console.error("Verification Error:", err);
        res.redirect(profileUrl('server_error'));
    }
};

exports.resendVerificationEmail = async (req, res) => {
    try {
        const userId = req.user.userId;
        const user = await userModel.findById(userId);
        
        if (!user) return res.status(404).json({ success: false, message: 'User not found' });
        if (user.is_verified) return res.status(400).json({ success: false, message: 'Email is already verified' });

        const newToken = crypto.randomBytes(32).toString('hex');
        await userModel.update(userId, { verification_token: newToken });
        
        await emailService.sendVerificationEmail(user.email, newToken);
        res.json({ success: true, message: 'Verification email sent! Please check your inbox.' });
    } catch (err) {
        console.error("Resend Error:", err);
        res.status(500).json({ success: false, error: 'Failed to resend email' });
    }
};


// ==========================================
// 2. STANDARD LOGIN & REGISTRATION
// ==========================================
exports.register = async (req, res) => {
  try {
    // `role` is deliberately NOT read from the body: public sign-up always
    // creates a traveller. Other roles are granted by an admin (SEC-01).
    const { username, email, password, first_name, last_name } = req.body;
    if (!username || !email || !password) return res.status(400).json({ success: false, message: 'Missing fields' });
    if (typeof password !== 'string' || password.length < 8) {
      return res.status(400).json({ success: false, message: 'Password must be at least 8 characters.' });
    }

    const hashedPassword = await bcrypt.hash(password, 10);
    const verificationToken = crypto.randomBytes(32).toString('hex');
    
    const newUser = await userModel.create({
      username,
      email,
      password: hashedPassword,
      role: 'user',
      first_name,
      last_name,
      is_active: true,
      is_verified: false, 
      verification_token: verificationToken 
    });

    emailService.sendVerificationEmail(email, verificationToken)
      .catch(err => console.error("Email failed to send:", err));

    // 4. NON-BLOCKING NOTIFICATIONS
    // We use Promise.allSettled() but do NOT 'await' the result.
    // This allows the response to be sent to the user IMMEDIATELY without waiting for emails to send.
    Promise.allSettled([
        notifyAdmins(
            "New User Registration",
            `User ${newUser.username} (${newUser.email}) just registered as a ${newUser.role}.`,
            "info",
            "/superAdmin/users"
        ),
        sendNotification(
            newUser.id,
            "Welcome to Aurelia!",
            "Your account has been created. Complete your profile to get started.",
            "success",
            "/profile"
        )
    ]).catch(err => console.error("Background Notification Error:", err));

    // 5. Send Success Response Immediately
    res.status(201).json({
      success: true,
      message: 'User registered successfully',
      user: { id: newUser.id, email: newUser.email, role: newUser.role }
    });

  } catch (err) {
    if (err.code === 'ER_DUP_ENTRY' || err.errno === 1062) {
      return res.status(409).json({ success: false, message: 'Email or Username already exists' });
    }
    console.error("Register Error:", err);
    res.status(500).json({ success: false, error: "Registration failed." });
  }
};

exports.login = async (req, res) => {
  try {
    const { email, password } = req.body;
    
    if (typeof email !== 'string' || typeof password !== 'string') {
        return res.status(401).json({ success: false, message: 'Invalid credentials' });
    }

    const user = await userModel.findByEmail(email);
    // Google-only accounts have no password hash; bcrypt would throw on null.
    if (!user || !user.password) {
        return res.status(401).json({ success: false, message: 'Invalid credentials' });
    }

    const isMatch = await bcrypt.compare(password, user.password);
    if (!isMatch) {
        return res.status(401).json({ success: false, message: 'Invalid credentials' });
    }
    
    if (!user.is_active) {
        return res.status(403).json({ success: false, message: 'Account is deactivated' });
    }
    
    if (user.is_two_factor_enabled) {
        // No session yet: only a 5-minute proof that the password was correct.
        issuePreAuth(res, user);
        return res.status(200).json({
             success: true, 
             requires2FA: true,
             message: "Two-factor authentication required" 
         });
    }
    
    issueSession(res, user);

    res.json({
      success: true,
      message: 'Login successful',
      user: {
        id: user.id,
        username: user.username,
        email: user.email,
        role: user.role,
        image: user.profile_image,
        is_verified: !!user.is_verified 
      }
    });
  } catch (err) {
    console.error("Login Error:", err);
    res.status(500).json({ success: false, error: err.message });
  }
};

exports.logout = (req, res) => {
  clearSession(res);
  res.json({ success: true, message: 'Logged out successfully' });
};

exports.getCurrentUser = async (req, res) => {
  try {
    const user = await userModel.findById(req.user.userId);
    if (!user) return res.status(404).json({ message: 'User not found' });
    
    res.json({ success: true, data: toPublicUser(user) });
  } catch (err) {
    res.status(500).json({ success: false, error: err.message });
  }
};


// ==========================================
// 3. GOOGLE LOGIN (OAuth)
// ==========================================
// BUG-13: Google sign-up used given_name as the username, so a second "Kamal"
// hit the UNIQUE constraint and could never sign up.
async function uniqueUsername(seed) {
    const base = String(seed).toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 20) || 'traveller';
    if (!(await connection('users').where({ username: base }).first())) return base;
    for (let i = 0; i < 5; i++) {
        const candidate = `${base}_${crypto.randomBytes(3).toString('hex')}`;
        if (!(await connection('users').where({ username: candidate }).first())) return candidate;
    }
    return `${base}_${crypto.randomBytes(6).toString('hex')}`;
}

exports.googleLogin = async (req, res) => {
    try {
        const { token } = req.body;

        const ticket = await client.verifyIdToken({
            idToken: token,
            audience: config.googleClientId,
        });

        const payload = ticket.getPayload();
        const { email, given_name, family_name, picture, sub: googleId } = payload;

        let user = await connection('users').where({ email }).first();

        if (!user) {
            const [newUserId] = await connection('users').insert({
                first_name: given_name,
                last_name: family_name,
                username: await uniqueUsername(given_name || email.split('@')[0]),
                email: email,
                profile_image: picture,
                role: 'user', 
                is_active: true,
                is_verified: true, // Google emails are already verified
                created_at: new Date()
            });

            user = await connection('users').where({ id: newUserId }).first();
        }

        if (!user.is_active) {
            return res.status(403).json({ success: false, message: 'Account is deactivated' });
        }

        issueSession(res, user);

        return res.status(200).json({
            success: true,
            message: "Google Login successful",
            user: {
                id: user.id,
                username: user.username,
                email: user.email,
                role: user.role,
                image: user.profile_image,
                is_verified: true
            }
        });

    } catch (error) {
        console.error("Google Auth Error:", error);
        res.status(401).json({ success: false, message: "Invalid Google Token" });
    }
};


// ==========================================
// 4. TWO-FACTOR AUTHENTICATION (2FA) LOGIC
// ==========================================
exports.generate2FA = async (req, res) => {
    try {
        const userEmail = req.user.email; 
        const secret = speakeasy.generateSecret({ 
             name: `Aurelia Travel (${userEmail})` 
         });
         
        const qrCodeUrl = await qrcode.toDataURL(secret.otpauth_url);
        
        res.status(200).json({
            success: true,
            secret: secret.base32,
            qrCodeUrl: qrCodeUrl
        });
    } catch (error) {
        console.error("2FA Generation Error:", error);
        res.status(500).json({ success: false, message: "Failed to generate 2FA" });
    }
};

exports.verifyAndEnable2FA = async (req, res) => {
    try {
        const { secret, token } = req.body;
        const userId = req.user.userId; 
        
        const verified = speakeasy.totp.verify({
            secret: secret,
            encoding: 'base32',
            token: token,
            window: 1 
         });
         
        if (verified) {
            await userModel.update(userId, {
                two_factor_secret: secret,
                is_two_factor_enabled: true
            });
            return res.status(200).json({ success: true, message: "2FA successfully enabled!" });
        } else {
            return res.status(400).json({ success: false, message: "Invalid verification code. Please try again." });
        }
    } catch (error) {
        console.error("2FA Setup Error:", error);
        res.status(500).json({ success: false, message: "Server error during verification." });
    }
};

exports.verify2FALogin = async (req, res) => {
    try {
        // The user is identified by the pre-auth cookie from the password step,
        // never by the request body (SEC-07). `email` is ignored on purpose.
        const { token } = req.body;
        const userId = readPreAuth(req);
        const user = userId ? await userModel.findById(userId) : null;

        if (!user || !user.is_active || !user.is_two_factor_enabled || !user.two_factor_secret || typeof token !== 'string') {
            return res.status(401).json({ success: false, message: "Your sign-in session expired. Please sign in again." });
        }

        const verified = speakeasy.totp.verify({
            secret: user.two_factor_secret,
            encoding: 'base32',
            token: token,
            window: 1
         });

        if (verified) {
            clearPreAuth(res);
            issueSession(res, user);

            return res.status(200).json({
                 success: true, 
                 message: "Login successful",
                user: {
                    id: user.id,
                    username: user.username,
                    email: user.email,
                    role: user.role,
                    image: user.profile_image,
                    is_verified: !!user.is_verified 
                }
            });
        } else {
            return res.status(401).json({ success: false, message: "Invalid Authenticator code." });
        }
    } catch (error) {
        console.error("2FA Login Error:", error);
        res.status(500).json({ success: false, message: "Server error during 2FA login." });
    }
};


// ==========================================
// 5. FORGOT PASSWORD FLOW
// ==========================================
// Hardened against SEC-06 / SEC-17:
//  - code from a CSPRNG (crypto.randomInt), valid for 10 minutes
//  - stored as an HMAC keyed with the server secret (a plain hash of a
//    6-digit code could be brute-forced offline if the DB leaked)
//  - at most RESET_MAX_ATTEMPTS wrong guesses, then the code is destroyed
//  - identical response whether or not the email has an account
const RESET_TTL_MS = 10 * 60 * 1000;
const RESET_MAX_ATTEMPTS = 5;
const RESET_REQUESTED_MSG = 'If an account exists for that email, a reset code has been sent.';

const hashResetCode = (userId, code) =>
    crypto.createHmac('sha256', config.jwt.secret).update(`${userId}:${code}`).digest('hex');

const safeEqualHex = (a, b) => {
    const x = Buffer.from(String(a), 'hex');
    const y = Buffer.from(String(b), 'hex');
    return x.length === y.length && x.length > 0 && crypto.timingSafeEqual(x, y);
};

/** Checks a reset code and counts failures. Returns the user on success, else null. */
async function consumeResetAttempt(email, code) {
    if (typeof email !== 'string' || typeof code !== 'string' || !/^\d{6}$/.test(code)) return null;
    const user = await userModel.findByEmail(email);
    if (!user || !user.reset_otp || !user.reset_otp_expiry) return null;

    if (new Date() > new Date(user.reset_otp_expiry) || user.reset_otp_attempts >= RESET_MAX_ATTEMPTS) {
        await userModel.update(user.id, { reset_otp: null, reset_otp_expiry: null, reset_otp_attempts: 0 });
        return null;
    }

    if (!safeEqualHex(hashResetCode(user.id, code), user.reset_otp)) {
        await connection('users').where({ id: user.id }).increment('reset_otp_attempts', 1);
        return null;
    }
    return user;
}

exports.forgotPassword = async (req, res) => {
    // Respond first, identically for every email, so neither the body nor the
    // response time reveals whether an account exists.
    res.json({ success: true, message: RESET_REQUESTED_MSG });

    try {
        const { email } = req.body;
        if (typeof email !== 'string') return;
        const user = await userModel.findByEmail(email);
        if (!user || !user.is_active) return;

        const otpCode = crypto.randomInt(0, 1_000_000).toString().padStart(6, '0');
        await userModel.update(user.id, {
            reset_otp: hashResetCode(user.id, otpCode),
            reset_otp_expiry: new Date(Date.now() + RESET_TTL_MS),
            reset_otp_attempts: 0,
        });
        await emailService.sendPasswordResetEmail(user.email, otpCode);
    } catch (err) {
        console.error('Forgot Password Error:', err);
    }
};

exports.verifyResetCode = async (req, res) => {
    try {
        const { email, code } = req.body;
        const user = await consumeResetAttempt(email, code);
        if (!user) {
            return res.status(400).json({ success: false, message: 'Invalid or expired code.' });
        }
        res.json({ success: true, message: 'Code verified successfully.' });
    } catch (err) {
        console.error('Verify Reset Code Error:', err);
        res.status(500).json({ success: false, message: 'Verification failed.' });
    }
};

exports.resetPassword = async (req, res) => {
    try {
        const { email, code, newPassword } = req.body;
        if (typeof newPassword !== 'string' || newPassword.length < 8) {
            return res.status(400).json({ success: false, message: 'Password must be at least 8 characters.' });
        }

        const user = await consumeResetAttempt(email, code);
        if (!user) {
            return res.status(400).json({ success: false, message: 'Invalid or expired code.' });
        }

        const hashedPassword = await bcrypt.hash(newPassword, 10);
        await userModel.update(user.id, {
            password: hashedPassword,
            reset_otp: null,
            reset_otp_expiry: null,
            reset_otp_attempts: 0,
        });

        res.json({ success: true, message: 'Password reset successful!' });
    } catch (err) {
        console.error('Reset Password Error:', err);
        res.status(500).json({ success: false, message: 'Failed to reset password.' });
    }
};