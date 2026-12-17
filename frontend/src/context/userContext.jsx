import { createContext, useState, useEffect, useContext } from 'react'
import axios from 'axios'
import { normalizeUser, validateStoredAuth } from '../utils/normalizeUser'

const UserContext = createContext();

export const UserProvider = ({ children }) => {
  const [user, setUser] = useState(() => validateStoredAuth());
  const [loading, setLoading] = useState(true);

  const isAdmin = user?.role === 'admin' || user?.isAdmin === true;
  const isManager = user?.role === 'hotel_manager' || user?.isManager === true;

  const fetchUser = async () => {
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      const response = await axios.get(`${import.meta.env.VITE_API_URL || 'http://localhost:8080/api'}/auth/me`, {
        headers,
        withCredentials: true
      });
      
      if (response.data?.success) {
        const normalized = normalizeUser(response.data);
        setUser(normalized);
        if (normalized) {
          localStorage.setItem('user', JSON.stringify(normalized));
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
  };

  const refreshUser = async () => {
    await fetchUser();
  };

  const clearUser = () => {
    setUser(null);
    localStorage.removeItem('user');
    localStorage.removeItem('token');
  };

  useEffect(() => {
    fetchUser();
  }, []);

  return (
    // Pass 'isManager' down in the value object
    <UserContext.Provider value={{ user, isAdmin, isManager, loading, refreshUser, clearUser }}>
      {children}
    </UserContext.Provider>
  );
};

export const useUser = () => {
  const context = useContext(UserContext);
  if (!context) {
    throw new Error('useUser must be used within UserProvider');
  }
  return context;
};