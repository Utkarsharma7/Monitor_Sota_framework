"""
sump devices — List connected Android devices and their capabilities.
"""

import click
from rich.console import Console
from rich.table import Table

from sump_cli.utils.adb import list_devices, get_device_details


@click.command()
@click.option("--check", is_flag=True, help="Check prerequisites for each device.")
@click.pass_context
def devices(ctx, check):
    """List ADB-connected devices with SoC info and prerequisites."""
    console: Console = ctx.obj["console"]

    console.print("\n[bold green]Connected Devices[/bold green]\n")

    try:
        device_list = list_devices()
    except Exception as e:
        console.print(f"[red]ADB error:[/red] {e}")
        console.print("[yellow]Make sure ADB is installed and in your PATH.[/yellow]")
        raise click.Abort()

    if not device_list:
        console.print("[yellow]No devices connected.[/yellow]")
        console.print("Connect a device via USB and enable USB debugging.")
        return

    table = Table(show_header=True, header_style="bold cyan")
    table.add_column("Serial", style="dim")
    table.add_column("Model")
    table.add_column("SoC")
    table.add_column("Android API")
    table.add_column("GPU")
    table.add_column("RAM")

    if check:
        table.add_column("Vulkan")
        table.add_column("ADB Root")

    for dev in device_list:
        details = get_device_details(dev["serial"])
        row = [
            dev["serial"],
            details.get("model", "unknown"),
            details.get("soc", "unknown"),
            str(details.get("api_level", "?")),
            details.get("gpu", "unknown"),
            f"{details.get('ram_mb', 0)} MB",
        ]

        if check:
            vulkan_ok = details.get("vulkan_version", None)
            row.append("[green]Yes[/green]" if vulkan_ok else "[red]No[/red]")
            row.append("[green]Yes[/green]" if details.get("adb_root") else "[yellow]No[/yellow]")

        table.add_row(*row)

    console.print(table)
    console.print(f"\n  {len(device_list)} device(s) found.")
