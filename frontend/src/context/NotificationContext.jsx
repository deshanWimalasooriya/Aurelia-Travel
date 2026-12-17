import { createContext, useContext, useState, useEffect } from 'react';
import api, { toArray } from '../services/api';
import { useUser } from './userContext';
import { subscribeToPostgresInserts } from "../services/supabaseRealtime";

const NotificationContext = createContext();

export const NotificationProvider = ({ children }) => {
  const { user } = useUser();
  const [notifications, setNotifications] = useState([]);
  const [unreadCount, setUnreadCount] = useState(0);

  const fetchNotifications = async () => {
    if (!user) return;
    try {
      const res = await api.get('/notifications');
      if (res.data?.success) {
        setNotifications(toArray(res.data, 'notifications'));
        setUnreadCount(Number(res.data.unreadCount ?? 0));
      }
    } catch {
      setNotifications([]);
    }
  };

  useEffect(() => {
    if (!user?.id) return;

    fetchNotifications();

    const channel = subscribeToPostgresInserts({
      table: 'notifications',
      filter: `user_id=eq.${user.id}`,
      onInsert: (newNotif) => {
        setNotifications(prev => [newNotif, ...prev]);
        setUnreadCount(prev => prev + 1);
      },
    });

    return () => channel.unsubscribe();
  }, [user?.id]);

  const markAsRead = async (id) => {
    setNotifications(prev => prev.map(n => n.id === id ? { ...n, is_read: 1 } : n));
    setUnreadCount(prev => Math.max(0, prev - 1));
    await api.put(`/notifications/${id}/read`);
  };

  const markAllAsRead = async () => {
    setNotifications(prev => prev.map(n => ({ ...n, is_read: 1 })));
    setUnreadCount(0);
    await api.put('/notifications/read-all');
  };

  return (
    <NotificationContext.Provider value={{ notifications, unreadCount, markAsRead, markAllAsRead, fetchNotifications }}>
      {children}
    </NotificationContext.Provider>
  );
};

export const useNotifications = () => useContext(NotificationContext);