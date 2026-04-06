import React from 'react';
import { LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer } from 'recharts';

export default function ThermalPower({ metrics }) {
  const thermalData = metrics?.thermal?.mlc || [];
  const powerData = metrics?.power?.mlc || [];

  const cpuTemps = thermalData.filter(p => p.key === 'cpu_temp_celsius').map((p, i) => ({ idx: i, value: p.value }));
  const gpuTemps = thermalData.filter(p => p.key === 'gpu_temp_celsius').map((p, i) => ({ idx: i, value: p.value }));
  const drainData = powerData.filter(p => p.key === 'battery_drain_ma').map((p, i) => ({ idx: i, value: p.value }));

  const maxLen = Math.max(cpuTemps.length, gpuTemps.length, drainData.length, 1);
  const chartData = Array.from({ length: maxLen }, (_, i) => ({
    idx: i,
    cpu_temp: cpuTemps[i]?.value ?? null,
    gpu_temp: gpuTemps[i]?.value ?? null,
    drain_ma: drainData[i]?.value ?? null,
  }));

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">Thermal & Power</h2>
      <p className="text-gray-500 text-sm mb-6">CPU/GPU temperature and battery drain over run time.</p>

      <div className="grid grid-cols-3 gap-4 mb-6">
        <StatCard label="CPU Temp" value={cpuTemps.length > 0 ? cpuTemps[cpuTemps.length - 1].value : 0} unit="°C" color="text-red-400" />
        <StatCard label="GPU Temp" value={gpuTemps.length > 0 ? gpuTemps[gpuTemps.length - 1].value : 0} unit="°C" color="text-orange-400" />
        <StatCard label="Drain" value={drainData.length > 0 ? drainData[drainData.length - 1].value : 0} unit="mA" color="text-yellow-400" />
      </div>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 350 }}>
        {chartData.length > 1 ? (
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={chartData}>
              <CartesianGrid strokeDasharray="3 3" stroke="#333" />
              <XAxis dataKey="idx" stroke="#888" />
              <YAxis yAxisId="temp" stroke="#888" label={{ value: '°C', angle: -90, position: 'insideLeft' }} />
              <YAxis yAxisId="power" orientation="right" stroke="#888" label={{ value: 'mA', angle: 90, position: 'insideRight' }} />
              <Tooltip contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }} />
              <Legend />
              <Line yAxisId="temp" type="monotone" dataKey="cpu_temp" name="CPU °C" stroke="#ef4444" strokeWidth={2} dot={false} />
              <Line yAxisId="temp" type="monotone" dataKey="gpu_temp" name="GPU °C" stroke="#f97316" strokeWidth={2} dot={false} />
              <Line yAxisId="power" type="monotone" dataKey="drain_ma" name="Drain mA" stroke="#eab308" strokeWidth={2} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        ) : (
          <div className="h-full flex items-center justify-center text-gray-500">
            Waiting for thermal/power data...
          </div>
        )}
      </div>
    </div>
  );
}

function StatCard({ label, value, unit, color }) {
  return (
    <div className="bg-sump-surface border border-sump-border rounded-lg p-4 text-center">
      <div className="text-gray-500 text-xs uppercase">{label}</div>
      <div className={`text-2xl font-bold ${color} mt-1`}>{value > 0 ? value.toFixed(1) : '--'}</div>
      <div className="text-gray-500 text-xs">{unit}</div>
    </div>
  );
}
