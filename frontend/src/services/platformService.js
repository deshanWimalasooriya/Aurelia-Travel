import axios from 'axios';
import { FALLBACK_HOTELS, FALLBACK_PLATFORM_SETTINGS } from '../data/fallbackData';

const BASE_API = import.meta.env.VITE_API_URL || 'http://localhost:8080/api';
const OFFLINE_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_OFFLINE_FALLBACK === 'true';
const API_URL = `${BASE_API}/platform`;
const api = BASE_API;

// Request options for the platform API. The session token is added by the shared axios
// interceptor in services/authToken.js (in memory, never from localStorage).
const getAuthHeader = () => {
    return { 
        headers: { 
            'Content-Type': 'application/json'
        },
        withCredentials: true 
    };
};

const platformService = {
    // 1. Overview
    getOverview: async () => {
        const res = await axios.get(`${API_URL}/overview`, getAuthHeader());
        return res.data;
    },

    // 2. Hotels
    getHotels: async () => {
        try {
            const res = await axios.get(`${api}/hotels`, getAuthHeader());
            return res.data;
        } catch (err) {
            if (OFFLINE_FALLBACK_ENABLED && (!err.response || err.code === 'ERR_NETWORK')) {
                return { success: true, offlineFallback: true, data: FALLBACK_HOTELS };
            }
            throw err;
        }
    },
    updateHotelStatus: async (id, isActive) => {
        const res = await axios.put(`${API_URL}/hotels/${id}/status`, { is_active: isActive }, getAuthHeader());
        return res.data;
    },

    // 3. Users
    getUsers: async () => {
        const res = await axios.get(`${API_URL}/users`, getAuthHeader());
        return res.data;
    },
    manageUser: async (id, action) => { // action: 'ban' or 'delete'
        const res = await axios.post(`${API_URL}/users/${id}/action`, { action }, getAuthHeader());
        return res.data;
    },

    // 4. Finance
    getTransactions: async () => {
        const res = await axios.get(`${API_URL}/finance`, getAuthHeader());
        return res.data;
    },

    // 5. Reviews
    getReviews: async () => {
        const res = await axios.get(`${API_URL}/reviews`, getAuthHeader());
        return res.data;
    },
    deleteReview: async (id) => {
        const res = await axios.delete(`${API_URL}/reviews/${id}`, getAuthHeader());
        return res.data;
    },

    // 6. Settings
    getSettings: async () => {
        try {
            const res = await axios.get(`${API_URL}/settings/public`, getAuthHeader());
            return res.data;
        } catch (err) {
            if (OFFLINE_FALLBACK_ENABLED && (!err.response || err.code === 'ERR_NETWORK')) {
                return { success: true, offlineFallback: true, data: FALLBACK_PLATFORM_SETTINGS };
            }
            throw err;
        }
    },
    updateSettings: async (settings) => {
        const res = await axios.put(`${API_URL}/settings`, settings, getAuthHeader());
        return res.data;
    },

    // ✅ NEW: Activity Logs
    getLogs: async (params) => {
        // params: { search, date, action }
        const res = await axios.get(`${API_URL}/logs`, { 
            ...getAuthHeader(),
            params 
        });
        return res.data;
    }
};

export default platformService;