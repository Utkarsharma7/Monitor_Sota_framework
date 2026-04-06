"""
REST endpoints for device information.
"""

import asyncio
from typing import Optional

import aiosqlite
from fastapi import APIRouter

router = APIRouter()

DB_PATH = "./results/sump.db"


@router.get("/")
async def list_devices() -> list[dict]:
    """List all known devices from the database."""
    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        cursor = await db.execute("SELECT * FROM devices ORDER BY model")
        rows = await cursor.fetchall()
        return [dict(r) for r in rows]


@router.get("/connected")
async def get_connected_devices() -> list[dict]:
    """List currently ADB-connected devices."""
    try:
        proc = await asyncio.create_subprocess_exec(
            "adb", "devices", "-l",
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
        stdout, _ = await asyncio.wait_for(proc.communicate(), timeout=5)
        output = stdout.decode()

        devices = []
        for line in output.splitlines()[1:]:
            parts = line.split()
            if len(parts) >= 2 and parts[1] == "device":
                props = {}
                for p in parts[2:]:
                    if ":" in p:
                        k, v = p.split(":", 1)
                        props[k] = v
                devices.append({
                    "serial": parts[0],
                    "model": props.get("model", "unknown"),
                    "device": props.get("device", "unknown"),
                })
        return devices
    except Exception as e:
        return [{"error": str(e)}]


@router.get("/{device_id}")
async def get_device(device_id: str) -> dict:
    """Get details for a specific device."""
    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        cursor = await db.execute("SELECT * FROM devices WHERE device_id = ?", (device_id,))
        row = await cursor.fetchone()
        if not row:
            return {"error": "Device not found"}
        return dict(row)
