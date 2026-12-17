/**
 * Normalizes backend auth user payloads across legacy Node.js & Spring Boot contracts,
 * providing safe null-checked helpers for display names, initials, roles, and stored JWT tokens.
 */

export function safeInitial(value, fallback = 'G') {
  const str = typeof value === 'string' ? value.trim() : String(value ?? '').trim();
  if (!str) return fallback;
  return str.charAt(0).toUpperCase();
}

export function getUserDisplayName(user, fallback = 'Traveler') {
  if (!user || typeof user !== 'object') return fallback;
  const combined = [user.first_name || user.firstName, user.last_name || user.lastName]
    .filter(Boolean)
    .join(' ')
    .trim();
  const raw =
    user.name ||
    user.fullName ||
    user.full_name ||
    user.username ||
    combined ||
    (user.email ? String(user.email).split('@')[0] : '');
  const cleaned = String(raw || '').trim();
  if (!cleaned || /^debug(\s+user)?$/i.test(cleaned)) {
    return fallback;
  }
  return cleaned;
}

export function getUserInitial(user, fallback = 'T') {
  const name = getUserDisplayName(user, '');
  if (name) return name.charAt(0).toUpperCase();
  if (user?.email) return String(user.email).trim().charAt(0).toUpperCase();
  return fallback;
}

export function formatRoleLabel(role) {
  if (!role || typeof role !== 'string') return 'Traveler';
  const cleaned = role.trim();
  if (!cleaned) return 'Traveler';
  const upper = cleaned.toUpperCase();
  if (upper === 'HOTEL_MANAGER' || upper === 'HOTELMANAGER') return 'Hotel Partner';
  if (upper === 'ADMIN' || upper === 'SUPER_ADMIN') return 'Admin';
  if (upper === 'USER') return 'Traveler';
  return cleaned.charAt(0).toUpperCase() + cleaned.slice(1).toLowerCase();
}

export function normalizeUser(raw) {
  if (!raw || typeof raw !== 'object') return null;

  // Unwrap nested auth payloads if passed directly
  const u = raw.user && typeof raw.user === 'object'
    ? raw.user
    : raw.data && typeof raw.data === 'object' && !Array.isArray(raw.data) && (raw.data.email || raw.data.id)
      ? raw.data
      : raw;

  if (!u || (!u.id && !u.email && !u.username && !u.name && !u.first_name && !u.firstName)) {
    return null;
  }

  const first = String(u.first_name || u.firstName || '').trim();
  const last = String(u.last_name || u.lastName || '').trim();
  const combined = `${first} ${last}`.trim();
  const emailPrefix = u.email ? String(u.email).split('@')[0] : '';
  const displayName =
    String(u.fullName || u.full_name || u.name || u.username || combined || emailPrefix || 'Traveler').trim();

  const rawRole = String(u.normalizedRole || u.role || 'user').trim().toUpperCase();
  const isAdmin = Boolean(u.isAdmin) || rawRole === 'ADMIN' || rawRole === 'SUPER_ADMIN';
  const isManager = Boolean(u.isManager) || isAdmin || rawRole === 'HOTEL_MANAGER' || rawRole === 'HOTELMANAGER';
  const avatar = u.avatarUrl || u.avatar_url || u.profile_image || u.picture || null;

  return {
    ...u,
    id: u.id ?? null,
    name: displayName,
    fullName: displayName,
    full_name: displayName,
    username: displayName,
    first_name: first || displayName.split(' ')[0] || 'Traveler',
    last_name: last,
    firstName: first || displayName.split(' ')[0] || 'Traveler',
    lastName: last,
    email: u.email || '',
    role: String(u.role || rawRole.toLowerCase()).toLowerCase(),
    roleLabel: formatRoleLabel(u.role || rawRole),
    avatarUrl: avatar,
    avatar_url: avatar,
    profile_image: avatar,
    isAdmin,
    isManager,
  };
}

/**
 * Validates any persisted localStorage JWT token or user snapshot at startup.
 * Clears corrupted/malformed/expired values cleanly so the UI never crashes on boot.
 */
export function validateStoredAuth() {
  try {
    const token = localStorage.getItem('token');
    if (token) {
      const parts = token.split('.');
      if (parts.length !== 3 || !parts[1]) {
        localStorage.removeItem('token');
      } else {
        const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
        const payload = JSON.parse(atob(base64));
        if (payload?.exp && Date.now() >= payload.exp * 1000) {
          localStorage.removeItem('token');
        }
      }
    }
  } catch {
    localStorage.removeItem('token');
  }

  try {
    const storedUserRaw = localStorage.getItem('user');
    if (storedUserRaw) {
      const parsed = JSON.parse(storedUserRaw);
      const normalized = normalizeUser(parsed);
      if (!normalized) {
        localStorage.removeItem('user');
        return null;
      }
      return normalized;
    }
  } catch {
    localStorage.removeItem('user');
  }
  return null;
}
