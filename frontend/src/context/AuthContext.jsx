import { createContext, useState, useEffect, useContext } from 'react'
import axios from 'axios'
import { useNavigate } from 'react-router-dom'
import { normalizeUser, validateStoredAuth } from '../utils/normalizeUser'

export const AuthContext = createContext()

const API_URL = `${import.meta.env.VITE_API_URL || 'http://localhost:8080/api'}/auth`;

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(() => validateStoredAuth())
  const [loading, setLoading] = useState(true)
  const navigate = useNavigate()

  // 1. CHECK SESSION
  const checkAuth = async () => {
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      const res = await axios.get(`${API_URL}/me`, {
        headers,
        withCredentials: true 
      });

      if (res.data?.success) {
        const userData = normalizeUser(res.data);
        setUser(userData);
        if (userData) {
          localStorage.setItem('user', JSON.stringify(userData));
        }
      } else {
        setUser(null);
        localStorage.removeItem('user');
      }
    } catch {
      setUser(null);
    } finally {
      setLoading(false);
    }
  }

  // 2. LOGIN FUNCTION (Auto-Redirects to Profile)
  const login = async (credentials) => {
    try {
      const res = await axios.post(`${API_URL}/auth`, credentials, {
        withCredentials: true 
      });

      if (res.data.success) {
        if (res.data.token) {
          localStorage.setItem('token', res.data.token);
        }
        const validUser = normalizeUser(res.data);
        if (validUser) {
            localStorage.setItem('user', JSON.stringify(validUser));
            setUser(validUser);
            navigate('/profile'); 
            return { success: true };
        }
      }

      // ✅ FIX: Handle case where API returns 200 but success is false
      return { 
        success: false, 
        message: res.data.message || 'Login failed' 
      };
    } catch (err) {
      console.error("Login Error:", err);
      return { 
        success: false, 
        message: err.response?.data?.message || 'Login failed' 
      };
    }
  }

  // 3. LOGOUT FUNCTION (Auto-Redirects to Auth)
  const logout = async () => {
    try {
      await axios.post(`${API_URL}/logout`, {}, { withCredentials: true });
    } catch (err) {
      console.error(err);
    } finally {
      localStorage.removeItem('token');
      localStorage.removeItem('user');
      sessionStorage.removeItem('token');
      setUser(null);
      navigate('/auth'); 
    }
  }

  useEffect(() => {
    checkAuth();
  }, []);

  return (
    <AuthContext.Provider value={{ user, loading, login, logout, checkAuth }}>
      {!loading && children}
    </AuthContext.Provider>
  )
}

export const useAuth = () => {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider')
  }
  return context
}