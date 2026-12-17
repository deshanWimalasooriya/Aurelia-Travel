/**
 * Lightweight zero-dependency Supabase Realtime (Phoenix Channels WebSocket) adapter.
 * Delays WebSocket opening slightly so React StrictMode immediate unmount/remount cycles
 * do not trigger browser "WebSocket is closed before the connection is established" errors.
 */

const SUPABASE_URL = import.meta.env.VITE_SUPABASE_URL || '';
const SUPABASE_ANON_KEY = import.meta.env.VITE_SUPABASE_ANON_KEY || '';

function buildRealtimeWsUrl() {
  if (!SUPABASE_URL || !SUPABASE_ANON_KEY) return null;
  const wsBase = SUPABASE_URL.replace(/^https:\/\//i, 'wss://').replace(/^http:\/\//i, 'ws://').replace(/\/+$/, '');
  return `${wsBase}/realtime/v1/websocket?apikey=${encodeURIComponent(SUPABASE_ANON_KEY)}&vsn=1.0.0`;
}

/**
 * Subscribes to Postgres INSERT changes on a public Supabase table with an optional column filter.
 * Gracefully no-ops if credentials are unset or unmounted before handshake completes.
 */
export function subscribeToPostgresInserts({ table, filter, onInsert }) {
  const wsUrl = buildRealtimeWsUrl();
  if (!wsUrl) {
    return {
      isConnected: false,
      unsubscribe: () => {},
    };
  }

  let socket = null;
  let heartbeatTimer = null;
  let refCounter = 1;
  let closedByUser = false;
  const topic = `realtime:public:${table}`;

  const connectTimer = setTimeout(() => {
    if (closedByUser) return;
    try {
      socket = new WebSocket(wsUrl);

      socket.onopen = () => {
        if (closedByUser) {
          socket.close();
          return;
        }
        const joinPayload = {
          topic,
          event: 'phx_join',
          payload: {
            config: {
              broadcast: { self: false },
              presence: { key: '' },
              postgres_changes: [
                {
                  event: 'INSERT',
                  schema: 'public',
                  table,
                  ...(filter ? { filter } : {}),
                },
              ],
            },
          },
          ref: String(refCounter++),
        };
        socket.send(JSON.stringify(joinPayload));

        heartbeatTimer = setInterval(() => {
          if (socket && socket.readyState === WebSocket.OPEN) {
            socket.send(
              JSON.stringify({
                topic: 'phoenix',
                event: 'heartbeat',
                payload: {},
                ref: String(refCounter++),
              })
            );
          }
        }, 25000);
      };

      socket.onmessage = (event) => {
        try {
          const msg = JSON.parse(event.data);
          if (msg.event === 'postgres_changes') {
            const record = msg?.payload?.data?.record || msg?.payload?.record;
            if (record && typeof onInsert === 'function') {
              onInsert(record);
            }
          }
        } catch {
          // Ignore malformed frames
        }
      };

      socket.onerror = () => {
        // Silence transient WebSocket disconnect errors on navigation/offline mode
      };
    } catch {
      // Ignore WebSocket initialization errors
    }
  }, 150);

  return {
    isConnected: true,
    unsubscribe: () => {
      closedByUser = true;
      clearTimeout(connectTimer);
      if (heartbeatTimer) clearInterval(heartbeatTimer);
      // Only close cleanly once open; CONNECTING sockets self-close inside onopen above
      if (socket && socket.readyState === WebSocket.OPEN) {
        try {
          socket.close();
        } catch {
          // Ignore
        }
      }
    },
  };
}
