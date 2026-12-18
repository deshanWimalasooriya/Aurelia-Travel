// @vitest-environment jsdom
import { describe, it, expect, beforeEach } from 'vitest';
import {
  attachApiHeaders, clearAccessToken, getAccessToken, isApiRequest, purgeLegacyTokenStorage, setAccessToken,
} from '../services/authToken.js';

const API = 'http://localhost:8080/api';

describe('in-memory access token (NS-06)', () => {
  beforeEach(() => clearAccessToken());

  it('is held in memory, never written to storage', () => {
    setAccessToken('jwt-1');
    expect(getAccessToken()).toBe('jwt-1');
    expect(localStorage.getItem('token')).toBeNull();
    clearAccessToken();
    expect(getAccessToken()).toBeNull();
  });

  it('purges tokens left in storage by older versions', () => {
    localStorage.setItem('token', 'old');
    sessionStorage.setItem('token', 'old');
    localStorage.setItem('theme', 'dark');
    purgeLegacyTokenStorage();
    expect(localStorage.getItem('token')).toBeNull();
    expect(sessionStorage.getItem('token')).toBeNull();
    expect(localStorage.getItem('theme')).toBe('dark');
  });
});

describe('isApiRequest', () => {
  it('matches our API with relative and absolute urls', () => {
    expect(isApiRequest('/auth/login', API, API)).toBe(true);
    expect(isApiRequest('auth/me', API, API)).toBe(true);
    expect(isApiRequest(`${API}/users/1`, undefined, API)).toBe(true);
    expect(isApiRequest(API, undefined, API)).toBe(true);
  });

  it('rejects other hosts and look-alike paths', () => {
    expect(isApiRequest('https://api.cloudinary.com/v1_1/x/image/upload', undefined, API)).toBe(false);
    expect(isApiRequest('http://localhost:8080/apix/users', undefined, API)).toBe(false);
    expect(isApiRequest('http://localhost:8080.evil.test/api/users', undefined, API)).toBe(false);
    expect(isApiRequest('//evil.test/api', API, API)).toBe(false);
  });
});

describe('attachApiHeaders', () => {
  beforeEach(() => clearAccessToken());

  it('adds the CSRF header and token to API requests', () => {
    setAccessToken('jwt-2');
    const config = attachApiHeaders({ url: '/bookings', baseURL: API, headers: {} });
    expect(config.headers['X-Requested-With']).toBe('XMLHttpRequest');
    expect(config.headers.Authorization).toBe('Bearer jwt-2');
  });

  it('does not overwrite an explicit Authorization header', () => {
    setAccessToken('jwt-3');
    const config = attachApiHeaders({ url: `${API}/x`, headers: { Authorization: 'Bearer other' } });
    expect(config.headers.Authorization).toBe('Bearer other');
  });

  it('sends nothing to third-party hosts', () => {
    setAccessToken('jwt-4');
    const config = attachApiHeaders({ url: 'https://api.cloudinary.com/upload', headers: {} });
    expect(config.headers).toEqual({});
  });

  it('adds only the CSRF header when signed in by cookie', () => {
    const config = attachApiHeaders({ url: '/auth/me', baseURL: API, headers: {} });
    expect(config.headers['X-Requested-With']).toBe('XMLHttpRequest');
    expect(config.headers.Authorization).toBeUndefined();
  });
});
