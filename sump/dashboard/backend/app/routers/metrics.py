"""
REST endpoints for querying historical metrics from the SQLite database.
"""

from typing import Optional

import aiosqlite
from fastapi import APIRouter, Query
from pydantic import BaseModel

router = APIRouter()

DB_PATH = "./results/sump.db"


class MetricEventResponse(BaseModel):
    event_id: int
    run_id: str
    timestamp_ns: int
    category: str
    key: str
    value: float
    unit: str
    backend_tag: str
    phase: Optional[str] = None


class MetricStatsResponse(BaseModel):
    key: str
    backend: str
    mean: float
    min: float
    max: float
    count: int
    p50: Optional[float] = None
    p95: Optional[float] = None


@router.get("/events/{run_id}")
async def get_metric_events(
    run_id: str,
    category: Optional[str] = None,
    key: Optional[str] = None,
    backend: Optional[str] = None,
    limit: int = Query(default=1000, le=10000),
    offset: int = 0,
) -> list[dict]:
    """Get metric events for a run with optional filters."""
    query = "SELECT * FROM metric_events WHERE run_id = ?"
    params: list = [run_id]

    if category:
        query += " AND category = ?"
        params.append(category)
    if key:
        query += " AND key = ?"
        params.append(key)
    if backend:
        query += " AND backend_tag = ?"
        params.append(backend)

    query += " ORDER BY timestamp_ns ASC LIMIT ? OFFSET ?"
    params.extend([limit, offset])

    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        cursor = await db.execute(query, params)
        rows = await cursor.fetchall()
        return [dict(r) for r in rows]


@router.get("/stats/{run_id}")
async def get_metric_stats(
    run_id: str,
    backend: Optional[str] = None,
) -> list[MetricStatsResponse]:
    """Get aggregated statistics for all metric keys in a run."""
    query = """
        SELECT key, backend_tag, 
               AVG(value) as mean, MIN(value) as min, MAX(value) as max, COUNT(*) as count
        FROM metric_events WHERE run_id = ?
    """
    params: list = [run_id]

    if backend:
        query += " AND backend_tag = ?"
        params.append(backend)

    query += " GROUP BY key, backend_tag ORDER BY key"

    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        cursor = await db.execute(query, params)
        rows = await cursor.fetchall()
        return [
            MetricStatsResponse(
                key=r["key"],
                backend=r["backend_tag"],
                mean=r["mean"],
                min=r["min"],
                max=r["max"],
                count=r["count"],
            )
            for r in rows
        ]


@router.get("/per-op/{run_id}")
async def get_per_op_summary(
    run_id: str,
    backend: Optional[str] = None,
    limit: int = Query(default=50, le=500),
) -> list[dict]:
    """Get per-operator timing summary for a run."""
    query = """
        SELECT op_name, kernel_name, 
               SUM(duration_us) as total_us, COUNT(*) as call_count, AVG(duration_us) as avg_us
        FROM per_op_events WHERE run_id = ?
    """
    params: list = [run_id]

    if backend:
        query += " AND backend_tag = ?"
        params.append(backend)

    query += " GROUP BY op_name, kernel_name ORDER BY total_us DESC LIMIT ?"
    params.append(limit)

    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        cursor = await db.execute(query, params)
        rows = await cursor.fetchall()
        return [dict(r) for r in rows]


@router.get("/timeline/{run_id}")
async def get_timeline(
    run_id: str,
    keys: str = "ttft_ms,tokens_per_second,peak_rss_mb",
) -> dict:
    """Get time-series data for specified metric keys, suitable for charting."""
    key_list = [k.strip() for k in keys.split(",")]
    result = {}

    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        for key in key_list:
            cursor = await db.execute(
                "SELECT timestamp_ns, value, backend_tag FROM metric_events "
                "WHERE run_id = ? AND key = ? ORDER BY timestamp_ns",
                (run_id, key),
            )
            rows = await cursor.fetchall()
            result[key] = [
                {"ts": r["timestamp_ns"], "value": r["value"], "backend": r["backend_tag"]}
                for r in rows
            ]

    return result
