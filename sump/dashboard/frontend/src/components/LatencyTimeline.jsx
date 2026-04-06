import React from 'react';
import { LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer } from 'recharts';

export default function LatencyTimeline({ metrics }) {
  const mlcData = metrics?.latency?.mlc?.filter(p => p.key === 'ttft_ms') || [];
  const etData = metrics?.latency?.executorch?.filter(p => p.key === 'ttft_ms') || [];

  const maxLen = Math.max(mlcData.length, etData.length, 1);
  const chartData = Array.from({ length: maxLen }, (_, i) => ({
    idx: i + 1,
    mlc_ttft: mlcData[i]?.value ?? null,
    et_ttft: etData[i]?.value ?? null,
  }));

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">Latency Timeline</h2>
      <p className="text-gray-500 text-sm mb-6">
        TTFT and TPOT over benchmark iterations — both backends overlaid.
      </p>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 400 }}>
        {chartData.length > 1 ? (
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={chartData}>
              <CartesianGrid strokeDasharray="3 3" stroke="#333" />
              <XAxis dataKey="idx" stroke="#888" label={{ value: 'Iteration', position: 'insideBottom', offset: -5 }} />
              <YAxis stroke="#888" label={{ value: 'ms', angle: -90, position: 'insideLeft' }} />
              <Tooltip contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }} />
              <Legend />
              <Line type="monotone" dataKey="mlc_ttft" name="MLC TTFT" stroke="#00c853" strokeWidth={2} dot={false} />
              <Line type="monotone" dataKey="et_ttft" name="ET TTFT" stroke="#2979ff" strokeWidth={2} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        ) : (
          <div className="h-full flex items-center justify-center text-gray-500">
            Waiting for latency data...
          </div>
        )}
      </div>
    </div>
  );
}
