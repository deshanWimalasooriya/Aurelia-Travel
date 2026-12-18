/**
 * Holds the API access token in memory only (NS-06).
 *
 * It used to live in localStorage, where any script that ever ran on the page (an XSS bug,
 * a compromised dependency) could read it and use it from anywhere for 7 days. Now it is
 * only kept for this tab's lifetime; after a reload the HTTP-only session cookie, which
 * scripts cannot read, keeps the user signed in.
 */
const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080/api';

let accessToken = null;

export function getAccessToken() {
  return accessToken;
}

export function setAccessToken(token) {
  accessToken = token ? String(token) : null;
}

export function clearAccessToken() {
  accessToken = null;
}

/** Removes tokens that older versions of the app left in browser storage. */
export function purgeLegacyTokenStorage() {
  try {
    localStorage.removeItem('token');
    sessionStorage.removeItem('token');
  } catch {
    // Storage can be unavailable (private mode, blocked cookies); nothing to clean then.
  }
}

const ABSOLUTE_URL = /^([a-z][a-z\d+\-.]*:)?\/\//i;

// Mirrors how axios builds the request URL: a relative url is appended to baseURL.
function resolveUrl(url, baseURL) {
  try {
    const origin = typeof window !== 'undefined' ? window.location.origin : 'http://localhost';
    const raw = String(url || '');
    const combined = baseURL && !ABSOLUTE_URL.test(raw)
      ? (raw ? `${String(baseURL).replace(/\/+$/, '')}/${raw.replace(/^\/+/, '')}` : String(baseURL))
      : raw;
    return new URL(combined, origin).href;
  } catch {
    return '';
  }
}

/** True when a request goes to our own API, so credentials are never sent to third parties. */
export function isApiRequest(url, baseURL, apiBase = API_BASE_URL) {
  const target = resolveUrl(url, baseURL);
  const api = resolveUrl('', apiBase).replace(/\/+$/, '');
  return Boolean(target && api) && (target === api || target.startsWith(`${api}/`));
}

/**
 * Axios request interceptor: for API requests only, adds the CSRF header the backend
 * requires on cookie-authenticated writes (NS-18) and the in-memory Bearer token.
 */
export function attachApiHeaders(config) {
  if (!isApiRequest(config.url, config.baseURL)) return config;
  config.headers = config.headers || {};
  config.headers['X-Requested-With'] = 'XMLHttpRequest';
  if (accessToken && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
}
