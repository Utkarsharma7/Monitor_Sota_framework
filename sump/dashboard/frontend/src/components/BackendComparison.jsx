import React, { useMemo } from 'react';

export default function BackendComparison({ metrics }) {
  const comparison = useMemo(() => {
    const calcStats = (backendMetrics) => {
      const result = {};
      const allData = [
        ...(backendMetrics?.latency || []),
        ...(backendMetrics?.throughput || []),
        ...(backendMetrics?.memory || []),
        ...(backendMetrics?.cpu || []),
        ...(backendMetrics?.gpu || []),
      ];
      for (const p of allData) {
        if (!result[p.key]) result[p.key] = [];
        result[p.key].push(p.value);
      }
      const stats = {};
      for (const [key, vals] of Object.entries(result)) {
        stats[key] = vals.reduce((s, v) => s + v, 0) / vals.length;
      }
      return stats;
    };

    const mlcAll = {
      latency: metrics?.latency?.mlc,
      throughput: metrics?.throughput?.mlc,
      memory: metrics?.memory?.mlc,
      cpu: metrics?.cpu?.mlc,
      gpu: metrics?.gpu?.mlc,
    };
    const etAll = {
      latency: metrics?.latency?.executorch,
      throughput: metrics?.throughput?.executorch,
      memory: metrics?.memory?.executorch,
      cpu: metrics?.cpu?.executorch,
      gpu: metrics?.gpu?.executorch,
    };

    return { mlc: calcStats(mlcAll), et: calcStats(etAll) };
  }, [metrics]);

  const rows = [
    { label: 'Avg TTFT', key: 'ttft_ms', unit: 'ms', lowerBetter: true },
    { label: 'TPOT', key: 'tpot_ms_per_token', unit: 'ms', lowerBetter: true },
    { label: 'Tokens/sec', key: 'tokens_per_second', unit: 'tok/s', lowerBetter: false },
    { label: 'Peak RSS', key: 'peak_rss_mb', unit: 'MB', lowerBetter: true },
    { label: 'GPU Busy', key: 'gpu_busy_pct', unit: '%', lowerBetter: false },
    { label: 'CPU Util', key: 'cpu_utilisation_pct', unit: '%', lowerBetter: false },
    { label: 'Cold Load', key: 'cold_load_ms', unit: 'ms', lowerBetter: true },
    { label: 'CPU Temp', key: 'cpu_temp_celsius', unit: '°C', lowerBetter: true },
    { label: 'Battery Drain', key: 'battery_drain_ma', unit: 'mA', lowerBetter: true },
  ];

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">Backend Comparison</h2>
      <p className="text-gray-500 text-sm mb-6">Side-by-side scorecard — MLC-LLM vs ExecuTorch.</p>

      <div className="bg-sump-surface border border-sump-border rounded-lg overflow-hidden">
        <table className="w-full">
          <thead>
            <tr className="border-b border-sump-border">
              <th className="text-left px-4 py-3 text-gray-400 text-xs uppercase">Metric</th>
              <th className="text-right px-4 py-3 text-sump-green text-xs uppercase">MLC-LLM</th>
              <th className="text-right px-4 py-3 text-sump-blue text-xs uppercase">ExecuTorch</th>
              <th className="text-right px-4 py-3 text-gray-400 text-xs uppercase">Delta</th>
              <th className="text-center px-4 py-3 text-gray-400 text-xs uppercase">Winner</th>
            </tr>
          </thead>
          <tbody>
            {rows.map(({ label, key, unit, lowerBetter }) => {
              const mlcVal = comparison.mlc[key];
              const etVal = comparison.et[key];
              const hasBoth = mlcVal != null && etVal != null && mlcVal !== 0;

              let delta = null;
              let winner = null;
              if (hasBoth) {
                delta = ((etVal - mlcVal) / mlcVal) * 100;
                if (lowerBetter) {
                  winner = etVal < mlcVal ? 'ET' : 'MLC';
                } else {
                  winner = etVal > mlcVal ? 'ET' : 'MLC';
                }
              }

              return (
                <tr key={key} className="border-b border-sump-border/50 hover:bg-white/[0.02]">
                  <td className="px-4 py-3 text-sm">{label} <span className="text-gray-500 text-xs">({unit})</span></td>
                  <td className="px-4 py-3 text-right font-mono text-sm">
                    {mlcVal != null ? mlcVal.toFixed(2) : '--'}
                  </td>
                  <td className="px-4 py-3 text-right font-mono text-sm">
                    {etVal != null ? etVal.toFixed(2) : '--'}
                  </td>
                  <td className={`px-4 py-3 text-right font-mono text-sm ${
                    delta != null ? (delta < 0 ? 'text-green-400' : 'text-red-400') : ''
                  }`}>
                    {delta != null ? `${delta > 0 ? '+' : ''}${delta.toFixed(1)}%` : '--'}
                  </td>
                  <td className="px-4 py-3 text-center">
                    {winner ? (
                      <span className={`px-2 py-0.5 rounded text-xs font-medium ${
                        winner === 'MLC' ? 'bg-sump-green/20 text-sump-green' : 'bg-sump-blue/20 text-sump-blue'
                      }`}>
                        {winner === 'MLC' ? 'MLC' : 'ET'}
                      </span>
                    ) : '--'}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}
