import axios from 'axios';
import { attachApiHeaders } from './authToken';
import {
  normalizeHotel,
  normalizeRoom,
  resolveOfflineFallbackResponse,
} from '../data/fallbackData';
export { toArray } from '../utils/toArray';

const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080/api';
const OFFLINE_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_OFFLINE_FALLBACK === 'true';

// 1. CREATE AXIOS INSTANCE
const api = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Some modules call axios directly instead of this instance; they get the same API-only
// headers (CSRF header + in-memory token). Requests to other hosts are left untouched.
axios.interceptors.request.use(attachApiHeaders);

// 2. REQUEST INTERCEPTOR (Attach CSRF header + in-memory Bearer token + FormData support)
api.interceptors.request.use(
  (config) => {
    attachApiHeaders(config);
    if (config.data instanceof FormData) {
      delete config.headers['Content-Type'];
    }
    return config;
  },
  (error) => Promise.reject(error)
);

function normalizeHotelPayload(response) {
  const url = String(response?.config?.url || '');
  const payload = response?.data;
  if (!payload || typeof payload !== 'object') return response;

  if (url.includes('/hotels')) {
    if (Array.isArray(payload.data)) {
      payload.data = payload.data.map(normalizeHotel);
    } else if (payload.data && typeof payload.data === 'object' && payload.data.name) {
      payload.data = normalizeHotel(payload.data);
    } else if (Array.isArray(payload)) {
      response.data = payload.map(normalizeHotel);
    }
  } else if (url.includes('/rooms/hotel')) {
    if (Array.isArray(payload.data)) {
      payload.data = payload.data.map(normalizeRoom);
    } else if (Array.isArray(payload)) {
      response.data = payload.map(normalizeRoom);
    }
  }
  return response;
}

// 3. RESPONSE INTERCEPTOR (Field Normalization + Offline Fallback + Silent /auth/me Handling)
api.interceptors.response.use(
  (response) => normalizeHotelPayload(response),
  (error) => {
    const reqUrl = String(error?.config?.url || '');
    const isNetworkOrCorsError =
      !error.response ||
      error.code === 'ERR_NETWORK' ||
      error.message === 'Network Error';

    // Suppress noisy unhandled /auth/me errors when offline or unauthenticated
    if (reqUrl.includes('/auth/me') && (error.response?.status === 401 || isNetworkOrCorsError)) {
      return Promise.resolve({
        status: 200,
        data: { success: false, authenticated: false, user: null, data: null },
        config: error.config,
      });
    }

    // Serve realistic Sri Lanka offline fallback when backend is unreachable
    if (OFFLINE_FALLBACK_ENABLED && isNetworkOrCorsError) {
      const fallbackBody = resolveOfflineFallbackResponse(error.config);
      if (fallbackBody) {
        return Promise.resolve({
          status: 200,
          statusText: 'OK (Offline Fallback)',
          data: fallbackBody,
          headers: {},
          config: error.config,
        });
      }
    }

    if (error.response && error.response.status === 401 && !reqUrl.includes('/auth/me')) {
      console.warn('Session expired or invalid. Please login again.');
    }
    return Promise.reject(error);
  }
);

// --- API ENDPOINT COLLECTIONS ---

export const authAPI = {
  login: (data) => api.post('/auth/login', data),
  register: (data) => api.post('/auth/register', data),
  logout: () => api.post('/auth/logout'),
  changePassword: (currentPassword, newPassword) =>
    api.post('/auth/change-password', { currentPassword, newPassword }),
};

export const userAPI = {
  updateProfile: (data) => api.put('/users/profile', data),
  upgradeToManager: () => api.put('/users/upgrade-to-manager', {}),
};

export const profileAPI = {
  getPreferences: () => api.get('/profile/preferences'),
  resetPreferences: () => api.delete('/profile/preferences'),
};

export const bookingAPI = {
  getMyBookings: () => api.get('/bookings/my-bookings'),
  createBooking: (data) => api.post('/bookings', data),
};

export const hotelAPI = {
  getHotels: () => api.get('/hotels'),
  getHotelById: (id) => api.get(`/hotels/${id}`),
  searchHotels: (params) => api.get('/hotels/search', { params }),
  getTopRated: () => api.get('/hotels/top-rated'),
  getNewest: () => api.get('/hotels/newest'),
};

export const smartPlanAPI = {
  generate: (data) => api.post('/smart-plan/generate', data),
  extend: (data) => api.post('/smart-plan/extend', data),
  getAlternatives: (params) => api.get('/smart-plan/alternatives', { params }),
};

export const adminLocationAPI = {
  list: (params) => api.get('/admin/locations', { params }),
  create: (data) => api.post('/admin/locations', data),
  update: (id, data) => api.put(`/admin/locations/${id}`, data),
  remove: (id) => api.delete(`/admin/locations/${id}`),
  exportCsv: () => api.get('/admin/locations/export', { responseType: 'blob' }),
};

export const tripAPI = {
  saveTrip: (data) => api.post('/trips/save', data),
  getMyTrips: () => api.get('/trips/my-trips'),
  getTripsByStatus: (status) => api.get('/trips/me', { params: status ? { status } : {} }),
  renameTrip: (id, title) => api.patch(`/trips/${id}/rename`, { title }),
  reuseTrip: (id, data = {}) => api.post(`/trips/${id}/reuse`, data),
  startTrip: (id) => api.post(`/trips/${id}/start`),
  completeTrip: (id) => api.post(`/trips/${id}/complete`),
  updateLocation: (id, coords) => api.patch(`/trips/${id}/location`, coords),
  customizeTrip: (id, data) => api.put(`/trips/${id}/customize`, data),
  getEditView: (id) => api.get(`/trips/${id}/edit-view`),
  createProposal: (id, edits) => api.post(`/trips/${id}/proposals`, { edits }),
  applyProposal: (id, proposalId) => api.post(`/trips/${id}/proposals/${proposalId}/apply`),
  dismissProposal: (id, proposalId) => api.delete(`/trips/${id}/proposals/${proposalId}`),
  deleteTrip: (id) => api.delete(`/trips/${id}`),
  shareTrip: (id) => api.post(`/trips/${id}/share`),
  unshareTrip: (id) => api.delete(`/trips/${id}/share`),
  getSharedTrip: (uuid) => api.get(`/trips/shared/${uuid}`),
  sendFeedback: (data) => api.post('/trips/feedback', data),
};

export default api;
