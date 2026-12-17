import { useEffect, useRef } from 'react';

const GOOGLE_CLIENT_ID =
  import.meta.env.VITE_GOOGLE_CLIENT_ID ||
  '809939730510-4iorg9k6fk7nrder6s08c8f6po8efhlv.apps.googleusercontent.com';

// Module-level singleton guards so google.accounts.id.initialize() runs strictly once
// even across React 19 StrictMode double-mounts and route transitions.
let gsiInitialized = false;
let activeSuccessHandler = null;
let activeErrorHandler = null;

/**
 * Renders the official Google Sign-In button while ensuring GSI initializes only once globally.
 */
export default function GoogleSignInButton({
  onSuccess,
  onError,
  theme = 'outline',
  size = 'large',
  width = 220,
}) {
  const containerRef = useRef(null);
  const onSuccessRef = useRef(onSuccess);
  const onErrorRef = useRef(onError);

  useEffect(() => {
    onSuccessRef.current = onSuccess;
    onErrorRef.current = onError;
    activeSuccessHandler = (response) => onSuccessRef.current?.(response);
    activeErrorHandler = () => onErrorRef.current?.();
  }, [onSuccess, onError]);

  useEffect(() => {
    let cancelled = false;
    let pollTimer = null;

    const initAndRender = () => {
      if (cancelled || !containerRef.current) return false;
      const gsi = window.google?.accounts?.id;
      if (!gsi) return false;

      if (!gsiInitialized) {
        try {
          gsi.initialize({
            client_id: GOOGLE_CLIENT_ID,
            callback: (credentialResponse) => {
              if (credentialResponse?.credential) {
                activeSuccessHandler?.(credentialResponse);
              } else {
                activeErrorHandler?.();
              }
            },
          });
          gsiInitialized = true;
        } catch (err) {
          console.error('Google Identity initialization error:', err);
        }
      }

      containerRef.current.innerHTML = '';
      gsi.renderButton(containerRef.current, {
        type: 'standard',
        theme,
        size,
        width: Number(width) || 220,
      });
      return true;
    };

    if (!initAndRender()) {
      pollTimer = setInterval(() => {
        if (initAndRender()) {
          clearInterval(pollTimer);
        }
      }, 150);
    }

    return () => {
      cancelled = true;
      if (pollTimer) clearInterval(pollTimer);
    };
  }, [theme, size, width]);

  return (
    <div
      ref={containerRef}
      style={{ display: 'flex', justifyContent: 'center', minHeight: '42px' }}
    />
  );
}
