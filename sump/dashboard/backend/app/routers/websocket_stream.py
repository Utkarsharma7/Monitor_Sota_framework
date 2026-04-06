"""
WebSocket endpoint for live metric streaming to the dashboard frontend.
Consumes events from the ADB-forwarded TCP socket and broadcasts to all
connected WebSocket clients.
"""

import asyncio
import json

from fastapi import APIRouter, WebSocket, WebSocketDisconnect

from app.services.metric_collector import MetricCollector

router = APIRouter()

connected_clients: set[WebSocket] = set()


@router.websocket("/ws/live")
async def websocket_live(websocket: WebSocket):
    """Live metric stream — pushes MetricEvents as JSON to dashboard."""
    await websocket.accept()
    connected_clients.add(websocket)

    try:
        collector = MetricCollector.instance
        if collector:
            collector.register_client(websocket)

        while True:
            # Keep connection alive; client may send control messages
            data = await websocket.receive_text()
            msg = json.loads(data)

            if msg.get("type") == "ping":
                await websocket.send_json({"type": "pong"})

            elif msg.get("type") == "subscribe":
                categories = msg.get("categories", [])
                if collector:
                    collector.set_client_filter(websocket, categories)

    except WebSocketDisconnect:
        pass
    finally:
        connected_clients.discard(websocket)
        if MetricCollector.instance:
            MetricCollector.instance.unregister_client(websocket)


@router.websocket("/ws/run/{run_id}")
async def websocket_run(websocket: WebSocket, run_id: str):
    """Stream metrics for a specific run in real time."""
    await websocket.accept()

    try:
        collector = MetricCollector.instance
        if collector:
            collector.register_client(websocket, run_id_filter=run_id)

        while True:
            data = await websocket.receive_text()
            msg = json.loads(data)
            if msg.get("type") == "ping":
                await websocket.send_json({"type": "pong"})

    except WebSocketDisconnect:
        pass
    finally:
        if MetricCollector.instance:
            MetricCollector.instance.unregister_client(websocket)
