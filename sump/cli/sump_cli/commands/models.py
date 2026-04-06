"""
sump models — Manage the local model registry.
"""

import json
import hashlib
from pathlib import Path

import click
from rich.console import Console
from rich.table import Table

REGISTRY_PATH = Path("configs/model_registry.yaml")


@click.group()
@click.pass_context
def models(ctx):
    """Manage registered models and their quantization variants."""
    pass


@models.command("list")
@click.pass_context
def models_list(ctx):
    """Show registered models and their quantization variants."""
    console: Console = ctx.obj["console"]
    console.print("\n[bold green]Model Registry[/bold green]\n")

    try:
        import yaml
        if REGISTRY_PATH.exists():
            with open(REGISTRY_PATH) as f:
                registry = yaml.safe_load(f) or {}
        else:
            registry = {}
    except ImportError:
        console.print("[red]PyYAML required. Install with: pip install pyyaml[/red]")
        return

    model_list = registry.get("models", [])
    if not model_list:
        console.print("[yellow]No models registered.[/yellow]")
        console.print(f"Add models with: [bold]sump models add --path <model_dir>[/bold]")
        return

    table = Table(show_header=True, header_style="bold cyan")
    table.add_column("Name")
    table.add_column("Family")
    table.add_column("Params")
    table.add_column("Quant")
    table.add_column("Format")
    table.add_column("Size")
    table.add_column("Path")

    for m in model_list:
        size_mb = m.get("size_bytes", 0) / (1024 * 1024)
        table.add_row(
            m.get("name", "?"),
            m.get("family", "?"),
            f"{m.get('param_count_b', '?')}B",
            m.get("quant_scheme", "?"),
            m.get("format", "?"),
            f"{size_mb:.0f} MB",
            m.get("path", "?"),
        )

    console.print(table)


@models.command("add")
@click.option("--path", "-p", required=True, type=click.Path(exists=True),
              help="Path to model directory or .pte file.")
@click.option("--name", "-n", type=str, default=None, help="Model name (auto-detected if omitted).")
@click.option("--family", type=str, default=None, help="Model family (e.g. llama3, gemma2, phi3).")
@click.option("--params", type=float, default=None, help="Parameter count in billions.")
@click.option("--quant", type=str, default=None, help="Quantization scheme (e.g. q4f16_1, int8).")
@click.pass_context
def models_add(ctx, path, name, family, params, quant):
    """Register a local model artifact into the model registry."""
    console: Console = ctx.obj["console"]
    model_path = Path(path).resolve()

    if model_path.is_file():
        model_format = model_path.suffix.lstrip(".")
        size_bytes = model_path.stat().st_size
        detected_name = model_path.stem
    else:
        has_so = any(f.suffix == ".so" for f in model_path.iterdir())
        has_pte = any(f.suffix == ".pte" for f in model_path.iterdir())
        model_format = "mlc" if has_so else ("pte" if has_pte else "unknown")
        size_bytes = sum(f.stat().st_size for f in model_path.rglob("*") if f.is_file())
        detected_name = model_path.name

    entry = {
        "name": name or detected_name,
        "family": family or _detect_family(detected_name),
        "param_count_b": params or _detect_params(detected_name),
        "quant_scheme": quant or _detect_quant(detected_name),
        "format": model_format,
        "path": str(model_path),
        "size_bytes": size_bytes,
    }

    try:
        import yaml
        REGISTRY_PATH.parent.mkdir(parents=True, exist_ok=True)
        registry = {}
        if REGISTRY_PATH.exists():
            with open(REGISTRY_PATH) as f:
                registry = yaml.safe_load(f) or {}

        if "models" not in registry:
            registry["models"] = []

        registry["models"] = [m for m in registry["models"] if m.get("name") != entry["name"]]
        registry["models"].append(entry)

        with open(REGISTRY_PATH, "w") as f:
            yaml.dump(registry, f, default_flow_style=False)

        console.print(f"[green]Model registered:[/green] {entry['name']}")
        console.print(f"  Family: {entry['family']}, Params: {entry['param_count_b']}B")
        console.print(f"  Quant: {entry['quant_scheme']}, Format: {entry['format']}")
        console.print(f"  Size: {size_bytes / 1024 / 1024:.0f} MB")

    except ImportError:
        console.print("[red]PyYAML required.[/red]")


def _detect_family(name: str) -> str:
    name_lower = name.lower()
    families = ["llama", "gemma", "phi", "qwen", "mistral", "tinyllama"]
    for f in families:
        if f in name_lower:
            return f
    return "unknown"


def _detect_params(name: str) -> float:
    import re
    match = re.search(r"(\d+\.?\d*)[bB]", name)
    if match:
        return float(match.group(1))
    return 0.0


def _detect_quant(name: str) -> str:
    name_lower = name.lower()
    quants = ["q4f16_1", "q4f16", "q4f32", "q8f16", "q3f16", "int4", "int8", "fp16"]
    for q in quants:
        if q in name_lower:
            return q
    return "unknown"
