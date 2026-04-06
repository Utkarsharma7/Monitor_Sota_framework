"""
sump compare — Load two run_ids and generate side-by-side comparison.

Example:
    sump compare --run-a abc123 --run-b def456 --format html
"""

import click
from rich.console import Console
from rich.table import Table

from sump_cli.utils.db import SumpDB
from sump_cli.utils.reporting import generate_comparison_report


@click.command()
@click.option("--run-a", required=True, help="First run ID to compare.")
@click.option("--run-b", required=True, help="Second run ID to compare.")
@click.option("--db-path", type=click.Path(exists=True), default="./results/sump.db",
              help="Path to SUMP database.")
@click.option("--format", "-f", "fmt", type=click.Choice(["table", "html", "json", "csv"]),
              default="table", help="Output format.")
@click.option("--output", "-o", type=click.Path(), default=None,
              help="Output file path (for html/json/csv).")
@click.pass_context
def compare(ctx, run_a, run_b, db_path, fmt, output):
    """Compare two benchmark runs side-by-side."""
    console: Console = ctx.obj["console"]
    db = SumpDB(db_path)

    console.print(f"\n[bold green]SUMP Run Comparison[/bold green]")
    console.print(f"  Run A: {run_a}")
    console.print(f"  Run B: {run_b}")
    console.print()

    data_a = db.get_run_data(run_a)
    data_b = db.get_run_data(run_b)

    if not data_a:
        console.print(f"[red]Run A ({run_a}) not found in database.[/red]")
        raise click.Abort()
    if not data_b:
        console.print(f"[red]Run B ({run_b}) not found in database.[/red]")
        raise click.Abort()

    if fmt == "table":
        _print_comparison_table(console, data_a, data_b)
    else:
        out_path = output or f"comparison_{run_a[:8]}_{run_b[:8]}.{fmt}"
        generate_comparison_report(data_a, data_b, fmt, out_path)
        console.print(f"[green]Report saved to:[/green] {out_path}")


def _print_comparison_table(console: Console, data_a: dict, data_b: dict):
    table = Table(title="Side-by-Side Comparison", show_header=True, header_style="bold cyan")
    table.add_column("Metric", style="dim")
    table.add_column(f"Run A ({data_a.get('backend', '?')})", justify="right")
    table.add_column(f"Run B ({data_b.get('backend', '?')})", justify="right")
    table.add_column("Delta %", justify="right")

    comparison_metrics = [
        ("Avg TTFT (ms)", "avg_ttft_ms"),
        ("P50 TTFT (ms)", "p50_ttft_ms"),
        ("P95 TTFT (ms)", "p95_ttft_ms"),
        ("P99 TTFT (ms)", "p99_ttft_ms"),
        ("Avg TPS (tok/s)", "avg_tps"),
        ("Peak RSS (MB)", "peak_rss_mb"),
        ("GPU Busy (%)", "avg_gpu_busy_pct"),
        ("CPU Util (%)", "avg_cpu_util_pct"),
        ("Cold Load (ms)", "cold_load_ms"),
        ("Tokenizer Init (ms)", "tokenizer_init_ms"),
        ("CPU Temp (C)", "max_cpu_temp"),
        ("GPU Temp (C)", "max_gpu_temp"),
        ("Battery Drain (mA)", "avg_battery_drain_ma"),
    ]

    for label, key in comparison_metrics:
        val_a = data_a.get("metrics", {}).get(key)
        val_b = data_b.get("metrics", {}).get(key)

        str_a = f"{val_a:.2f}" if isinstance(val_a, (int, float)) else "--"
        str_b = f"{val_b:.2f}" if isinstance(val_b, (int, float)) else "--"

        delta_str = "--"
        if isinstance(val_a, (int, float)) and isinstance(val_b, (int, float)) and val_a != 0:
            delta = ((val_b - val_a) / val_a) * 100
            color = "green" if delta < 0 else "red"
            delta_str = f"[{color}]{delta:+.1f}%[/{color}]"

        table.add_row(label, str_a, str_b, delta_str)

    console.print(table)
