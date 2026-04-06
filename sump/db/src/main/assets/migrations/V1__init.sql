-- SUMP Database Schema V1 — Foundation tables
-- All metrics tagged with backend (mlc|executorch) and run_id for side-by-side comparison

CREATE TABLE IF NOT EXISTS devices (
    device_id TEXT PRIMARY KEY NOT NULL,
    adb_serial TEXT NOT NULL,
    model TEXT NOT NULL,
    manufacturer TEXT NOT NULL,
    soc_model TEXT NOT NULL,
    android_api INTEGER NOT NULL,
    cpu_clusters_json TEXT NOT NULL,
    gpu_model TEXT NOT NULL,
    total_ram_mb INTEGER NOT NULL,
    vulkan_version TEXT
);

CREATE TABLE IF NOT EXISTS models (
    model_id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    family TEXT NOT NULL,
    param_count_b REAL NOT NULL,
    quant_scheme TEXT NOT NULL,
    weight_bits INTEGER NOT NULL,
    activation_bits INTEGER,
    source_url TEXT,
    sha256 TEXT,
    file_size_bytes INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS runs (
    run_id TEXT PRIMARY KEY NOT NULL,
    backend TEXT NOT NULL,
    model_name TEXT NOT NULL,
    model_family TEXT NOT NULL DEFAULT '',
    quant_scheme TEXT NOT NULL,
    device_id TEXT NOT NULL,
    start_ts INTEGER NOT NULL,
    end_ts INTEGER,
    num_runs INTEGER NOT NULL,
    warmup_runs INTEGER NOT NULL,
    max_tokens INTEGER NOT NULL,
    config_json TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'running',
    avg_ttft_ms REAL,
    avg_tps REAL,
    p50_ttft_ms REAL,
    p95_ttft_ms REAL,
    p99_ttft_ms REAL,
    tags_json TEXT NOT NULL DEFAULT '{}',
    FOREIGN KEY (device_id) REFERENCES devices(device_id)
);

CREATE TABLE IF NOT EXISTS metric_events (
    event_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    run_id TEXT NOT NULL,
    timestamp_ns INTEGER NOT NULL,
    category TEXT NOT NULL,
    key TEXT NOT NULL,
    value REAL NOT NULL,
    unit TEXT NOT NULL,
    backend_tag TEXT NOT NULL,
    phase TEXT,
    metadata_json TEXT NOT NULL DEFAULT '{}',
    FOREIGN KEY (run_id) REFERENCES runs(run_id) ON DELETE CASCADE
);

CREATE INDEX idx_metric_events_run_id ON metric_events(run_id);
CREATE INDEX idx_metric_events_category ON metric_events(category);
CREATE INDEX idx_metric_events_key ON metric_events(key);
CREATE INDEX idx_metric_events_backend ON metric_events(backend_tag);
CREATE INDEX idx_metric_events_composite ON metric_events(run_id, category, key);

CREATE TABLE IF NOT EXISTS per_op_events (
    op_event_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    run_id TEXT NOT NULL,
    phase TEXT NOT NULL,
    op_name TEXT NOT NULL,
    kernel_name TEXT,
    duration_us REAL NOT NULL,
    input_shapes_json TEXT NOT NULL DEFAULT '[]',
    backend_tag TEXT NOT NULL,
    timestamp_ns INTEGER NOT NULL,
    metadata_json TEXT NOT NULL DEFAULT '{}',
    FOREIGN KEY (run_id) REFERENCES runs(run_id) ON DELETE CASCADE
);

CREATE INDEX idx_per_op_events_run_id ON per_op_events(run_id);
CREATE INDEX idx_per_op_events_op_name ON per_op_events(op_name);
CREATE INDEX idx_per_op_events_run_phase ON per_op_events(run_id, phase);
