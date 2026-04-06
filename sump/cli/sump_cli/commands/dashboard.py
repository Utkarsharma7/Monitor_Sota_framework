"""
sump dashboard — Launch the desktop dashboard server.
"""

import subprocess
import sys
import webbrowser
from pathlib import Path

import click
from rich.console import Console


@click.command()
@click.option("--port", "-p", type=int, default=8000, help="Dashboard server port.")
@click.option("--host", type=str, default="127.0.0.1", help="Host to bind to.")
@click.option("--no-browser", is_flag=True, help="Don't auto-open the browser.")
@click.option("--adb-port", type=int, default=7700, help="ADB forward port for live metrics.")
@click.pass_context
def dashboard(ctx, port, host, no_browser, adb_port):
    """Launch the desktop dashboard server (opens browser)."""
    console: Console = ctx.obj["console"]

    console.print(f"\n[bold green]SUMP Dashboard[/bold green]")
    console.print(f"  Server:     http://{host}:{port}")
    console.print(f"  ADB Port:   {adb_port}")
    console.print()

    # Set up ADB port forwarding
    try:
        subprocess.run(
            ["adb", "forward", f"tcp:{adb_port}", f"tcp:{adb_port}"],
            capture_output=True, text=True, check=True
        )
        console.print(f"  [green]ADB forwarding:[/green] tcp:{adb_port} -> tcp:{adb_port}")
    except (subprocess.CalledProcessError, FileNotFoundError):
        console.print(f"  [yellow]ADB forwarding failed — live mode unavailable[/yellow]")

    # Find dashboard backend
    dashboard_dir = Path(__file__).parent.parent.parent.parent / "dashboard" / "backend"
    if not dashboard_dir.exists():
        console.print(f"[red]Dashboard backend not found at {dashboard_dir}[/red]")
        raise click.Abort()

    if not no_browser:
        webbrowser.open(f"http://{host}:{port}")

    console.print(f"\n  Starting server... (Ctrl+C to stop)\n")

    try:
        subprocess.run(
            [
                sys.executable, "-m", "uvicorn",
                "app.main:app",
                "--host", host,
                "--port", str(port),
                "--reload",
            ],
            cwd=str(dashboard_dir),
        )
    except KeyboardInterrupt:
        console.print("\n[yellow]Dashboard stopped.[/yellow]")
