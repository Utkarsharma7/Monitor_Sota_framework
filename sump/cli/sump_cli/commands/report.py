"""
sump report — Generate HTML/PDF/JSON/CSV/Markdown reports from a run.
"""

import json
from pathlib import Path

import click
from rich.console import Console

from sump_cli.utils.db import SumpDB
from sump_cli.utils.reporting import (
    generate_html_report,
    generate_json_export,
    generate_csv_export,
    generate_markdown_summary,
)


@click.command()
@click.option("--run-id", required=True, help="Run ID to generate report for.")
@click.option("--db-path", type=click.Path(exists=True), default="./results/sump.db",
              help="Path to SUMP database.")
@click.option("--format", "-f", "fmt",
              type=click.Choice(["html", "pdf", "json", "csv", "markdown", "all"]),
              default="html", help="Report format.")
@click.option("--output", "-o", type=click.Path(), default=None,
              help="Output file or directory.")
@click.pass_context
def report(ctx, run_id, db_path, fmt, output):
    """Generate HTML/PDF/JSON/CSV report from an existing run."""
    console: Console = ctx.obj["console"]
    db = SumpDB(db_path)

    console.print(f"\n[bold green]SUMP Report Generator[/bold green]")
    console.print(f"  Run ID: {run_id}")
    console.print(f"  Format: {fmt}")
    console.print()

    run_data = db.get_run_data(run_id)
    if not run_data:
        console.print(f"[red]Run {run_id} not found in database.[/red]")
        raise click.Abort()

    output_dir = Path(output) if output else Path("./results")
    output_dir.mkdir(parents=True, exist_ok=True)

    formats_to_gen = ["html", "json", "csv", "markdown"] if fmt == "all" else [fmt]

    for f in formats_to_gen:
        if f == "html":
            out_path = output_dir / f"sump_report_{run_id[:8]}.html"
            generate_html_report(run_data, str(out_path))
            console.print(f"  [green]HTML report:[/green] {out_path}")

        elif f == "pdf":
            html_path = output_dir / f"sump_report_{run_id[:8]}.html"
            pdf_path = output_dir / f"sump_report_{run_id[:8]}.pdf"
            generate_html_report(run_data, str(html_path))
            try:
                _html_to_pdf(str(html_path), str(pdf_path))
                console.print(f"  [green]PDF report:[/green] {pdf_path}")
            except Exception as e:
                console.print(f"  [yellow]PDF generation failed:[/yellow] {e}")
                console.print("  Install weasyprint or use: npx puppeteer")

        elif f == "json":
            out_path = output_dir / f"sump_export_{run_id[:8]}.json"
            generate_json_export(run_data, str(out_path))
            console.print(f"  [green]JSON export:[/green] {out_path}")

        elif f == "csv":
            out_path = output_dir / f"sump_metrics_{run_id[:8]}.csv"
            generate_csv_export(run_data, str(out_path))
            console.print(f"  [green]CSV export:[/green] {out_path}")

        elif f == "markdown":
            out_path = output_dir / f"sump_summary_{run_id[:8]}.md"
            generate_markdown_summary(run_data, str(out_path))
            console.print(f"  [green]Markdown summary:[/green] {out_path}")


def _html_to_pdf(html_path: str, pdf_path: str):
    """Convert HTML to PDF using weasyprint or puppeteer fallback."""
    try:
        from weasyprint import HTML
        HTML(filename=html_path).write_pdf(pdf_path)
    except ImportError:
        import subprocess
        subprocess.run([
            "npx", "puppeteer", "print", html_path, pdf_path
        ], check=True)
