import { io } from 'socket.io-client';

// The socket server is the API's origin (VITE_API_URL without the /api path).
// The session cookie is sent with the handshake; the server rejects the
// connection if it is missing, so only connect when a user is logged in.
const API_URL = import.meta.env.VITE_API_URL || 'http://localhost:5000/api';
export const SOCKET_URL = new URL(API_URL, window.location.origin).origin;

export function connectSocket() {
  return io(SOCKET_URL, {
    withCredentials: true,
    transports: ['websocket', 'polling'],
  });
}
