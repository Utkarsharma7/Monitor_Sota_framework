"""
SQLite database utility for the CLI. Mirrors the Android Room schema
but uses plain sqlite3 for desktop access.
"""

import json
import sqlite3
from pathlib import Path
from typing import Optional


class SumpDB:
    """Lightweight wrapper around the SUMP SQLite database for CLI operations."""

    def __init__(self, db_path: str | Path):
        self.db_path = str(db_path)
        self._ensure_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA journal_mode=WAL")
        conn.execute("PRAGMA foreign_keys=ON")
        return conn

    def _ensure_schema(self):
        """Create tables if they don't exist."""
        conn = self._connect()
        schema_sql = Path(__file__).parent.parent.parent.parent / "db" / "src" / "main" / "assets" / "migrations" / "V1__init.sql"
        if schema_sql.exists():
            conn.executescript(schema_sql.read_text())

        schema_v2 = Path(__file__).parent.parent.parent.parent / "db" / "src" / "main" / "assets" / "migrations" / "V2__add_eval.sql"
        if schema_v2.exists():
            try:
                conn.executescript(schema_v2.read_text())
            except sqlite3.OperationalError:
                pass  # Tables already exist

        conn.commit()
        conn.close()

    def insert_metric_event(self, event: dict):
        conn = self._connect()
        conn.execute(
            """INSERT INTO metric_events 
               (run_id, timestamp_ns, category, key, value, unit, backend_tag, phase, metadata_json)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                event.get("run_id", ""),
                event.get("timestamp_ns", 0),
                event.get("category", ""),
                event.get("key", ""),
                event.get("value", 0.0),
                event.get("unit", ""),
                event.get("backend", ""),
                event.get("phase"),
                json.dumps(event.get("metadata", {})),
            ),
        )
        conn.commit()
        conn.close()

    def insert_run(self, run_data: dict):
        conn = self._connect()
        conn.execute(
            """INSERT OR REPLACE INTO runs 
               (run_id, backend, model_name, quant_scheme, device_id, 
                start_ts, num_runs, warmup_runs, max_tokens, config_json, status)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                run_data["run_id"],
                run_data.get("backend", "both"),
                run_data.get("model_name", ""),
                run_data.get("quant_scheme", ""),
                run_data.get("device_id", ""),
                run_data.get("start_ts", 0),
                run_data.get("num_runs", 10),
                run_data.get("warmup_runs", 3),
                run_data.get("max_tokens", 256),
                json.dumps(run_data),
                "running",
            ),
        )
        conn.commit()
        conn.close()

    def get_run_data(self, run_id: str) -> Optional[dict]:
        conn = self._connect()
        row = conn.execute("SELECT * FROM runs WHERE run_id = ?", (run_id,)).fetchone()
        if not row:
            conn.close()
            return None

        run_data = dict(row)

        metrics_rows = conn.execute(
            "SELECT * FROM metric_events WHERE run_id = ? ORDER BY timestamp_ns",
            (run_id,),
        ).fetchall()
        run_data["metric_events"] = [dict(r) for r in metrics_rows]

        per_ops = conn.execute(
            "SELECT * FROM per_op_events WHERE run_id = ? ORDER BY timestamp_ns",
            (run_id,),
        ).fetchall()
        run_data["per_op_events"] = [dict(r) for r in per_ops]

        # Aggregate metrics
        agg = {}
        for key in ["ttft_ms", "tpot_ms_per_token", "tokens_per_second", "peak_rss_mb",
                     "cold_load_ms", "tokenizer_init_ms", "cpu_utilisation_pct",
                     "gpu_busy_pct", "cpu_temp_celsius", "gpu_temp_celsius", "battery_drain_ma"]:
            row_agg = conn.execute(
                "SELECT AVG(value) as avg_val, MIN(value) as min_val, MAX(value) as max_val "
                "FROM metric_events WHERE run_id = ? AND key = ?",
                (run_id, key),
            ).fetchone()
            if row_agg and row_agg["avg_val"] is not None:
                agg[f"avg_{key}"] = row_agg["avg_val"]
                agg[f"min_{key}"] = row_agg["min_val"]
                agg[f"max_{key}"] = row_agg["max_val"]

        run_data["metrics"] = agg
        conn.close()
        return run_data

    def get_run_summary(self, run_id: str) -> Optional[dict]:
        conn = self._connect()
        backends = conn.execute(
            "SELECT DISTINCT backend_tag FROM metric_events WHERE run_id = ?",
            (run_id,),
        ).fetchall()

        if not backends:
            conn.close()
            return None

        summary = {}
        for b_row in backends:
            backend = b_row["backend_tag"]
            metrics = {}
            for key in ["ttft_ms", "tokens_per_second", "peak_rss_mb", "cold_load_ms"]:
                row = conn.execute(
                    "SELECT AVG(value) as avg_val FROM metric_events "
                    "WHERE run_id = ? AND key = ? AND backend_tag = ?",
                    (run_id, key, backend),
                ).fetchone()
                if row and row["avg_val"] is not None:
                    rename = {"ttft_ms": "avg_ttft_ms", "tokens_per_second": "avg_tps"}.get(key, key)
                    metrics[rename] = row["avg_val"]

            # Percentiles for TTFT
            ttft_rows = conn.execute(
                "SELECT value FROM metric_events "
                "WHERE run_id = ? AND key = 'ttft_ms' AND backend_tag = ? ORDER BY value",
                (run_id, backend),
            ).fetchall()
            if ttft_rows:
                vals = [r["value"] for r in ttft_rows]
                metrics["p50_ttft_ms"] = _percentile(vals, 50)
                metrics["p95_ttft_ms"] = _percentile(vals, 95)

            summary[backend] = metrics

        conn.close()
        return summary

    def list_runs(self, limit: int = 20) -> list[dict]:
        conn = self._connect()
        rows = conn.execute(
            "SELECT * FROM runs ORDER BY start_ts DESC LIMIT ?", (limit,)
        ).fetchall()
        conn.close()
        return [dict(r) for r in rows]

    def run_query(self, query: str, limit: int = 100) -> list[dict]:
        conn = self._connect()
        rows = conn.execute(query).fetchmany(limit)
        conn.close()
        return [dict(r) for r in rows]


def _percentile(sorted_vals: list[float], p: float) -> float:
    if not sorted_vals:
        return 0.0
    k = (len(sorted_vals) - 1) * (p / 100.0)
    f = int(k)
    c = f + 1
    if c >= len(sorted_vals):
        return sorted_vals[f]
    d = k - f
    return sorted_vals[f] + d * (sorted_vals[c] - sorted_vals[f])
