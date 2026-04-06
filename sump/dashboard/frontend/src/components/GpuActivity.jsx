import React from 'react';
import { LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer } from 'recharts';

export default function GpuActivity({ metrics }) {
  const gpuData = metrics?.gpu?.mlc || [];
  const busyHistory = gpuData.filter(p => p.key === 'gpu_busy_pct').map((p, i) => ({ idx: i, value: p.value }));
  const freqHistory = gpuData.filter(p => p.key === 'gpu_freq_mhz').map((p, i) => ({ idx: i, value: p.value }));

  const latestBusy = busyHistory.length > 0 ? busyHistory[busyHistory.length - 1].value : 0;
  const latestFreq = freqHistory.length > 0 ? freqHistory[freqHistory.length - 1].value : 0;
  const latestVram = getLatest(gpuData, 'gpu_vram_mb');

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">GPU Activity</h2>
      <p className="text-gray-500 text-sm mb-6">Adreno / Vulkan utilization, frequency, and VRAM.</p>

      <div className="grid grid-cols-3 gap-4 mb-6">
        <StatCard label="GPU Busy" value={latestBusy} unit="%" color="text-sump-orange" />
        <StatCard label="GPU Freq" value={latestFreq} unit="MHz" color="text-sump-blue" />
        <StatCard label="GPU VRAM" value={latestVram} unit="MB" color="text-sump-purple" />
      </div>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 300 }}>
        {busyHistory.length > 1 ? (
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={busyHistory}>
              <CartesianGrid strokeDasharray="3 3" stroke="#333" />
              <XAxis dataKey="idx" stroke="#888" />
              <YAxis stroke="#888" domain={[0, 100]} />
              <Tooltip contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }} />
              <Line type="monotone" dataKey="value" name="GPU Busy %" stroke="#ff6d00" strokeWidth={2} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        ) : (
          <div className="h-full flex items-center justify-center text-gray-500">
            Waiting for GPU data...
          </div>
        )}
      </div>
    </div>
  );
}

function StatCard({ label, value, unit, color = 'text-sump-green' }) {
  return (
    <div className="bg-sump-surface border border-sump-border rounded-lg p-4 text-center">
      <div className="text-gray-500 text-xs uppercase">{label}</div>
      <div className={`text-2xl font-bold ${color} mt-1`}>{value > 0 ? value.toFixed(1) : '--'}</div>
      <div className="text-gray-500 text-xs">{unit}</div>
    </div>
  );
}

function getLatest(arr, key) {
  const filtered = arr.filter(p => p.key === key);
  return filtered.length > 0 ? filtered[filtered.length - 1].value : 0;
}
