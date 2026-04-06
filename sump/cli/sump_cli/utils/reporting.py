"""
Report generation utilities — HTML, JSON, CSV, Markdown.
"""

import csv
import json
from datetime import datetime
from pathlib import Path
from typing import Optional

REPORT_TEMPLATE = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>SUMP Benchmark Report — {run_id}</title>
<script src="https://cdn.plot.ly/plotly-2.27.0.min.js"></script>
<style>
  :root {{
    --bg: #0f0f0f; --surface: #1a1a1a; --border: #333;
    --text: #e0e0e0; --text-dim: #888; --accent: #00c853;
    --blue: #2979ff; --purple: #7c4dff; --orange: #ff6d00; --red: #cf6679;
  }}
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  body {{
    font-family: 'SF Mono', 'Fira Code', monospace;
    background: var(--bg); color: var(--text);
    max-width: 1200px; margin: 0 auto; padding: 24px;
  }}
  h1 {{ color: var(--accent); margin-bottom: 8px; font-size: 1.8rem; }}
  h2 {{ color: var(--text); margin: 32px 0 16px; font-size: 1.3rem; border-bottom: 1px solid var(--border); padding-bottom: 8px; }}
  .meta {{ color: var(--text-dim); font-size: 0.85rem; margin-bottom: 24px; }}
  .grid {{ display: grid; grid-template-columns: repeat(auto-fit, minmax(280px, 1fr)); gap: 16px; margin-bottom: 24px; }}
  .card {{
    background: var(--surface); border: 1px solid var(--border);
    border-radius: 8px; padding: 16px;
  }}
  .card .label {{ color: var(--text-dim); font-size: 0.75rem; text-transform: uppercase; }}
  .card .value {{ font-size: 1.8rem; font-weight: bold; color: var(--accent); margin: 4px 0; }}
  .card .unit {{ color: var(--text-dim); font-size: 0.8rem; }}
  .chart {{ background: var(--surface); border: 1px solid var(--border); border-radius: 8px; padding: 16px; margin-bottom: 24px; }}
  table {{ width: 100%; border-collapse: collapse; margin-bottom: 24px; }}
  th {{ text-align: left; padding: 8px 12px; background: var(--surface); color: var(--accent); border-bottom: 2px solid var(--border); }}
  td {{ padding: 8px 12px; border-bottom: 1px solid var(--border); }}
  .positive {{ color: #4caf50; }}
  .negative {{ color: var(--red); }}
  footer {{ color: var(--text-dim); font-size: 0.75rem; margin-top: 48px; text-align: center; }}
</style>
</head>
<body>

<h1>SUMP Benchmark Report</h1>
<div class="meta">
  Run ID: {run_id} | Backend: {backend} | Model: {model_name} | Generated: {timestamp}
</div>

<h2>Headline Metrics</h2>
<div class="grid">
  {metric_cards}
</div>

<h2>Latency Distribution</h2>
<div class="chart" id="latency-chart"></div>

<h2>Throughput Over Time</h2>
<div class="chart" id="throughput-chart"></div>

<h2>Resource Utilization</h2>
<div class="chart" id="resource-chart"></div>

<h2>Detailed Metrics</h2>
<table>
  <thead><tr><th>Metric</th><th>Mean</th><th>Min</th><th>Max</th><th>P50</th><th>P95</th></tr></thead>
  <tbody>{metric_rows}</tbody>
</table>

<h2>Per-Op Breakdown (Top 20)</h2>
<table>
  <thead><tr><th>Operator</th><th>Kernel</th><th>Total Time (us)</th><th>Calls</th><th>Avg (us)</th></tr></thead>
  <tbody>{op_rows}</tbody>
</table>

<footer>SUMP v1.0 — Small-Model Universal Monitoring & Profiling Framework</footer>

<script>
{plotly_js}
</script>
</body>
</html>
"""


def generate_html_report(run_data: dict, output_path: str):
    """Generate a self-contained HTML report with embedded Plotly charts."""
    run_id = run_data.get("run_id", "unknown")
    backend = run_data.get("backend", "unknown")
    model_name = run_data.get("model_name", "unknown")
    metrics = run_data.get("metrics", {})
    metric_events = run_data.get("metric_events", [])
    per_op_events = run_data.get("per_op_events", [])

    # Metric cards
    card_data = [
        ("Avg TTFT", metrics.get("avg_ttft_ms", "--"), "ms"),
        ("Avg TPS", metrics.get("avg_tokens_per_second", "--"), "tok/s"),
        ("Peak RSS", metrics.get("max_peak_rss_mb", "--"), "MB"),
        ("Cold Load", metrics.get("avg_cold_load_ms", "--"), "ms"),
        ("CPU Util", metrics.get("avg_cpu_utilisation_pct", "--"), "%"),
        ("GPU Busy", metrics.get("avg_gpu_busy_pct", "--"), "%"),
    ]

    metric_cards = ""
    for label, value, unit in card_data:
        val_str = f"{value:.2f}" if isinstance(value, float) else str(value)
        metric_cards += f'<div class="card"><div class="label">{label}</div>'
        metric_cards += f'<div class="value">{val_str}</div>'
        metric_cards += f'<div class="unit">{unit}</div></div>\n'

    # Metric table rows
    metric_rows = ""
    for key in sorted(set(e.get("key", "") for e in metric_events)):
        vals = [e["value"] for e in metric_events if e.get("key") == key]
        if vals:
            sorted_vals = sorted(vals)
            metric_rows += f"<tr><td>{key}</td>"
            metric_rows += f"<td>{sum(vals)/len(vals):.2f}</td>"
            metric_rows += f"<td>{min(vals):.2f}</td><td>{max(vals):.2f}</td>"
            metric_rows += f"<td>{_percentile(sorted_vals, 50):.2f}</td>"
            metric_rows += f"<td>{_percentile(sorted_vals, 95):.2f}</td></tr>\n"

    # Per-op table
    op_summary: dict[str, dict] = {}
    for op in per_op_events:
        name = op.get("op_name", "?")
        kernel = op.get("kernel_name", "")
        dur = op.get("duration_us", 0)
        key = f"{name}|{kernel}"
        if key not in op_summary:
            op_summary[key] = {"name": name, "kernel": kernel, "total": 0, "count": 0}
        op_summary[key]["total"] += dur
        op_summary[key]["count"] += 1

    sorted_ops = sorted(op_summary.values(), key=lambda x: x["total"], reverse=True)[:20]
    op_rows = ""
    for op in sorted_ops:
        avg = op["total"] / op["count"] if op["count"] > 0 else 0
        op_rows += f"<tr><td>{op['name']}</td><td>{op['kernel']}</td>"
        op_rows += f"<td>{op['total']:.1f}</td><td>{op['count']}</td><td>{avg:.1f}</td></tr>\n"

    # Plotly charts JS
    ttft_vals = [e["value"] for e in metric_events if e.get("key") == "ttft_ms"]
    tps_vals = [e["value"] for e in metric_events if e.get("key") == "tokens_per_second"]

    plotly_js = f"""
    Plotly.newPlot('latency-chart', [{{
        y: {json.dumps(ttft_vals)},
        type: 'box', name: 'TTFT (ms)',
        marker: {{color: '#00c853'}}
    }}], {{
        paper_bgcolor: '#1a1a1a', plot_bgcolor: '#1a1a1a',
        font: {{color: '#e0e0e0'}}, margin: {{t: 30}},
        yaxis: {{title: 'ms', gridcolor: '#333'}}
    }});

    Plotly.newPlot('throughput-chart', [{{
        y: {json.dumps(tps_vals)},
        type: 'scatter', mode: 'lines+markers', name: 'TPS',
        line: {{color: '#2979ff'}}
    }}], {{
        paper_bgcolor: '#1a1a1a', plot_bgcolor: '#1a1a1a',
        font: {{color: '#e0e0e0'}}, margin: {{t: 30}},
        xaxis: {{title: 'Iteration', gridcolor: '#333'}},
        yaxis: {{title: 'Tokens/sec', gridcolor: '#333'}}
    }});
    """

    html = REPORT_TEMPLATE.format(
        run_id=run_id[:8],
        backend=backend,
        model_name=model_name,
        timestamp=datetime.now().isoformat(),
        metric_cards=metric_cards,
        metric_rows=metric_rows,
        op_rows=op_rows,
        plotly_js=plotly_js,
    )

    Path(output_path).write_text(html, encoding="utf-8")


def generate_json_export(run_data: dict, output_path: str):
    """Export full run data as JSON."""
    Path(output_path).write_text(json.dumps(run_data, indent=2, default=str), encoding="utf-8")


def generate_csv_export(run_data: dict, output_path: str):
    """Export metric_events as flat CSV."""
    events = run_data.get("metric_events", [])
    if not events:
        Path(output_path).write_text("No metric events.\n")
        return

    fieldnames = ["event_id", "run_id", "timestamp_ns", "category", "key",
                  "value", "unit", "backend_tag", "phase"]

    with open(output_path, "w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fieldnames, extrasaction="ignore")
        writer.writeheader()
        for event in events:
            writer.writerow(event)


def generate_markdown_summary(run_data: dict, output_path: str):
    """Generate a 1-page human-readable Markdown summary."""
    run_id = run_data.get("run_id", "unknown")
    backend = run_data.get("backend", "unknown")
    model_name = run_data.get("model_name", "unknown")
    metrics = run_data.get("metrics", {})

    lines = [
        f"# SUMP Benchmark Summary",
        f"",
        f"**Run ID:** `{run_id}`  ",
        f"**Backend:** {backend}  ",
        f"**Model:** {model_name}  ",
        f"**Generated:** {datetime.now().isoformat()}",
        f"",
        f"## Headline Metrics",
        f"",
        f"| Metric | Value |",
        f"|--------|-------|",
    ]

    headline = [
        ("Avg TTFT", "avg_ttft_ms", "ms"),
        ("Avg TPS", "avg_tokens_per_second", "tok/s"),
        ("Peak RSS", "max_peak_rss_mb", "MB"),
        ("Cold Load", "avg_cold_load_ms", "ms"),
        ("CPU Utilization", "avg_cpu_utilisation_pct", "%"),
        ("GPU Busy", "avg_gpu_busy_pct", "%"),
        ("CPU Temp", "max_cpu_temp_celsius", "C"),
        ("Battery Drain", "avg_battery_drain_ma", "mA"),
    ]

    for label, key, unit in headline:
        val = metrics.get(key)
        if val is not None:
            lines.append(f"| {label} | {val:.2f} {unit} |")
        else:
            lines.append(f"| {label} | -- |")

    num_events = len(run_data.get("metric_events", []))
    num_ops = len(run_data.get("per_op_events", []))
    lines += [
        f"",
        f"## Data Volume",
        f"",
        f"- **Metric Events:** {num_events:,}",
        f"- **Per-Op Events:** {num_ops:,}",
        f"",
        f"---",
        f"*Generated by SUMP v1.0*",
    ]

    Path(output_path).write_text("\n".join(lines), encoding="utf-8")


def generate_comparison_report(data_a: dict, data_b: dict, fmt: str, output_path: str):
    """Generate a comparison report between two runs."""
    if fmt == "json":
        combined = {"run_a": data_a, "run_b": data_b}
        Path(output_path).write_text(json.dumps(combined, indent=2, default=str))
    elif fmt == "csv":
        _comparison_csv(data_a, data_b, output_path)
    elif fmt == "html":
        _comparison_html(data_a, data_b, output_path)


def _comparison_csv(data_a: dict, data_b: dict, output_path: str):
    metrics_a = data_a.get("metrics", {})
    metrics_b = data_b.get("metrics", {})
    all_keys = sorted(set(list(metrics_a.keys()) + list(metrics_b.keys())))

    with open(output_path, "w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow(["metric", "run_a", "run_b", "delta_pct"])
        for key in all_keys:
            va = metrics_a.get(key, "")
            vb = metrics_b.get(key, "")
            delta = ""
            if isinstance(va, (int, float)) and isinstance(vb, (int, float)) and va != 0:
                delta = f"{((vb - va) / va) * 100:.1f}%"
            writer.writerow([key, va, vb, delta])


def _comparison_html(data_a: dict, data_b: dict, output_path: str):
    generate_html_report(data_a, output_path)


def _percentile(sorted_vals: list[float], p: float) -> float:
    if not sorted_vals:
        return 0.0
    k = (len(sorted_vals) - 1) * (p / 100.0)
    f = int(k)
    c = min(f + 1, len(sorted_vals) - 1)
    d = k - f
    return sorted_vals[f] + d * (sorted_vals[c] - sorted_vals[f])
