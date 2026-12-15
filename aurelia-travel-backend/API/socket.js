/**
 * Socket.io: server -> client push only.
 *
 * SEC-05: every connection must carry a valid session cookie (`token`), checked
 * with the same resolveSession() as the REST API (signature, then the user's
 * current role and is_active from the DB). A socket joins only its own room,
 * `user:<id>`, chosen by the server. Clients cannot pick a room and cannot
 * send events to other users: messages go through the REST API, which
 * authorizes them and then calls emitToUser().
 *
 * BUG-01: exports emitToUser/notifyUser, which controllers already import.
 */
const { Server } = require('socket.io');
const config = require('../config/env');
const { resolveSession } = require('./middleware/authMiddleware');

let io;

const userRoom = (userId) => `user:${userId}`;

// Minimal Cookie header parser (avoids depending on a transitive package).
function readCookie(header, name) {
    if (!header) return null;
    for (const part of header.split(';')) {
        const eq = part.indexOf('=');
        if (eq === -1) continue;
        if (part.slice(0, eq).trim() === name) {
            try {
                return decodeURIComponent(part.slice(eq + 1).trim());
            } catch {
                return null;
            }
        }
    }
    return null;
}

async function authenticate(socket, next) {
    try {
        const token = readCookie(socket.handshake.headers.cookie, 'token');
        const user = token ? await resolveSession(token) : null;
        if (!user) return next(new Error('unauthorized'));
        socket.data.user = user;
        next();
    } catch (err) {
        console.error('Socket auth failed:', err);
        next(new Error('unauthorized'));
    }
}

function init(httpServer) {
    io = new Server(httpServer, {
        cors: {
            origin: config.frontendUrl,
            methods: ['GET', 'POST'],
            credentials: true,
        },
        maxHttpBufferSize: 1e5, // clients don't send payloads; keep frames small
    });

    io.use(authenticate);

    io.on('connection', (socket) => {
        socket.join(userRoom(socket.data.user.userId));
    });

    if (!config.isTest) console.log('✅ Socket.io ready (authenticated, in-memory adapter)');
    return io;
}

function getIO() {
    if (!io) throw new Error('Socket.io not initialized!');
    return io;
}

/** Push an event to one user's sockets. Never throws: real-time is best-effort. */
function emitToUser(userId, event, payload) {
    if (!io || userId === undefined || userId === null) return false;
    io.to(userRoom(userId)).emit(event, payload);
    return true;
}

/** The frontend listens for "notification" (NotificationContext.jsx). */
function notifyUser(userId, notification) {
    return emitToUser(userId, 'notification', notification);
}

/** Close the server (tests / graceful shutdown). */
function close() {
    if (!io) return Promise.resolve();
    const current = io;
    io = undefined;
    return new Promise((resolve) => current.close(() => resolve()));
}

module.exports = { init, getIO, emitToUser, notifyUser, close };
