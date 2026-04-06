# SUMP — Small-Model Universal Monitoring & Profiling Framework

A unified monorepo that orchestrates, benchmarks, and deeply profiles **Small Language Model (SLM) inference on Android devices**. SUMP runs both **MLC-LLM** and **ExecuTorch** against the same model under identical conditions and produces normalized, side-by-side analysis — from quantization strategy and kernel fusion to memory layout, thread affinity, and power draw.

> **No Android Studio required.** Everything runs from the command line via ADB.

---

## Quick Start

### Prerequisites

| Tool | Version | Purpose |
|------|---------|---------|
| **Python** | 3.11+ | CLI + Dashboard backend |
| **Node.js** | 18+ | Dashboard frontend |
| **ADB** | Latest | Android device communication |
| **Android device** | API 29+ (Android 10) | Target device with USB debugging enabled |

**You do NOT need Android Studio.** ADB can be installed standalone:

```bash
# Windows (winget)
winget install Google.PlatformTools

# macOS (brew)
brew install android-platform-tools

# Linux (apt)
sudo apt install android-tools-adb

# Or download directly from:
# https://developer.android.com/tools/releases/platform-tools
```

### 1. Install the CLI

```bash
cd sump/cli
pip install -e .
```

Verify:
```bash
sump --version
# sump, version 1.0.0
```

### 2. Connect Your Phone

1. Enable **Developer Options** on your Android device
2. Enable **USB Debugging**
3. Connect via USB cable
4. Trust the computer when prompted

```bash
# Verify connection
sump devices
```

### 3. Run a Benchmark

```bash
# Quick test (3 runs, 64 tokens)
sump run --backend both --model ./models/llama3-1b-q4f16_1/ \
         --config configs/quick_bench.yaml

# Standard benchmark (10 runs, 256 tokens)
sump run --backend both --model ./models/llama3-1b-q4f16_1/ \
         --config configs/standard_bench.yaml --runs 10

# Stress test (50 runs, 512 tokens — for thermal analysis)
sump run --backend both --model ./models/llama3-1b-q4f16_1/ \
         --config configs/stress_bench.yaml
```

### 4. View Results

```bash
# Launch live dashboard
sump dashboard

# Generate reports
sump report --run-id <run-id> --format html
sump report --run-id <run-id> --format all

# Compare two runs
sump compare --run-a <id1> --run-b <id2>

# Ad-hoc SQL queries
sump db "SELECT key, AVG(value) FROM metric_events GROUP BY key"
```

### 5. Launch the Dashboard (Development Mode)

```bash
# Terminal 1: Backend
cd sump/dashboard/backend
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8000

# Terminal 2: Frontend
cd sump/dashboard/frontend
npm install
npm run dev
```

Open http://localhost:3000

---

## Project Structure

```
sump/
├── core/                  # Shared Kotlin abstractions
│   └── src/main/kotlin/   #   ModelAdapter, RunConfig, MetricEvent,
│                          #   MetricEventBus, RunOrchestrator, AdbTransport
├── db/                    # SQLite + Android Room
│   ├── src/main/kotlin/   #   Entities, DAOs, SumpDatabase, MetricWriter
│   └── src/main/assets/   #   SQL migration scripts (V1, V2)
├── backends/
│   ├── mlc/               # MLC-LLM driver (Kotlin + JNI C++)
│   └── executorch/        # ExecuTorch driver (Kotlin + JNI C++)
├── agent/                 # NDK Telemetry Agent (C++17)
│   ├── include/           #   sump_agent.h, ring_buffer.h
│   └── src/               #   cpu/memory/gpu/thermal/power samplers,
│                          #   SPSC ring buffer, TCP transport
├── app/                   # Android App (Jetpack Compose)
│   └── src/main/kotlin/   #   MainActivity, Dashboard/Run/Results/Settings UI
├── cli/                   # Python CLI (Click + Rich)
│   ├── sump_cli/
│   │   ├── commands/      #   run, compare, devices, models, dashboard, report, db
│   │   └── utils/         #   adb.py, db.py, reporting.py
│   └── pyproject.toml
├── dashboard/
│   ├── backend/           # FastAPI + WebSocket server
│   │   └── app/           #   Routers (metrics, runs, devices, ws), MetricCollector
│   └── frontend/          # React + Recharts + Tailwind
│       └── src/           #   9 dashboard panels, WebSocket hook
├── configs/               # RunConfig YAML presets
├── prompts/               # 50 diverse benchmark prompts
├── docs/                  # Architecture diagrams
├── build.gradle.kts       # Root Gradle build
└── settings.gradle.kts    # Module includes
```

