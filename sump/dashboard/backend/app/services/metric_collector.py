"""
MetricCollector — Connects to the ADB-forwarded TCP socket from the Android device,
deserializes MetricEvents, and broadcasts them to all connected WebSocket clients.
"""

import asyncio
import json
import struct
from typing import Optional

from fastapi import WebSocket


class MetricCollector:
    """
    Singleton that reads from the device's metric TCP stream (port 7700)
    and fans out events to WebSocket clients.
    """

    instance: Optional["MetricCollector"] = None

    def __init__(self, host: str = "127.0.0.1", port: int = 7700):
        self.host = host
        self.port = port
        self.is_active = False
        self._task: Optional[asyncio.Task] = None
        self._clients: dict[WebSocket, dict] = {}
        self._event_buffer: list[dict] = []
        self._buffer_max = 1000
        MetricCollector.instance = self

    @property
    def client_count(self) -> int:
        return len(self._clients)

    def register_client(self, ws: WebSocket, run_id_filter: Optional[str] = None):
        self._clients[ws] = {
            "categories": [],
            "run_id": run_id_filter,
        }

    def unregister_client(self, ws: WebSocket):
        self._clients.pop(ws, None)

    def set_client_filter(self, ws: WebSocket, categories: list[str]):
        if ws in self._clients:
            self._clients[ws]["categories"] = categories

    async def start(self):
        self.is_active = True
        self._task = asyncio.create_task(self._collect_loop())

    async def stop(self):
        self.is_active = False
        if self._task:
            self._task.cancel()
            try:
                await self._task
            except asyncio.CancelledError:
                pass

    async def _collect_loop(self):
        """Continuously try to connect to the device metric stream."""
        while self.is_active:
            try:
                reader, writer = await asyncio.wait_for(
                    asyncio.open_connection(self.host, self.port),
                    timeout=5,
                )
                await self._read_stream(reader)
                writer.close()
                await writer.wait_closed()
            except (ConnectionRefusedError, asyncio.TimeoutError, OSError):
                await asyncio.sleep(2)
            except asyncio.CancelledError:
                break
            except Exception:
                await asyncio.sleep(2)

    async def _read_stream(self, reader: asyncio.StreamReader):
        """Read length-prefixed JSON events from the TCP stream."""
        while self.is_active:
            header = await reader.readexactly(4)
            length = struct.unpack(">I", header)[0]
            payload = await reader.readexactly(length)
            event = json.loads(payload.decode("utf-8"))

            self._buffer_event(event)
            await self._broadcast(event)

    def _buffer_event(self, event: dict):
        self._event_buffer.append(event)
        if len(self._event_buffer) > self._buffer_max:
            self._event_buffer = self._event_buffer[-self._buffer_max:]

    async def _broadcast(self, event: dict):
        """Send event to all connected WebSocket clients, respecting their filters."""
        dead_clients = []

        for ws, filters in self._clients.items():
            # Apply category filter
            if filters["categories"] and event.get("category") not in filters["categories"]:
                continue

            # Apply run_id filter
            if filters["run_id"] and event.get("run_id") != filters["run_id"]:
                continue

            try:
                await ws.send_json(event)
            except Exception:
                dead_clients.append(ws)

        for ws in dead_clients:
            self._clients.pop(ws, None)

    def get_recent_events(self, count: int = 100) -> list[dict]:
        return self._event_buffer[-count:]
