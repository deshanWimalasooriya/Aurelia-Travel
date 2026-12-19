import axios from 'axios';
import { FALLBACK_PLATFORM_SETTINGS } from '../data/fallbackData';

const BASE_API = import.meta.env.VITE_API_URL || 'http://localhost:8080/api';
const OFFLINE_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_OFFLINE_FALLBACK === 'true';
const API_URL = `${BASE_API}/platform`;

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
    // Settings, read as the admin: the commission rate is left out of the public version.
    getSettings: async () => {
        try {
            const res = await axios.get(`${API_URL}/settings`, getAuthHeader());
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

    // Activity logs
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