"""
sump run — Execute a benchmark run against MLC-LLM, ExecuTorch, or both.

Example:
    sump run --backend both --model ./models/llama3-1b-q4f16_1/ \
             --config ./configs/standard_bench.yaml --runs 20 --warmup 3
"""

import json
import time
import uuid
from pathlib import Path

import click
import yaml
from rich.console import Console
from rich.live import Live
from rich.progress import Progress, SpinnerColumn, BarColumn, TextColumn, TimeElapsedColumn
from rich.table import Table

from sump_cli.utils.adb import get_connected_device, push_config, start_benchmark, stream_metrics
from sump_cli.utils.db import SumpDB


@click.command()
@click.option("--backend", "-b", type=click.Choice(["mlc", "executorch", "both"]), default="both",
              help="Backend to benchmark.")
@click.option("--model", "-m", required=True, type=click.Path(exists=True),
              help="Path to model directory or .pte file.")
@click.option("--config", "-c", type=click.Path(exists=True), default=None,
              help="YAML config file for run parameters.")
@click.option("--runs", "-n", type=int, default=10, help="Number of benchmark iterations.")
@click.option("--warmup", "-w", type=int, default=3, help="Number of warmup iterations.")
@click.option("--max-tokens", type=int, default=256, help="Maximum tokens to generate per run.")
@click.option("--output", "-o", type=click.Path(), default="./results",
              help="Output directory for results.")
@click.option("--prompt", "-p", type=str, default=None,
              help="Single prompt to use (overrides prompt file).")
@click.option("--prompt-file", type=click.Path(exists=True), default=None,
              help="File with prompts (one per line).")
@click.pass_context
def run(ctx, backend, model, config, runs, warmup, max_tokens, output, prompt, prompt_file):
    """Execute a benchmark run on connected Android device."""
    console: Console = ctx.obj["console"]
    run_id = str(uuid.uuid4())

    console.print(f"\n[bold green]SUMP Benchmark Run[/bold green]")
    console.print(f"  Run ID:    {run_id}")
    console.print(f"  Backend:   {backend}")
    console.print(f"  Model:     {model}")
    console.print(f"  Runs:      {runs} (+ {warmup} warmup)")
    console.print(f"  Max Tokens:{max_tokens}")
    console.print()

    # Load config from YAML if provided
    run_config = {}
    if config:
        with open(config) as f:
            run_config = yaml.safe_load(f)
        console.print(f"  Config loaded from: {config}")

    # Override with CLI flags
    run_config.update({
        "run_id": run_id,
        "backend": backend,
        "model_path": str(Path(model).resolve()),
        "num_runs": runs,
        "warmup_runs": warmup,
        "max_tokens": max_tokens,
        "output_dir": output,
    })

    # Load prompts
    prompts = []
    if prompt:
        prompts = [prompt]
    elif prompt_file:
        prompts = Path(prompt_file).read_text().strip().splitlines()
    run_config["prompts"] = prompts

    # Ensure output directory
    output_path = Path(output)
    output_path.mkdir(parents=True, exist_ok=True)

    # Check ADB device
    try:
        device = get_connected_device()
        console.print(f"  Device:    {device['model']} ({device['serial']})")
        console.print(f"  SoC:       {device['soc']}")
        console.print(f"  Android:   API {device['api_level']}")
    except Exception as e:
        console.print(f"[red]Error:[/red] {e}")
        console.print("[yellow]Tip:[/yellow] Connect a device via USB and enable USB debugging.")
        raise click.Abort()

    console.print()

    # Save config
    config_path = output_path / f"{run_id}_config.json"
    config_path.write_text(json.dumps(run_config, indent=2))

    # Push config and start benchmark on device
    try:
        push_config(device["serial"], run_config)
    except Exception as e:
        console.print(f"[red]Failed to push config:[/red] {e}")
        raise click.Abort()

    # Run with progress tracking
    db = SumpDB(output_path / "sump.db")

    with Progress(
        SpinnerColumn(),
        TextColumn("[progress.description]{task.description}"),
        BarColumn(),
        TextColumn("[progress.percentage]{task.percentage:>3.0f}%"),
        TimeElapsedColumn(),
        console=console,
    ) as progress:
        task = progress.add_task("Running benchmark...", total=runs)

        try:
            start_benchmark(device["serial"], run_config)

            for event in stream_metrics(device["serial"], port=7700):
                db.insert_metric_event(event)

                if event.get("key") == "iteration_complete":
                    progress.advance(task)
                    iteration = int(event.get("value", 0))
                    backend_tag = event.get("backend", "")
                    progress.update(
                        task,
                        description=f"[{backend_tag}] Iteration {iteration}/{runs}"
                    )

        except KeyboardInterrupt:
            console.print("\n[yellow]Benchmark interrupted by user[/yellow]")
        except Exception as e:
            console.print(f"\n[red]Benchmark failed:[/red] {e}")

    # Print summary
    console.print()
    summary = db.get_run_summary(run_id)
    if summary:
        _print_summary(console, summary, backend)

    console.print(f"\n[green]Results saved to:[/green] {output_path}")
    console.print(f"[green]Database:[/green] {output_path / 'sump.db'}")
    console.print(f"\nTo generate a report: [bold]sump report --run-id {run_id}[/bold]")


def _print_summary(console: Console, summary: dict, backend: str):
    table = Table(title="Benchmark Summary", show_header=True, header_style="bold cyan")
    table.add_column("Metric", style="dim")

    backends = ["mlc", "executorch"] if backend == "both" else [backend]
    for b in backends:
        table.add_column(b.upper(), justify="right")

    if backend == "both":
        table.add_column("Delta %", justify="right", style="yellow")

    metrics = [
        ("Avg TTFT", "avg_ttft_ms", "ms"),
        ("P50 TTFT", "p50_ttft_ms", "ms"),
        ("P95 TTFT", "p95_ttft_ms", "ms"),
        ("Avg TPS", "avg_tps", "tok/s"),
        ("Peak RSS", "peak_rss_mb", "MB"),
        ("Cold Load", "cold_load_ms", "ms"),
    ]

    for label, key, unit in metrics:
        row = [f"{label} ({unit})"]
        values = []
        for b in backends:
            val = summary.get(b, {}).get(key, "--")
            if isinstance(val, float):
                row.append(f"{val:.2f}")
                values.append(val)
            else:
                row.append(str(val))
                values.append(None)

        if backend == "both" and len(values) == 2 and all(v is not None for v in values):
            if values[0] != 0:
                delta = ((values[1] - values[0]) / values[0]) * 100
                color = "green" if delta < 0 else "red"
                row.append(f"[{color}]{delta:+.1f}%[/{color}]")
            else:
                row.append("--")

        table.add_row(*row)

    console.print(table)
