"""
SUMP Dashboard Backend — FastAPI server with WebSocket live streaming.

Connects to the ADB-forwarded metric stream from the Android device and
broadcasts events to all connected dashboard clients in real time.
Also serves historical data from the SQLite database.
"""

from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from app.routers import metrics, runs, devices, websocket_stream
from app.services.metric_collector import MetricCollector

collector = MetricCollector()


@asynccontextmanager
async def lifespan(app: FastAPI):
    await collector.start()
    yield
    await collector.stop()


app = FastAPI(
    title="SUMP Dashboard API",
    description="Real-time monitoring and historical analysis for SLM inference profiling.",
    version="1.0.0",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(metrics.router, prefix="/api/metrics", tags=["Metrics"])
app.include_router(runs.router, prefix="/api/runs", tags=["Runs"])
app.include_router(devices.router, prefix="/api/devices", tags=["Devices"])
app.include_router(websocket_stream.router, tags=["WebSocket"])

# Serve React frontend build if it exists
frontend_dist = Path(__file__).parent.parent.parent / "frontend" / "dist"
if frontend_dist.exists():
    app.mount("/", StaticFiles(directory=str(frontend_dist), html=True), name="frontend")


@app.get("/api/health")
async def health():
    return {
        "status": "ok",
        "version": "1.0.0",
        "collector_active": collector.is_active,
        "connected_clients": collector.client_count,
    }