---

## CLI Commands

| Command | Description |
|---------|-------------|
| `sump run` | Execute benchmark run. `--backend mlc\|executorch\|both` |
| `sump compare` | Side-by-side comparison of two runs |
| `sump devices` | List ADB-connected devices with SoC info |
| `sump models list` | Show registered models |
| `sump models add` | Register a local model artifact |
| `sump dashboard` | Launch the desktop dashboard server |
| `sump report` | Generate HTML/PDF/JSON/CSV/Markdown report |
| `sump db` | Run ad-hoc SQL queries against SUMP database |

---

## Metrics Captured

SUMP captures **7 metric domains** across both backends:

| Domain | Key Metrics |
|--------|-------------|
| **Latency** | TTFT (ms), TPOT per token (ms), end-to-end latency |
| **Throughput** | Tokens/second (prefill + decode), P50/P95/P99 |
| **Memory** | Peak RSS (MB), KV-cache (MB), GPU VRAM (MB) |
| **CPU** | Per-cluster utilization (%), frequency (MHz), L3 cache misses |
| **GPU** | Busy % (Adreno/KGSL), frequency, VRAM allocation |
| **Power/Thermal** | CPU/GPU temp (°C), battery drain (mA), energy per token (mJ), throttle events |
| **Model Quality** | Quantization scheme, compression ratio, perplexity, MMLU accuracy |

All metrics are tagged with `backend` (mlc \| executorch) and `run_id` for normalized comparison.

---

## Dashboard Panels

The live dashboard includes **9 panels** matching the PRD spec:

1. **Latency Timeline** — TTFT and TPOT over time, both backends overlaid
2. **Throughput Gauge** — Live tokens/sec with P50/P95 bands
3. **Memory Heatmap** — RSS, KV-cache, GPU VRAM stacked area
4. **CPU Cluster View** — Per-cluster utilization and frequency (big/mid/LITTLE)
5. **GPU Activity** — GPU busy %, frequency, VRAM sparklines
6. **Thermal & Power** — Temperature curves + battery drain
7. **Per-Op Flame Graph** — Operator-level timing breakdown
8. **Backend Comparison** — Side-by-side scorecard with delta %
9. **Quantization Panel** — Compression ratio vs perplexity scatter plot

---

## How It Works (No Android Studio)

SUMP is designed for **command-line-first** operation:

1. **Install the pre-compiled APK** onto your device via ADB:
   ```bash
   adb install sump-release.apk
   ```

2. **Push run config** to the device:
   ```bash
   sump run --backend both --model ./models/my_model/
   # This automatically:
   #   - Pushes config JSON to /data/local/tmp/
   #   - Starts the benchmark via ADB broadcast
   #   - Sets up ADB port forwarding (tcp:7700)
   #   - Streams live metrics to your terminal/dashboard
   #   - Saves everything to SQLite
   ```

3. **The Android app** acts as the on-device benchmark runner — it loads models,
   runs inference, and the NDK agent samples hardware counters. You never need
   to open Android Studio; the app is a headless worker controlled by ADB.

4. **All analysis happens on your desktop** — the Python CLI reads the SQLite
   database and the React dashboard connects via WebSocket.

---

## Building the Android App (Optional)

If you want to build the APK from source (requires Android SDK command-line tools, NOT Android Studio):

```bash
# Install Android SDK command-line tools
# https://developer.android.com/studio#command-line-tools-only

# Set environment
export ANDROID_HOME=$HOME/android-sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools

# Accept licenses
sdkmanager --licenses

# Install required SDK components
sdkmanager "platforms;android-34" "build-tools;34.0.0" "ndk;26.1.10909125"

# Build
cd sump
./gradlew assembleRelease
# APK will be at: app/build/outputs/apk/release/app-release.apk
```

---

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Android App | Kotlin + Jetpack Compose (minSdk 29) |
| Native Agent | C++17, Android NDK r26b |
| MLC-LLM | TVM-compiled, Vulkan/OpenCL |
| ExecuTorch | PyTorch runtime, XNNPACK/QNN HTP |
| Database | SQLite 3.45+ via Android Room (WAL mode) |
| CLI | Python 3.11, Click, Rich |
| Dashboard Backend | Python 3.11, FastAPI, uvicorn, WebSocket |
| Dashboard Frontend | React 18, Recharts, TanStack Query, Tailwind CSS, Vite |

---

## License

MIT
