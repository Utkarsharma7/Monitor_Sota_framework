# SUMP Architecture

## System Overview

```
┌──────────────────────────────────────────────────────────────────┐
│                        Desktop (Host)                            │
│                                                                  │
│  ┌─────────┐    ┌──────────────┐    ┌─────────────────────────┐ │
│  │ sump CLI │───▶│ FastAPI      │───▶│ React Dashboard         │ │
│  │ (Python) │    │ WebSocket    │    │ - Latency Timeline      │ │
│  └────┬─────┘    │ Server       │    │ - Throughput Gauge      │ │
│       │          └──────┬───────┘    │ - Memory Heatmap        │ │
│       │                 │            │ - CPU Cluster View      │ │
│       │          ┌──────┴───────┐    │ - GPU Activity          │ │
│       │          │ ADB Forward  │    │ - Thermal & Power       │ │
│       │          │ tcp:7700     │    │ - Per-Op Flame Graph    │ │
│       │          └──────┬───────┘    │ - Backend Comparison    │ │
│       │                 │            │ - Quantization Panel    │ │
│       │                 │            └─────────────────────────┘ │
└───────┼─────────────────┼────────────────────────────────────────┘
        │                 │ TCP (length-prefixed JSON)
        │ ADB             │
        │                 │
┌───────┼─────────────────┼────────────────────────────────────────┐
│       │    Android Device (API 29+)                              │
│       ▼                 │                                        │
│  ┌─────────────────────────────────────────────────────────────┐ │
│  │                    SUMP App                                 │ │
│  │                                                             │ │
│  │  ┌───────────────┐    ┌───────────────┐                    │ │
│  │  │ RunOrchestrator│───▶│ MetricEventBus │──┐                │ │
│  │  └───────┬───────┘    └───────────────┘  │                │ │
│  │          │                                │                │ │
│  │  ┌───────┴────────────────────┐          │                │ │
│  │  │      ModelAdapter          │          │                │ │
│  │  │                            │          ▼                │ │
│  │  │  ┌──────────┐ ┌─────────┐ │   ┌─────────────┐        │ │
│  │  │  │MLC Driver│ │ET Driver│ │   │ SQLite (Room)│        │ │
│  │  │  │  (JNI)   │ │  (JNI)  │ │   │  MetricWriter│        │ │
│  │  │  └────┬─────┘ └───┬─────┘ │   └─────────────┘        │ │
│  │  └───────┼────────────┼───────┘                           │ │
│  │          │            │                                    │ │
│  │  ┌───────┴────────────┴────────────────────────────────┐  │ │
│  │  │              NDK Telemetry Agent (C++17)            │  │ │
│  │  │                                                     │  │ │
│  │  │  ┌──────────┐ ┌────────────┐ ┌──────────┐         │  │ │
│  │  │  │CpuSampler│ │MemorySampler│ │GpuSampler│         │  │ │
│  │  │  └──────────┘ └────────────┘ └──────────┘         │  │ │
│  │  │  ┌───────────────┐ ┌────────────┐                  │  │ │
│  │  │  │ThermalSampler │ │PowerSampler│                  │  │ │
│  │  │  └───────────────┘ └────────────┘                  │  │ │
│  │  │                                                     │  │ │
│  │  │  ┌──────────────────┐    ┌──────────────┐          │  │ │
│  │  │  │SPSC Ring Buffer  │───▶│ TCP Transport │──────────┼──┘ │
│  │  │  │    (4 MB)        │    │  (port 7700)  │          │    │
│  │  │  └──────────────────┘    └──────────────┘          │    │
│  │  └─────────────────────────────────────────────────────┘    │
│  └─────────────────────────────────────────────────────────────┘ │
└──────────────────────────────────────────────────────────────────┘
```

## Control Flow

1. **CLI** (`sump run`) pushes config to device via ADB
2. **RunOrchestrator** loads model via the appropriate `ModelAdapter`
3. For each iteration: prefill → decode → collect per-token metrics
4. **NDK Agent** runs as a side-car pthread, sampling hardware counters every 50ms
5. Events flow: Samplers → SPSC Ring Buffer → Consumer Thread → TCP Transport + SQLite
6. **Dashboard** connects via ADB-forwarded WebSocket and renders live charts
7. Post-run: `sump report` generates HTML/PDF/JSON/CSV/Markdown from SQLite

## Module Dependencies

```
app ──▶ core, db, backends/mlc, backends/executorch, agent
backends/mlc ──▶ core, agent
backends/executorch ──▶ core, agent
db ──▶ core
agent ──▶ core
cli ──▶ (standalone Python, reads SQLite directly)
dashboard/backend ──▶ (standalone FastAPI, reads SQLite + WebSocket)
dashboard/frontend ──▶ (standalone React, connects to backend)
```

## Data Flow

```
ModelAdapter.generate()
    │
    ├──▶ MetricEvent (LATENCY: ttft_ms, tpot_ms_per_token)
    ├──▶ MetricEvent (THROUGHPUT: tokens_per_second)
    ├──▶ PerOpEvent (op_name, kernel_name, duration_us)
    │
    ▼
MetricEventBus (SharedFlow)
    │
    ├──▶ MetricWriter ──▶ SQLite (metric_events, per_op_events)
    ├──▶ AdbTransport ──▶ TCP:7700 ──▶ Dashboard WebSocket
    └──▶ RunOrchestrator (aggregation for RunSummary)
```
