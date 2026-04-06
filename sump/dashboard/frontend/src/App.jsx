import React, { useState } from 'react';
import { Activity, BarChart3, Cpu, Flame, Gauge, Thermometer, GitCompare, Layers, Zap } from 'lucide-react';
import LatencyTimeline from './components/LatencyTimeline';
import ThroughputGauge from './components/ThroughputGauge';
import MemoryHeatmap from './components/MemoryHeatmap';
import CpuClusterView from './components/CpuClusterView';
import GpuActivity from './components/GpuActivity';
import ThermalPower from './components/ThermalPower';
import PerOpFlameGraph from './components/PerOpFlameGraph';
import BackendComparison from './components/BackendComparison';
import QuantizationPanel from './components/QuantizationPanel';
import Header from './components/Header';
import { useMetricStream } from './hooks/useMetricStream';

const PANELS = [
  { id: 'latency', label: 'Latency', icon: Activity, component: LatencyTimeline },
  { id: 'throughput', label: 'Throughput', icon: Gauge, component: ThroughputGauge },
  { id: 'memory', label: 'Memory', icon: Layers, component: MemoryHeatmap },
  { id: 'cpu', label: 'CPU', icon: Cpu, component: CpuClusterView },
  { id: 'gpu', label: 'GPU', icon: Zap, component: GpuActivity },
  { id: 'thermal', label: 'Thermal', icon: Thermometer, component: ThermalPower },
  { id: 'perop', label: 'Per-Op', icon: Flame, component: PerOpFlameGraph },
  { id: 'compare', label: 'Compare', icon: GitCompare, component: BackendComparison },
  { id: 'quant', label: 'Quantization', icon: BarChart3, component: QuantizationPanel },
];

export default function App() {
  const [activePanel, setActivePanel] = useState('latency');
  const [isLive, setIsLive] = useState(false);
  const { metrics, isConnected } = useMetricStream(isLive);

  const ActiveComponent = PANELS.find(p => p.id === activePanel)?.component || LatencyTimeline;

  return (
    <div className="min-h-screen flex flex-col">
      <Header isConnected={isConnected} isLive={isLive} onToggleLive={() => setIsLive(!isLive)} />

      <div className="flex flex-1">
        {/* Sidebar */}
        <nav className="w-14 bg-sump-surface border-r border-sump-border flex flex-col items-center py-4 gap-2">
          {PANELS.map(({ id, label, icon: Icon }) => (
            <button
              key={id}
              onClick={() => setActivePanel(id)}
              className={`w-10 h-10 rounded-lg flex items-center justify-center transition-colors
                ${activePanel === id
                  ? 'bg-sump-green/20 text-sump-green'
                  : 'text-gray-500 hover:text-gray-300 hover:bg-white/5'
                }`}
              title={label}
            >
              <Icon size={18} />
            </button>
          ))}
        </nav>

        {/* Main panel */}
        <main className="flex-1 p-6 overflow-auto">
          <ActiveComponent metrics={metrics} isLive={isLive} />
        </main>
      </div>
    </div>
  );
}
