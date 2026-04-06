# SUMP Project Guide

A complete walkthrough of how the project is organized, what every folder and file does, how the pieces connect, and everything you can actually run.

---

## Table of Contents

1. [Big Picture](#big-picture)
2. [Folder-by-Folder Breakdown](#folder-by-folder-breakdown)
3. [How the Pieces Connect](#how-the-pieces-connect)
4. [Every Command You Can Run](#every-command-you-can-run)
5. [The Database Schema](#the-database-schema)
6. [Dashboard Deep Dive](#dashboard-deep-dive)
7. [The Metrics — What Gets Measured](#the-metrics--what-gets-measured)
8. [Configuration Files Explained](#configuration-files-explained)
9. [Key Design Decisions](#key-design-decisions)
10. [Common Workflows](#common-workflows)

---

## Big Picture

SUMP has two halves that talk to each other over ADB:

```
YOUR COMPUTER                          YOUR ANDROID PHONE
─────────────                          ──────────────────
 Python CLI (sump)                      SUMP Android App
 FastAPI Dashboard Server        <──>   NDK Telemetry Agent
 React Dashboard UI                     MLC-LLM / ExecuTorch drivers
 SQLite analysis                        SQLite on-device storage
```

**Your computer** is the control plane — you issue commands, view dashboards, generate reports.
**Your phone** is the execution plane — it loads models, runs inference, samples hardware counters.

They communicate over USB via ADB: commands go down, metrics stream up through a TCP socket on port 7700.

---

## Folder-by-Folder Breakdown

### `sump/core/` — The Shared Foundation

**Language:** Kotlin
**What it does:** Defines every interface and data type that the rest of the project depends on. Nothing in `core/` talks to a specific backend or database — it's pure abstractions.

| File | Role |
|------|------|
| `ModelAdapter.kt` | The interface that both MLC-LLM and ExecuTorch implement. Defines `loadModel()`, `generate()`, `prefill()`, `unloadModel()`. Any new backend would implement this same interface. |
| `RunConfig.kt` | All the knobs for a benchmark run — which backends, how many iterations, max tokens, warmup count, MLC-specific settings (GPU backend, quantization, shard count), ExecuTorch-specific settings (delegate, thread count, HTP mode), and agent settings (sampling interval, which samplers to enable). |
| `MetricEvent.kt` | The universal data packet. Every measurement in SUMP becomes a `MetricEvent` with a `run_id`, `timestamp_ns`, `category` (LATENCY, MEMORY, CPU, GPU, etc.), `key` (like `ttft_ms` or `gpu_busy_pct`), `value`, `unit`, and `backend_tag` (mlc or executorch). Also defines `PerOpEvent` for operator-level tracing. |
| `MetricEventBus.kt` | The central nervous system. A Kotlin `SharedFlow`-based pub/sub bus. Backend drivers and the NDK agent publish events here; the SQLite writer, ADB transport, and dashboard all subscribe. Has separate flows for metric events, per-op events, and run lifecycle events. |
| `RunOrchestrator.kt` | The brain that drives a benchmark. Given a config, it loads the model via the adapter, runs warmup iterations, runs measured iterations, collects results, and computes statistics (P50, P95, P99 latencies, average throughput). Backend-agnostic — it just calls `ModelAdapter` methods. |
| `AdbTransport.kt` | Streams `MetricEvent`s over a TCP socket (port 7700) so the desktop dashboard can receive them in real-time via ADB port forwarding. Protocol: 4-byte big-endian length prefix + JSON payload. |

### `sump/db/` — The Database Layer

**Language:** Kotlin (Android Room)
**What it does:** Defines the SQLite schema, all the data access objects (DAOs), and the `MetricWriter` that subscribes to the `MetricEventBus` and batches writes to disk.

**`entities/`** — One file per table:

| Entity | Table | What it stores |
|--------|-------|----------------|
| `RunEntity.kt` | `runs` | One row per benchmark run — backend, model, quant scheme, device, timestamps, config JSON, summary stats (avg TTFT, avg TPS, P50/P95/P99) |
| `MetricEventEntity.kt` | `metric_events` | Every individual measurement — thousands per run. Indexed by run_id, category, key, and backend for fast queries |
| `PerOpEventEntity.kt` | `per_op_events` | Operator-level timing from TVM (MLC) and EventTracer (ExecuTorch) — op name, kernel name, duration in microseconds, input shapes |
| `DeviceEntity.kt` | `devices` | Phone hardware info — SoC model, CPU clusters, GPU model, RAM, Vulkan version |
| `ModelEntity.kt` | `models` | Registered model artifacts — name, family, param count, quantization, file size |
| `EvalResultEntity.kt` | `eval_results` | Post-run quality scores — perplexity, MMLU accuracy |

**`dao/`** — Query interfaces for each table. Room auto-generates the SQL implementations. Key queries include:
- `MetricEventDao.getStats()` — min/max/avg for any metric key
- `PerOpEventDao.getTopOps()` — top 20 operators by total time
- `RunDao.completeRun()` — finalizes a run with summary statistics

**Other files:**

| File | Role |
|------|------|
| `SumpDatabase.kt` | The Room database class. Singleton, WAL mode for concurrent reads during writes, auto-applies migrations. |
| `MetricWriter.kt` | Subscribes to `MetricEventBus`, batches events (100 at a time or every 500ms), and bulk-inserts them. This is why SUMP can handle thousands of events per second without blocking inference. |

**`src/main/assets/migrations/`** — Raw SQL migration scripts:
- `V1__init.sql` — Creates all core tables with indexes
- `V2__add_eval.sql` — Adds the eval_results table

### `sump/backends/mlc/` — MLC-LLM Driver

**Languages:** Kotlin + C++ (JNI)
**What it does:** Wraps the MLC-LLM Android runtime to implement `ModelAdapter`.

| File | Role |
|------|------|
| `MlcAdapter.kt` | Kotlin-side driver. Loads `model.so` via `System.loadLibrary`, calls JNI methods for prefill/decode, emits metric events for load times, TTFT, per-token latency, throughput. Reads quantization config from `mlc-chat-config.json`. |
| `mlc_jni_bridge.cpp` | C++ JNI bridge. Manages model contexts, calls into the TVM runtime (via `tvm::runtime::Module`), exposes methods to Kotlin. |
| `mlc_metric_hooks.cpp` | Hooks into TVM's `TVMLogMetric` callback system to capture per-operator timing, memory pool allocations, Vulkan command buffer submissions, and KV-cache sizes. |
| `CMakeLists.txt` | NDK build config — compiles the C++ into `libsump_mlc_bridge.so`. |

**MLC-specific configuration knobs:** GPU backend (Vulkan/OpenCL), quantization scheme (q4f16_1, q4f32, q8f16_1, q3f16_1), tensor shard count, prefill chunk size, max sequence length.

### `sump/backends/executorch/` — ExecuTorch Driver

**Languages:** Kotlin + C++ (JNI)
**What it does:** Wraps the ExecuTorch runtime to implement the same `ModelAdapter` interface.

| File | Role |
|------|------|
| `ExecuTorchAdapter.kt` | Kotlin-side driver. Loads `.pte` bundles via the Module API, uses EventTracer hooks for per-op timing, captures XNNPACK microkernel selection and QNN HTP delegate metrics. |
| `et_jni_bridge.cpp` | C++ JNI bridge for ExecuTorch. Manages model contexts, handles delegate configuration (XNNPACK vs Hexagon QNN). |
| `et_event_tracer.cpp` | Captures ExecuTorch EventTracer spans — operator start/end times, XNNPACK microkernel names (e.g., `qs8-gemm-2x4c8-minmax`), Hexagon DSP compute times. |
| `CMakeLists.txt` | NDK build config — compiles into `libsump_et_bridge.so`. |

**ExecuTorch-specific configuration knobs:** Delegate (XNNPACK/QNN HTP), thread pool size, FP16 activations, HTP performance mode (burst/sustained/balanced).

### `sump/agent/` — The NDK Telemetry Agent

**Language:** C++17
**What it does:** A side-car native thread that samples hardware counters independently of the inference loop. Runs at 50ms intervals with < 2% CPU overhead. Writes to a lock-free ring buffer.

**`include/`:**

| File | Role |
|------|------|
| `sump_agent.h` | Public API: `agent_init()`, `agent_start()`, `agent_stop()`, `agent_destroy()`. Defines `MetricSample` struct and `AgentConfig`. |
| `ring_buffer.h` | Lock-free SPSC (Single-Producer Single-Consumer) ring buffer template. Cache-line aligned head/tail to avoid false sharing. 4 MB default. |

**`src/`:**

| File | What it samples | Data sources |
|------|-----------------|--------------|
| `cpu_sampler.cpp` | CPU utilization %, frequency (MHz), L3 cache misses, context switches | `/proc/stat`, `/proc/self/stat`, `perf_event_open` (no root needed on Android 9+) |
| `memory_sampler.cpp` | RSS (MB), PSS (MB), VM peak (MB) | `/proc/self/status`, `/proc/self/smaps_rollup` |
| `gpu_sampler.cpp` | GPU busy %, frequency (MHz), VRAM allocation | `/sys/class/kgsl/kgsl-3d0/` (Adreno), `VK_KHR_performance_query` (Vulkan) |
| `thermal_sampler.cpp` | CPU temperature (°C), GPU temperature (°C), thermal throttle events | `/sys/class/thermal/thermal_zone*`, cpufreq `scaling_max_freq` |
| `power_sampler.cpp` | Battery drain (mA), voltage (mV), energy per token (mJ) | `/sys/class/power_supply/battery/`, Android BatteryManager (JNI) |
| `ring_buffer.cpp` | Template instantiation for `MetricSample` | — |
| `transport.cpp` | TCP server on port 7700. Serializes events as length-prefixed JSON. | Socket API |
| `agent.cpp` | Main orchestrator. Spawns sampler thread + consumer thread. Sampler pushes to ring buffer; consumer pops, calls callbacks, and sends over TCP. | All of the above |
| `agent_jni.cpp` | JNI bridge so Kotlin can call `agent_init/start/stop/destroy`. | — |
| `NativeAgent.kt` | Kotlin wrapper around the JNI calls. Bridges the C++ agent to the `MetricEventBus`. | — |

### `sump/app/` — The Android Application

**Language:** Kotlin + Jetpack Compose
**What it does:** The on-device UI and benchmark runner. In practice, you control it via ADB commands from the CLI — you never need to touch the phone screen. But it also has a minimal Compose UI for manual operation.

| File | Role |
|------|------|
| `AndroidManifest.xml` | App config. Permissions: INTERNET, WAKE_LOCK. Declares Vulkan feature as optional. |
| `SumpApplication.kt` | Application class. Initializes the Room database singleton. |
| `MainActivity.kt` | Entry point. Sets up edge-to-edge Compose with Material 3. |
| `SumpApp.kt` | Root navigation — 4 tabs: Dashboard, Run, Results, Settings. |
| `DashboardScreen.kt` | Shows device info, live metric cards (TTFT, TPS, RSS), recent runs list. |
| `RunBenchmarkScreen.kt` | Configure and start a benchmark — backend selection, run/warmup counts, max tokens, progress bar. |
| `ResultsScreen.kt` | Browse past benchmark results with side-by-side MLC vs ExecuTorch comparison. |
| `SettingsScreen.kt` | Configure the telemetry agent — sampling interval, enable/disable individual samplers, ADB port. |
| `theme/Theme.kt` | Material 3 dark/light theme with SUMP brand colors (green accent, dark surfaces). |

### `sump/cli/` — The Python Command-Line Tool

**Language:** Python 3.11+
**What it does:** The primary way you interact with SUMP. Everything goes through `sump <command>`.

**`sump_cli/commands/`** — One file per command:

| Command | File | What it does |
|---------|------|--------------|
| `sump run` | `run.py` | Pushes config to device, starts benchmark via ADB broadcast, streams live metrics with a Rich progress bar, saves to SQLite, prints summary table |
| `sump compare` | `compare.py` | Loads two run IDs from the database, renders a side-by-side comparison table with delta percentages (green = better, red = worse) |
| `sump devices` | `devices.py` | Lists ADB-connected devices with model, SoC, GPU, RAM, API level. `--check` flag tests Vulkan support and ADB root |
| `sump models list` | `models.py` | Shows registered models from `configs/model_registry.yaml` — name, family, params, quantization, format, size |
| `sump models add` | `models.py` | Registers a local model artifact. Auto-detects family, param count, and quantization from the filename |
| `sump dashboard` | `dashboard.py` | Sets up ADB port forwarding, launches the FastAPI server, opens the browser |
| `sump report` | `report.py` | Generates reports from a run ID. Formats: HTML (self-contained with Plotly charts), PDF, JSON, CSV, Markdown |
| `sump db` | `db.py` | Runs arbitrary SQL against the SUMP database and pretty-prints results as a Rich table |

**`sump_cli/utils/`** — Shared helper modules:

| File | Role |
|------|------|
| `adb.py` | All ADB communication — device discovery, `getprop` queries, config pushing, benchmark starting, metric streaming (TCP socket reader with length-prefixed JSON parsing) |
| `db.py` | `SumpDB` class — lightweight SQLite wrapper for the CLI. Creates tables from the migration scripts, inserts events, computes aggregated stats, calculates percentiles |
| `reporting.py` | Report generators. The HTML template is a self-contained dark-themed page with embedded Plotly.js charts (latency box plot, throughput line chart), metric summary table, and per-op breakdown. Also generates JSON, CSV, and Markdown exports |

### `sump/dashboard/backend/` — The Live Dashboard Server

**Language:** Python 3.11 (FastAPI)
**What it does:** Bridges the device's TCP metric stream to the browser via WebSocket. Also serves REST endpoints for historical data queries.

| File | Role |
|------|------|
| `app/main.py` | FastAPI app. CORS enabled. Mounts all routers. On startup, spawns the `MetricCollector`. If the React frontend is built, serves it as static files. |
| `app/routers/websocket_stream.py` | Two WebSocket endpoints: `/ws/live` (all metrics) and `/ws/run/{run_id}` (filtered to one run). Supports category filtering and ping/pong keepalive. |
| `app/routers/metrics.py` | REST endpoints: `/api/metrics/events/{run_id}` (paginated events), `/api/metrics/stats/{run_id}` (aggregated stats), `/api/metrics/per-op/{run_id}` (operator breakdown), `/api/metrics/timeline/{run_id}` (time-series for charting). |
| `app/routers/runs.py` | REST endpoints: list runs, get run details, get run summary, delete a run. |
| `app/routers/devices.py` | REST endpoints: list known devices from DB, list currently ADB-connected devices. |
| `app/services/metric_collector.py` | Background task that connects to `127.0.0.1:7700` (ADB-forwarded), reads the length-prefixed JSON stream from the device, and broadcasts each event to all WebSocket clients. Buffers last 1000 events. Auto-reconnects every 2 seconds if the device disconnects. |

### `sump/dashboard/frontend/` — The Dashboard UI

**Language:** React 18 + Recharts + Tailwind CSS (Vite build)
**What it does:** 9-panel real-time dashboard that visualizes every metric SUMP captures.

| File | Role |
|------|------|
| `src/App.jsx` | Root component. Sidebar with 9 panel buttons, main content area that swaps panels. Manages live/offline toggle. |
| `src/hooks/useMetricStream.js` | Custom React hook. Opens a WebSocket to `/ws/live`, parses incoming events, routes them to the right metric category bucket (latency, throughput, memory, etc.), caps at 500 data points per series. Auto-reconnects, ping keepalive every 15s. |
| `src/components/Header.jsx` | Top bar with SUMP logo, connection status indicator (green/gray), LIVE/OFFLINE toggle button. |
| `src/components/LatencyTimeline.jsx` | Line chart — TTFT over iterations, MLC (green) and ExecuTorch (blue) overlaid. |
| `src/components/ThroughputGauge.jsx` | Two large gauge cards (current tok/s for each backend) + grouped bar chart showing Avg/P50/P95 comparison. |
| `src/components/MemoryHeatmap.jsx` | Stacked area chart — RSS + KV-cache + GPU VRAM over time. Three stat cards for current values. |
| `src/components/CpuClusterView.jsx` | Grouped bar chart for big/mid/LITTLE cluster utilization and frequency. Stat cards for utilization, frequency, L3 misses. |
| `src/components/GpuActivity.jsx` | Line chart for GPU busy % over time. Stat cards for busy %, frequency, VRAM. |
| `src/components/ThermalPower.jsx` | Dual-axis line chart — CPU temp + GPU temp (left axis, °C) and battery drain (right axis, mA). |
| `src/components/PerOpFlameGraph.jsx` | Horizontal bar chart of top 20 operators by total time (microseconds). Toggle between MLC and ExecuTorch. Color-coded bars. |
| `src/components/BackendComparison.jsx` | Full scorecard table — every headline metric for both backends, with delta % and winner badge (green MLC or blue ET). |
| `src/components/QuantizationPanel.jsx` | Scatter plot of compression ratio vs perplexity for different quantization schemes. Table with scheme details. |

### `sump/configs/` — Run Configuration Presets

| File | Purpose |
|------|---------|
| `standard_bench.yaml` | Default benchmark: 10 runs, 3 warmup, 256 max tokens, both backends, all samplers enabled at 50ms |
| `quick_bench.yaml` | Fast validation: 3 runs, 1 warmup, 64 tokens, GPU and power samplers disabled for speed |
| `stress_bench.yaml` | Thermal/endurance test: 50 runs, 5 warmup, 512 tokens, 25ms sampling interval, 8 MB ring buffer |
| `model_registry.yaml` | Registry of local model artifacts (populated by `sump models add`) |

### `sump/prompts/` — Benchmark Prompt Corpus

`diverse_50.txt` — 50 diverse prompts covering:
- General knowledge, coding, science, translation
- ML/AI-specific topics (transformers, quantization, attention)
- Mobile inference topics (XNNPACK, Hexagon DSP, Vulkan)
- Used to exercise different token distributions and lengths

### `sump/docs/` — Documentation

| File | Contents |
|------|----------|
| `architecture.md` | ASCII system diagram, control flow, module dependency graph, data flow diagram |
| `PROJECT_GUIDE.md` | This file |

### Root Build Files

| File | Purpose |
|------|---------|
| `build.gradle.kts` | Root Gradle build — declares plugin versions (Android Gradle Plugin 8.2.2, Kotlin 1.9.22) |
| `settings.gradle.kts` | Lists all modules: core, db, backends/mlc, backends/executorch, agent, app |
| `gradle.properties` | JVM args, parallel builds, AndroidX, Kotlin code style |

---

## How the Pieces Connect

### The Benchmark Flow (what happens when you run `sump run`)

```
1. You type:
   sump run --backend both --model ./models/llama3/ --runs 10

2. CLI (run.py):
   - Validates model path
   - Discovers device via ADB
   - Generates a unique run_id (UUID)
   - Pushes config JSON to /data/local/tmp/ on device
   - Sends ADB broadcast to start the benchmark
   - Opens TCP connection to port 7700 for live metrics

3. Android App receives broadcast:
   - RunOrchestrator loads RunConfig
   - NDK Agent starts (sampler thread + consumer thread)
   - For each backend (MLC then ExecuTorch):
     a. ModelAdapter.loadModel() → emits cold_load_ms, tokenizer_init_ms
     b. Warmup runs (not measured)
     c. Measured runs:
        - prefill() → emits ttft_ms
        - decode loop → emits tpot_ms_per_token for each token
        - Emits tokens_per_second at end
     d. ModelAdapter.unloadModel()

4. Meanwhile, NDK Agent (every 50ms):
   - CpuSampler reads /proc/stat → cpu_utilisation_pct
   - MemorySampler reads /proc/self/status → peak_rss_mb
   - GpuSampler reads /sys/class/kgsl/ → gpu_busy_pct
   - ThermalSampler reads /sys/class/thermal/ → cpu_temp_celsius
   - PowerSampler reads /sys/class/power_supply/ → battery_drain_ma
   - All samples go into the SPSC ring buffer

5. Consumer thread pops from ring buffer:
   - Writes to on-device SQLite (guaranteed persistence)
   - Sends over TCP to port 7700 (for live dashboard)

6. Back on your computer:
   - CLI streams metrics with a progress bar
   - Dashboard (if running) displays live charts
   - When done, summary table prints in your terminal

7. Post-run:
   - sump report --run-id <id> generates HTML with Plotly charts
   - sump compare lets you diff two runs
```

### The Dashboard Flow (what happens when you run `sump dashboard`)

```
1. CLI sets up ADB port forwarding: tcp:7700 → tcp:7700
2. Launches FastAPI server on localhost:8000
3. Opens your browser

4. React app loads, you click LIVE toggle
5. Browser opens WebSocket to ws://localhost:8000/ws/live

6. FastAPI's MetricCollector connects to 127.0.0.1:7700
   (which is ADB-forwarded to the phone's TCP transport)

7. Events flow:
   Phone NDK Agent → TCP:7700 → ADB Forward → MetricCollector → WebSocket → React

8. React's useMetricStream hook routes events to chart components
9. Charts update in real-time (< 500ms latency end-to-end)
```

---

## Every Command You Can Run

### Core Commands

```bash
# Check everything is installed
sump --version
sump --help

# See connected devices
sump devices
sump devices --check    # also tests Vulkan support

# Register a model
sump models add --path ./models/llama3-1b-q4f16_1/
sump models add --path ./models/phi3-mini.pte --name phi3-mini --family phi3 --params 3.8
sump models list

# Run a benchmark
sump run --backend mlc --model ./models/llama3-1b-q4f16_1/ --runs 5
sump run --backend executorch --model ./models/llama3-1b.pte --runs 5
sump run --backend both --model ./models/llama3-1b-q4f16_1/ --config configs/standard_bench.yaml
sump run --backend both --model ./models/llama3-1b-q4f16_1/ --runs 20 --warmup 3 --max-tokens 128

# Use a specific prompt
sump run --backend both --model ./models/llama3/ --prompt "Explain quantum computing"
sump run --backend both --model ./models/llama3/ --prompt-file prompts/diverse_50.txt

# Generate reports
sump report --run-id abc12345 --format html
sump report --run-id abc12345 --format pdf
sump report --run-id abc12345 --format json
sump report --run-id abc12345 --format csv
sump report --run-id abc12345 --format markdown
sump report --run-id abc12345 --format all      # generates everything

# Compare two runs
sump compare --run-a abc123 --run-b def456
sump compare --run-a abc123 --run-b def456 --format html --output comparison.html

# Launch dashboard
sump dashboard
sump dashboard --port 9000 --no-browser

# Query the database directly
sump db "SELECT * FROM runs ORDER BY start_ts DESC LIMIT 5"
sump db "SELECT key, AVG(value), MIN(value), MAX(value) FROM metric_events WHERE run_id='abc123' GROUP BY key"
sump db "SELECT op_name, SUM(duration_us) as total FROM per_op_events WHERE run_id='abc123' GROUP BY op_name ORDER BY total DESC LIMIT 10"
```

### Dashboard Development

```bash
# Backend (Terminal 1)
cd sump/dashboard/backend
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8000

# Frontend (Terminal 2)
cd sump/dashboard/frontend
npm install
npm run dev
# → opens at http://localhost:3000

# Build frontend for production
npm run build
# → outputs to dist/, FastAPI serves it automatically
```

### ADB Commands (for manual debugging)

```bash
# Check device connection
adb devices -l

# Forward port for live streaming
adb forward tcp:7700 tcp:7700

# Pull the database from device
adb pull /data/data/com.sump.app/databases/sump.db ./results/

# Check device thermals
adb shell cat /sys/class/thermal/thermal_zone0/temp

# Check GPU status
adb shell cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage
```

---

## The Database Schema

Six tables, all metric events tagged with `backend_tag` (mlc | executorch) and `run_id`:

```
runs                     One row per benchmark run
 ├── run_id (PK)         UUID
 ├── backend             "mlc" | "executorch" | "both"
 ├── model_name          Human-readable model name
 ├── quant_scheme         e.g., "q4f16_1"
 ├── device_id (FK)      Links to devices table
 ├── start_ts / end_ts   Unix timestamps
 ├── num_runs            Measured iterations
 ├── config_json         Full RunConfig as JSON
 ├── status              "running" | "completed" | "failed"
 └── avg_ttft_ms, avg_tps, p50/p95/p99_ttft_ms

metric_events            Every individual measurement
 ├── event_id (PK)       Auto-increment
 ├── run_id (FK)         Links to runs
 ├── timestamp_ns        Nanosecond precision
 ├── category            LATENCY | THROUGHPUT | MEMORY | CPU | GPU | POWER_THERMAL
 ├── key                 e.g., "ttft_ms", "gpu_busy_pct", "peak_rss_mb"
 ├── value               Double
 ├── unit                "ms", "%", "MB", "tok/s", "mA", etc.
 └── backend_tag         "mlc" | "executorch"

per_op_events            Operator-level timing
 ├── op_event_id (PK)
 ├── run_id (FK)
 ├── phase               "prefill" | "decode"
 ├── op_name             e.g., "fused_nn_dense_add"
 ├── kernel_name         e.g., "qs8-gemm-2x4c8-minmax" (XNNPACK)
 ├── duration_us         Microseconds
 └── backend_tag

devices                  Phone hardware profiles
 ├── device_id (PK)
 ├── adb_serial, model, manufacturer
 ├── soc_model           e.g., "sm8550" (Snapdragon 8 Gen 2)
 ├── cpu_clusters_json   [{name: "big", cores: [4,5,6,7], max_freq_mhz: 3200}, ...]
 └── gpu_model, total_ram_mb, vulkan_version

models                   Registered model artifacts
 ├── model_id (PK)
 ├── name, family, param_count_b
 ├── quant_scheme, weight_bits, activation_bits
 └── source_url, sha256, file_size_bytes

eval_results             Post-run quality metrics
 ├── eval_id (PK)
 ├── run_id (FK)
 ├── eval_name           "perplexity_wikitext2" | "accuracy_mmlu_pct"
 └── score, score_unit
```

---

## Dashboard Deep Dive

The 9 panels, what each shows, and why it matters:

| # | Panel | Chart Type | What You Learn |
|---|-------|-----------|----------------|
| 1 | **Latency Timeline** | Dual line chart | How TTFT varies across iterations. Are there warmup effects? Outliers? Does one backend have more variance? |
| 2 | **Throughput Gauge** | Gauges + bar chart | Real-time tokens/sec. The bar chart compares Avg vs P50 vs P95 — shows if throughput is consistent or spiky. |
| 3 | **Memory Heatmap** | Stacked area | Where memory goes over time. RSS growth means a leak. KV-cache growth shows attention memory scaling with sequence length. |
| 4 | **CPU Cluster View** | Grouped bars | Which CPU cluster is doing the work. If LITTLE cores are pegged, the backend isn't using big cores effectively. |
| 5 | **GPU Activity** | Line + gauges | Is the GPU actually being used? MLC with Vulkan should show high GPU busy %. ExecuTorch with XNNPACK won't touch the GPU. |
| 6 | **Thermal & Power** | Dual-axis lines | Does the phone throttle during long runs? Temperature curves that hit 85°C+ will trigger frequency capping. Battery drain shows inference cost. |
| 7 | **Per-Op Flame Graph** | Horizontal bars | Which operators are bottlenecks. If `matmul` dominates, quantization helps. If `softmax` dominates, the attention implementation matters. |
| 8 | **Backend Comparison** | Scorecard table | The bottom line. Every metric, both backends, delta %, winner badge. The "so which one should I ship?" answer. |
| 9 | **Quantization Panel** | Scatter plot | Quality vs size tradeoff. Lower perplexity = better quality. Higher compression = smaller model. Find the sweet spot. |

---

## The Metrics — What Gets Measured

### Latency & Throughput
- `ttft_ms` — Time to first token (prefill latency). The main UX metric.
- `tpot_ms_per_token` — Time per output token during decode. Determines streaming speed.
- `tokens_per_second` — Overall decode throughput.
- `end_to_end_ms` — Total wall-clock time for the full generation.

### Memory
- `peak_rss_mb` — Resident set size. Total physical memory used.
- `kv_cache_mb` — Key-value cache for transformer attention.
- `gpu_vram_mb` — GPU memory allocated (Adreno/KGSL).

### CPU
- `cpu_utilisation_pct` — Overall CPU usage across all cores.
- `cpu_freq_mhz` — Current CPU frequency (detects throttling).
- `cache_misses_l3` — L3 cache misses (via `perf_event`).
- `context_switches` — OS context switches during inference.

### GPU
- `gpu_busy_pct` — Percentage of time GPU is active.
- `gpu_freq_mhz` — Current GPU frequency.
- `gpu_vram_mb` — GPU memory allocation.

### Power & Thermal
- `cpu_temp_celsius` — CPU die temperature.
- `gpu_temp_celsius` — GPU die temperature.
- `battery_drain_ma` — Current draw in milliamps.
- `energy_per_token_mj` — Energy cost per generated token.
- `throttle_events` — Number of thermal-triggered frequency drops.

### Model Quality
- `quantization_scheme` — e.g., q4f16_1, int8, fp16.
- `compression_ratio` — fp32 size / quantized size.
- `perplexity_wikitext2` — Language model quality (lower = better).
- `accuracy_mmlu_pct` — MMLU 5-shot accuracy.

---

## Configuration Files Explained

### `standard_bench.yaml`

```yaml
benchmark:
  num_runs: 10          # 10 measured iterations per backend
  warmup_runs: 3        # 3 warmup iterations (results discarded)
  max_tokens: 256       # Generate up to 256 tokens per prompt

mlc:
  gpu_backend: vulkan   # Use Vulkan for GPU compute
  quantization: q4f16_1 # 4-bit weights, fp16 activations
  prefill_chunk_size: 512

executorch:
  delegate: xnnpack     # CPU-only via XNNPACK (ARM NEON optimized)
  num_threads: 4        # Thread pool size

agent:
  sampling_interval_ms: 50   # Sample hardware counters every 50ms
  enable_cpu_sampler: true   # All samplers enabled
  enable_gpu_sampler: true
  enable_thermal_sampler: true
  enable_power_sampler: true
```

---

## Key Design Decisions

1. **Why a ring buffer instead of direct writes?**
   The NDK agent samples at 20 Hz (50ms). Direct SQLite writes at that rate would block and add overhead. The lock-free SPSC ring buffer decouples sampling from persistence — the sampler thread never blocks, and the consumer thread batches writes.

2. **Why both Kotlin and C++?**
   Kotlin for the high-level orchestration (coroutines, Room, Compose). C++ for the hot path (hardware counter access via `perf_event_open`, `/proc` parsing, Vulkan queries). JNI bridges the two with minimal overhead.

3. **Why a TCP socket instead of logcat?**
   Logcat has high latency, no guaranteed delivery, and parsing structured data from text logs is fragile. A binary TCP stream with length-prefixed JSON gives reliable, low-latency delivery with easy parsing on both ends.

4. **Why SQLite on both device and desktop?**
   The device SQLite guarantees no data loss even if ADB disconnects mid-run. The desktop CLI can also create its own SQLite from the streamed data, or pull the device database via `adb pull`. Same schema everywhere.

5. **Why SharedFlow for the event bus?**
   Multiple consumers need the same events (SQLite writer, ADB transport, UI). SharedFlow supports multiple collectors with replay buffer for late subscribers, and `tryEmit` for non-blocking publishes from the NDK JNI callback thread.

---

## Common Workflows

### "I want to compare MLC vs ExecuTorch on my Pixel 8"

```bash
sump devices --check
sump run --backend both --model ./models/llama3-1b-q4f16_1/ --config configs/standard_bench.yaml
sump report --run-id <printed-id> --format html
# Open the HTML file in your browser
```

### "I want to see live metrics while benchmarking"

```bash
# Terminal 1: start dashboard
sump dashboard

# Terminal 2: run benchmark
sump run --backend both --model ./models/llama3-1b-q4f16_1/ --runs 20

# Dashboard auto-connects and shows live charts
```

### "I want to check if my phone throttles during long runs"

```bash
sump run --backend mlc --model ./models/llama3-1b-q4f16_1/ --config configs/stress_bench.yaml
sump report --run-id <id> --format html
# Check the Thermal & Power chart — look for temperature spikes and throttle events
```

### "I want to query raw data"

```bash
# Average TTFT by backend
sump db "SELECT backend_tag, AVG(value) as avg_ttft FROM metric_events WHERE key='ttft_ms' GROUP BY backend_tag"

# Top 10 slowest operators
sump db "SELECT op_name, AVG(duration_us) as avg_us, COUNT(*) as calls FROM per_op_events GROUP BY op_name ORDER BY avg_us DESC LIMIT 10"

# Memory over time
sump db "SELECT timestamp_ns, value FROM metric_events WHERE key='peak_rss_mb' ORDER BY timestamp_ns"
```
