"""
sump db — Ad-hoc SQL queries against the SUMP database.
"""

import sqlite3

import click
from rich.console import Console
from rich.table import Table


@click.command()
@click.argument("query")
@click.option("--db-path", type=click.Path(exists=True), default="./results/sump.db",
              help="Path to SUMP database.")
@click.option("--limit", "-l", type=int, default=50, help="Max rows to display.")
@click.pass_context
def db(ctx, query, db_path, limit):
    """Run an ad-hoc SQL query against the local SUMP database."""
    console: Console = ctx.obj["console"]

    try:
        conn = sqlite3.connect(db_path)
        conn.row_factory = sqlite3.Row
        cursor = conn.execute(query)
        rows = cursor.fetchmany(limit)

        if not rows:
            console.print("[yellow]Query returned no results.[/yellow]")
            return

        columns = [desc[0] for desc in cursor.description]
        table = Table(show_header=True, header_style="bold cyan")
        for col in columns:
            table.add_column(col)

        for row in rows:
            table.add_row(*[str(row[col]) for col in columns])

        console.print(table)

        total = cursor.rowcount
        if total > limit:
            console.print(f"\n[dim]Showing {limit} of {total} rows. Use --limit to see more.[/dim]")

        conn.close()

    except sqlite3.Error as e:
        console.print(f"[red]SQL Error:[/red] {e}")
    except Exception as e:
        console.print(f"[red]Error:[/red] {e}")
