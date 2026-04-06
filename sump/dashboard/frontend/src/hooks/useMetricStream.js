import { useState, useEffect, useRef, useCallback } from 'react';

export function useMetricStream(isLive = false) {
  const [metrics, setMetrics] = useState({
    latency: { mlc: [], executorch: [] },
    throughput: { mlc: [], executorch: [] },
    memory: { mlc: [], executorch: [] },
    cpu: { mlc: [], executorch: [] },
    gpu: { mlc: [], executorch: [] },
    thermal: { mlc: [], executorch: [] },
    power: { mlc: [], executorch: [] },
    perOp: { mlc: [], executorch: [] },
  });
  const [isConnected, setIsConnected] = useState(false);
  const wsRef = useRef(null);
  const reconnectTimer = useRef(null);

  const connect = useCallback(() => {
    if (!isLive) return;

    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const wsUrl = `${protocol}//${window.location.host}/ws/live`;

    const ws = new WebSocket(wsUrl);
    wsRef.current = ws;

    ws.onopen = () => {
      setIsConnected(true);
      ws.send(JSON.stringify({ type: 'subscribe', categories: [] }));
    };

    ws.onmessage = (event) => {
      try {
        const data = JSON.parse(event.data);
        if (data.type === 'pong') return;
        processEvent(data);
      } catch (e) {
        // ignore parse errors
      }
    };

    ws.onclose = () => {
      setIsConnected(false);
      if (isLive) {
        reconnectTimer.current = setTimeout(connect, 2000);
      }
    };

    ws.onerror = () => {
      ws.close();
    };
  }, [isLive]);

  const processEvent = useCallback((event) => {
    const { category, key, value, backend, timestamp_ns } = event;
    const backendKey = backend === 'mlc' ? 'mlc' : 'executorch';
    const point = { ts: timestamp_ns, value, key };

    setMetrics((prev) => {
      const updated = { ...prev };
      const categoryMap = {
        LATENCY: 'latency',
        THROUGHPUT: 'throughput',
        MEMORY: 'memory',
        CPU: 'cpu',
        GPU: 'gpu',
        POWER_THERMAL: key?.includes('temp') ? 'thermal' : 'power',
      };

      const bucket = categoryMap[category] || 'latency';
      if (updated[bucket]) {
        const arr = [...(updated[bucket][backendKey] || []), point];
        if (arr.length > 500) arr.splice(0, arr.length - 500);
        updated[bucket] = { ...updated[bucket], [backendKey]: arr };
      }

      return updated;
    });
  }, []);

  useEffect(() => {
    if (isLive) {
      connect();
    } else {
      if (wsRef.current) {
        wsRef.current.close();
        wsRef.current = null;
      }
      clearTimeout(reconnectTimer.current);
      setIsConnected(false);
    }

    return () => {
      if (wsRef.current) wsRef.current.close();
      clearTimeout(reconnectTimer.current);
    };
  }, [isLive, connect]);

  useEffect(() => {
    if (!isConnected) return;
    const interval = setInterval(() => {
      if (wsRef.current?.readyState === WebSocket.OPEN) {
        wsRef.current.send(JSON.stringify({ type: 'ping' }));
      }
    }, 15000);
    return () => clearInterval(interval);
  }, [isConnected]);

  return { metrics, isConnected };
}
