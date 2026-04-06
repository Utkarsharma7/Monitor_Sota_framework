import React, { useState, useMemo } from 'react';
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer, Cell } from 'recharts';

const COLORS = ['#00c853', '#2979ff', '#7c4dff', '#ff6d00', '#ef4444', '#eab308', '#06b6d4', '#ec4899'];

export default function PerOpFlameGraph({ metrics }) {
  const [backend, setBackend] = useState('mlc');
  const perOpData = metrics?.perOp?.[backend] || [];

  const opSummary = useMemo(() => {
    const map = {};
    for (const op of perOpData) {
      const name = op.key || op.opName || 'unknown';
      if (!map[name]) map[name] = { name, total: 0, count: 0 };
      map[name].total += op.value || 0;
      map[name].count += 1;
    }
    return Object.values(map)
      .map(op => ({ ...op, avg: op.count > 0 ? op.total / op.count : 0 }))
      .sort((a, b) => b.total - a.total)
      .slice(0, 20);
  }, [perOpData]);

  return (
    <div>
      <div className="flex items-center justify-between mb-4">
        <div>
          <h2 className="text-xl font-bold">Per-Op Flame Graph</h2>
          <p className="text-gray-500 text-sm mt-1">Operator-level timing breakdown (click to drill down).</p>
        </div>
        <div className="flex gap-2">
          {['mlc', 'executorch'].map(b => (
            <button
              key={b}
              onClick={() => setBackend(b)}
              className={`px-3 py-1 rounded text-xs font-medium ${
                backend === b
                  ? 'bg-sump-green/20 text-sump-green border border-sump-green/30'
                  : 'bg-white/5 text-gray-400 border border-sump-border'
              }`}
            >
              {b === 'mlc' ? 'MLC-LLM' : 'ExecuTorch'}
            </button>
          ))}
        </div>
      </div>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 500 }}>
        {opSummary.length > 0 ? (
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={opSummary} layout="vertical" margin={{ left: 120 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#333" horizontal={false} />
              <XAxis type="number" stroke="#888" label={{ value: 'Total Time (µs)', position: 'insideBottom', offset: -5 }} />
              <YAxis type="category" dataKey="name" stroke="#888" width={110} tick={{ fontSize: 11 }} />
              <Tooltip
                contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }}
                formatter={(val, name) => [val.toFixed(1) + ' µs', name]}
              />
              <Bar dataKey="total" name="Total Time" radius={[0, 4, 4, 0]}>
                {opSummary.map((_, i) => (
                  <Cell key={i} fill={COLORS[i % COLORS.length]} />
                ))}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        ) : (
          <div className="h-full flex items-center justify-center text-gray-500">
            No per-op data available. Run a benchmark to see operator-level timing.
          </div>
        )}
      </div>
    </div>
  );
}
