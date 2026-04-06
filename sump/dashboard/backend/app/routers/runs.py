"""
REST endpoints for managing benchmark runs.
"""

from typing import Optional

import aiosqlite
from fastapi import APIRouter, Query

router = APIRouter()

DB_PATH = "./results/sump.db"


@router.get("/")
async def list_runs(
    limit: int = Query(default=20, le=100),
    backend: Optional[str] = None,
    model: Optional[str] = None,
) -> list[dict]:
    """List recent benchmark runs."""
    query = "SELECT * FROM runs WHERE 1=1"
    params: list = []

    if backend:
        query += " AND backend = ?"
        params.append(backend)
    if model:
        query += " AND model_name LIKE ?"
        params.append(f"%{model}%")

    query += " ORDER BY start_ts DESC LIMIT ?"
    params.append(limit)

    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        cursor = await db.execute(query, params)
        rows = await cursor.fetchall()
        return [dict(r) for r in rows]


@router.get("/{run_id}")
async def get_run(run_id: str) -> dict:
    """Get detailed information about a specific run."""
    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row

        cursor = await db.execute("SELECT * FROM runs WHERE run_id = ?", (run_id,))
        run = await cursor.fetchone()
        if not run:
            return {"error": "Run not found"}

        run_data = dict(run)

        # Event count
        cursor = await db.execute(
            "SELECT COUNT(*) as cnt FROM metric_events WHERE run_id = ?", (run_id,)
        )
        row = await cursor.fetchone()
        run_data["metric_event_count"] = row["cnt"] if row else 0

        # Per-op count
        cursor = await db.execute(
            "SELECT COUNT(*) as cnt FROM per_op_events WHERE run_id = ?", (run_id,)
        )
        row = await cursor.fetchone()
        run_data["per_op_event_count"] = row["cnt"] if row else 0

        return run_data


@router.get("/{run_id}/summary")
async def get_run_summary(run_id: str) -> dict:
    """Get headline metrics summary for a run."""
    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row

        summary = {}
        backends_cursor = await db.execute(
            "SELECT DISTINCT backend_tag FROM metric_events WHERE run_id = ?", (run_id,)
        )
        backends = [r["backend_tag"] for r in await backends_cursor.fetchall()]

        for backend in backends:
            cursor = await db.execute(
                """SELECT key, AVG(value) as mean, MIN(value) as min_v, MAX(value) as max_v
                   FROM metric_events WHERE run_id = ? AND backend_tag = ?
                   GROUP BY key""",
                (run_id, backend),
            )
            rows = await cursor.fetchall()
            summary[backend] = {r["key"]: {"mean": r["mean"], "min": r["min_v"], "max": r["max_v"]} for r in rows}

        return {"run_id": run_id, "backends": backends, "summary": summary}


@router.delete("/{run_id}")
async def delete_run(run_id: str) -> dict:
    """Delete a run and all associated data."""
    async with aiosqlite.connect(DB_PATH) as db:
        await db.execute("DELETE FROM metric_events WHERE run_id = ?", (run_id,))
        await db.execute("DELETE FROM per_op_events WHERE run_id = ?", (run_id,))
        await db.execute("DELETE FROM eval_results WHERE run_id = ?", (run_id,))
        await db.execute("DELETE FROM runs WHERE run_id = ?", (run_id,))
        await db.commit()
    return {"status": "deleted", "run_id": run_id}
