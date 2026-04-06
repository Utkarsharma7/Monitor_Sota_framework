"""
SUMP CLI entry point.
All subcommands are registered here via Click groups.
"""

import click
from rich.console import Console

from sump_cli.commands.run import run
from sump_cli.commands.compare import compare
from sump_cli.commands.devices import devices
from sump_cli.commands.models import models
from sump_cli.commands.dashboard import dashboard
from sump_cli.commands.report import report
from sump_cli.commands.db import db

console = Console()

BANNER = r"""
 ____  _   _ __  __ ____
/ ___|| | | |  \/  |  _ \
\___ \| | | | |\/| | |_) |
 ___) | |_| | |  | |  __/
|____/ \___/|_|  |_|_|

Small-Model Universal Monitoring & Profiling Framework
"""


@click.group()
@click.version_option(version="1.0.0", prog_name="sump")
@click.option("--verbose", "-v", is_flag=True, help="Enable verbose output.")
@click.pass_context
def cli(ctx, verbose):
    """SUMP — Benchmark and profile SLM inference on Android."""
    ctx.ensure_object(dict)
    ctx.obj["verbose"] = verbose
    ctx.obj["console"] = console


cli.add_command(run)
cli.add_command(compare)
cli.add_command(devices)
cli.add_command(models)
cli.add_command(dashboard)
cli.add_command(report)
cli.add_command(db)


def main():
    cli(obj={})


if __name__ == "__main__":
    main()
