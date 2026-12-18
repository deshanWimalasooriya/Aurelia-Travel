import { useEffect, useRef } from 'react';

/**
 * Calls `callback` every `intervalMs` while `enabled`, pausing while the tab is hidden and
 * catching up as soon as it becomes visible again.
 *
 * Replaces the browser's direct Supabase Realtime connection (NS-02): updates now come from
 * the API, which checks who may see each chat message and notification.
 */
export function usePolling(callback, intervalMs, enabled = true) {
  const savedCallback = useRef(callback);

  useEffect(() => {
    savedCallback.current = callback;
  }, [callback]);

  useEffect(() => {
    if (!enabled || !intervalMs) return undefined;

    const tick = () => {
      if (typeof document !== 'undefined' && document.hidden) return;
      Promise.resolve()
        .then(() => savedCallback.current())
        .catch(() => {});
    };

    const timer = setInterval(tick, intervalMs);
    const onVisible = () => {
      if (!document.hidden) tick();
    };
    document.addEventListener('visibilitychange', onVisible);

    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [intervalMs, enabled]);
}

/**
 * Keeps the previous array when a poll returns the same messages, so React does not
 * re-render (or re-scroll) every few seconds for nothing.
 */
export function keepIfUnchanged(prev, next) {
  const list = Array.isArray(next) ? next : [];
  if (!Array.isArray(prev) || prev.length !== list.length) return list;
  const lastPrev = prev[prev.length - 1];
  const lastNext = list[list.length - 1];
  if (!lastPrev && !lastNext) return prev;
  return lastPrev?.id === lastNext?.id && lastPrev?.is_read === lastNext?.is_read ? prev : list;
}
