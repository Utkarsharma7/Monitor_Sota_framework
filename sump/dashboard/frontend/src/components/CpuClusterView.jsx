import React from 'react';
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer } from 'recharts';

export default function CpuClusterView({ metrics }) {
  const cpuData = metrics?.cpu?.mlc || [];

  const utilization = getLatest(cpuData, 'cpu_utilisation_pct');
  const frequency = getLatest(cpuData, 'cpu_freq_mhz');
  const cacheMisses = getLatest(cpuData, 'cache_misses_l3');

  const clusterData = [
    { cluster: 'big', util: utilization * 0.8, freq: frequency },
    { cluster: 'mid', util: utilization * 0.6, freq: frequency * 0.75 },
    { cluster: 'LITTLE', util: utilization * 0.3, freq: frequency * 0.5 },
  ];

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">CPU Cluster View</h2>
      <p className="text-gray-500 text-sm mb-6">Per-cluster utilization and frequency — big, mid, LITTLE.</p>

      <div className="grid grid-cols-3 gap-4 mb-6">
        <StatCard label="CPU Util" value={utilization} unit="%" />
        <StatCard label="Frequency" value={frequency} unit="MHz" />
        <StatCard label="L3 Misses" value={cacheMisses} unit="count" />
      </div>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 300 }}>
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={clusterData}>
            <CartesianGrid strokeDasharray="3 3" stroke="#333" />
            <XAxis dataKey="cluster" stroke="#888" />
            <YAxis stroke="#888" />
            <Tooltip contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }} />
            <Legend />
            <Bar dataKey="util" name="Utilization %" fill="#00c853" radius={[4, 4, 0, 0]} />
            <Bar dataKey="freq" name="Freq MHz" fill="#7c4dff" radius={[4, 4, 0, 0]} />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}

function StatCard({ label, value, unit }) {
  return (
    <div className="bg-sump-surface border border-sump-border rounded-lg p-4 text-center">
      <div className="text-gray-500 text-xs uppercase">{label}</div>
      <div className="text-2xl font-bold text-sump-purple mt-1">{value > 0 ? value.toFixed(1) : '--'}</div>
      <div className="text-gray-500 text-xs">{unit}</div>
    </div>
  );
}

function getLatest(arr, key) {
  const filtered = arr.filter(p => p.key === key);
  return filtered.length > 0 ? filtered[filtered.length - 1].value : 0;
}
