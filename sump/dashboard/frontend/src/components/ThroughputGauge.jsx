import React, { useMemo } from 'react';
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer } from 'recharts';

export default function ThroughputGauge({ metrics }) {
  const mlcTps = metrics?.throughput?.mlc?.filter(p => p.key === 'tokens_per_second') || [];
  const etTps = metrics?.throughput?.executorch?.filter(p => p.key === 'tokens_per_second') || [];

  const stats = useMemo(() => {
    const calc = (arr) => {
      if (!arr.length) return { current: 0, p50: 0, p95: 0, avg: 0 };
      const vals = arr.map(p => p.value).sort((a, b) => a - b);
      return {
        current: vals[vals.length - 1] || 0,
        avg: vals.reduce((s, v) => s + v, 0) / vals.length,
        p50: vals[Math.floor(vals.length * 0.5)] || 0,
        p95: vals[Math.floor(vals.length * 0.95)] || 0,
      };
    };
    return { mlc: calc(mlcTps), et: calc(etTps) };
  }, [mlcTps, etTps]);

  const barData = [
    { name: 'Avg', MLC: stats.mlc.avg, ExecuTorch: stats.et.avg },
    { name: 'P50', MLC: stats.mlc.p50, ExecuTorch: stats.et.p50 },
    { name: 'P95', MLC: stats.mlc.p95, ExecuTorch: stats.et.p95 },
  ];

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">Throughput</h2>
      <p className="text-gray-500 text-sm mb-6">Live tokens/second with percentile bands.</p>

      <div className="grid grid-cols-2 gap-4 mb-6">
        <GaugeCard label="MLC-LLM" value={stats.mlc.current} color="text-sump-green" />
        <GaugeCard label="ExecuTorch" value={stats.et.current} color="text-sump-blue" />
      </div>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 300 }}>
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={barData}>
            <CartesianGrid strokeDasharray="3 3" stroke="#333" />
            <XAxis dataKey="name" stroke="#888" />
            <YAxis stroke="#888" label={{ value: 'tok/s', angle: -90, position: 'insideLeft' }} />
            <Tooltip contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }} />
            <Legend />
            <Bar dataKey="MLC" fill="#00c853" radius={[4, 4, 0, 0]} />
            <Bar dataKey="ExecuTorch" fill="#2979ff" radius={[4, 4, 0, 0]} />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}

function GaugeCard({ label, value, color }) {
  return (
    <div className="bg-sump-surface border border-sump-border rounded-lg p-6 text-center">
      <div className="text-gray-500 text-xs uppercase tracking-wider mb-1">{label}</div>
      <div className={`text-4xl font-bold ${color}`}>{value > 0 ? value.toFixed(1) : '--'}</div>
      <div className="text-gray-500 text-xs mt-1">tok/s</div>
    </div>
  );
}
