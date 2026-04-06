import React from 'react';
import { AreaChart, Area, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer } from 'recharts';

export default function MemoryHeatmap({ metrics }) {
  const mlcMem = metrics?.memory?.mlc || [];
  const etMem = metrics?.memory?.executorch || [];

  const chartData = buildMemoryTimeline(mlcMem, etMem);

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">Memory</h2>
      <p className="text-gray-500 text-sm mb-6">RSS, KV-cache, and GPU VRAM stacked over time.</p>

      <div className="grid grid-cols-3 gap-4 mb-6">
        <StatCard label="Peak RSS" value={getLatest(mlcMem, 'peak_rss_mb')} unit="MB" />
        <StatCard label="KV Cache" value={getLatest(mlcMem, 'kv_cache_mb')} unit="MB" />
        <StatCard label="GPU VRAM" value={getLatest(mlcMem, 'gpu_vram_mb')} unit="MB" />
      </div>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 350 }}>
        {chartData.length > 1 ? (
          <ResponsiveContainer width="100%" height="100%">
            <AreaChart data={chartData}>
              <CartesianGrid strokeDasharray="3 3" stroke="#333" />
              <XAxis dataKey="idx" stroke="#888" />
              <YAxis stroke="#888" label={{ value: 'MB', angle: -90, position: 'insideLeft' }} />
              <Tooltip contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }} />
              <Legend />
              <Area type="monotone" dataKey="rss" name="RSS" stackId="1" stroke="#00c853" fill="#00c853" fillOpacity={0.3} />
              <Area type="monotone" dataKey="kv_cache" name="KV Cache" stackId="1" stroke="#7c4dff" fill="#7c4dff" fillOpacity={0.3} />
              <Area type="monotone" dataKey="gpu_vram" name="GPU VRAM" stackId="1" stroke="#ff6d00" fill="#ff6d00" fillOpacity={0.3} />
            </AreaChart>
          </ResponsiveContainer>
        ) : (
          <div className="h-full flex items-center justify-center text-gray-500">
            Waiting for memory data...
          </div>
        )}
      </div>
    </div>
  );
}

function StatCard({ label, value, unit }) {
  return (
    <div className="bg-sump-surface border border-sump-border rounded-lg p-4 text-center">
      <div className="text-gray-500 text-xs uppercase">{label}</div>
      <div className="text-2xl font-bold text-sump-green mt-1">{value > 0 ? value.toFixed(1) : '--'}</div>
      <div className="text-gray-500 text-xs">{unit}</div>
    </div>
  );
}

function getLatest(arr, key) {
  const filtered = arr.filter(p => p.key === key);
  return filtered.length > 0 ? filtered[filtered.length - 1].value : 0;
}

function buildMemoryTimeline(mlc, et) {
  const combined = [...mlc, ...et].sort((a, b) => (a.ts || 0) - (b.ts || 0));
  let rss = 0, kv = 0, vram = 0;
  return combined.map((p, i) => {
    if (p.key === 'peak_rss_mb') rss = p.value;
    if (p.key === 'kv_cache_mb') kv = p.value;
    if (p.key === 'gpu_vram_mb') vram = p.value;
    return { idx: i, rss, kv_cache: kv, gpu_vram: vram };
  });
}
