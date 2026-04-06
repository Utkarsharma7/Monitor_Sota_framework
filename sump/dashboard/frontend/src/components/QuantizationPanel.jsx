import React from 'react';
import { ScatterChart, Scatter, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer } from 'recharts';

const QUANT_PRESETS = [
  { scheme: 'q4f16_1', compression: 8.0, perplexity: 7.2, backend: 'mlc' },
  { scheme: 'q4f32', compression: 8.0, perplexity: 7.4, backend: 'mlc' },
  { scheme: 'q8f16', compression: 4.0, perplexity: 6.1, backend: 'mlc' },
  { scheme: 'int4', compression: 8.0, perplexity: 7.5, backend: 'executorch' },
  { scheme: 'int8', compression: 4.0, perplexity: 6.0, backend: 'executorch' },
  { scheme: 'fp16', compression: 2.0, perplexity: 5.8, backend: 'executorch' },
];

export default function QuantizationPanel() {
  const mlcPoints = QUANT_PRESETS.filter(p => p.backend === 'mlc')
    .map(p => ({ x: p.compression, y: p.perplexity, label: p.scheme }));
  const etPoints = QUANT_PRESETS.filter(p => p.backend === 'executorch')
    .map(p => ({ x: p.compression, y: p.perplexity, label: p.scheme }));

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">Quantization Panel</h2>
      <p className="text-gray-500 text-sm mb-6">
        Compression ratio vs perplexity — grouped by quantization scheme.
      </p>

      <div className="bg-sump-surface border border-sump-border rounded-lg p-4" style={{ height: 400 }}>
        <ResponsiveContainer width="100%" height="100%">
          <ScatterChart margin={{ top: 20, right: 20, bottom: 20, left: 20 }}>
            <CartesianGrid strokeDasharray="3 3" stroke="#333" />
            <XAxis type="number" dataKey="x" name="Compression" stroke="#888"
              label={{ value: 'Compression Ratio (x)', position: 'insideBottom', offset: -10 }} />
            <YAxis type="number" dataKey="y" name="Perplexity" stroke="#888"
              label={{ value: 'Perplexity (WikiText-2)', angle: -90, position: 'insideLeft' }} />
            <Tooltip
              contentStyle={{ backgroundColor: '#1a1a1a', border: '1px solid #333' }}
              formatter={(val, name) => [val.toFixed(2), name]}
            />
            <Legend />
            <Scatter name="MLC-LLM" data={mlcPoints} fill="#00c853" shape="circle" />
            <Scatter name="ExecuTorch" data={etPoints} fill="#2979ff" shape="diamond" />
          </ScatterChart>
        </ResponsiveContainer>
      </div>

      <div className="mt-6 bg-sump-surface border border-sump-border rounded-lg overflow-hidden">
        <table className="w-full">
          <thead>
            <tr className="border-b border-sump-border">
              <th className="text-left px-4 py-2 text-gray-400 text-xs uppercase">Scheme</th>
              <th className="text-left px-4 py-2 text-gray-400 text-xs uppercase">Backend</th>
              <th className="text-right px-4 py-2 text-gray-400 text-xs uppercase">Compression</th>
              <th className="text-right px-4 py-2 text-gray-400 text-xs uppercase">Perplexity</th>
              <th className="text-right px-4 py-2 text-gray-400 text-xs uppercase">Weight Bits</th>
            </tr>
          </thead>
          <tbody>
            {QUANT_PRESETS.map((p, i) => (
              <tr key={i} className="border-b border-sump-border/50 hover:bg-white/[0.02]">
                <td className="px-4 py-2 font-mono text-sm">{p.scheme}</td>
                <td className="px-4 py-2">
                  <span className={`px-2 py-0.5 rounded text-xs ${
                    p.backend === 'mlc' ? 'bg-sump-green/20 text-sump-green' : 'bg-sump-blue/20 text-sump-blue'
                  }`}>
                    {p.backend === 'mlc' ? 'MLC' : 'ET'}
                  </span>
                </td>
                <td className="px-4 py-2 text-right font-mono text-sm">{p.compression}x</td>
                <td className="px-4 py-2 text-right font-mono text-sm">{p.perplexity}</td>
                <td className="px-4 py-2 text-right font-mono text-sm">{32 / p.compression}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}
