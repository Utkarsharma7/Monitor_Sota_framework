"""
ADB utility functions for device discovery, config push, and metric streaming.
"""

import json
import socket
import struct
import subprocess
from typing import Iterator


def _run_adb(args: list[str], serial: str | None = None) -> str:
    cmd = ["adb"]
    if serial:
        cmd += ["-s", serial]
    cmd += args
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=10)
    if result.returncode != 0:
        raise RuntimeError(f"ADB command failed: {' '.join(cmd)}\n{result.stderr.strip()}")
    return result.stdout.strip()


def list_devices() -> list[dict]:
    """List all connected ADB devices."""
    output = _run_adb(["devices", "-l"])
    devices = []
    for line in output.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2 and parts[1] == "device":
            serial = parts[0]
            props = {}
            for part in parts[2:]:
                if ":" in part:
                    k, v = part.split(":", 1)
                    props[k] = v
            devices.append({
                "serial": serial,
                "model": props.get("model", "unknown"),
                "device": props.get("device", "unknown"),
                "transport_id": props.get("transport_id", ""),
            })
    return devices


def get_connected_device() -> dict:
    """Get the first connected device with full details."""
    devices = list_devices()
    if not devices:
        raise RuntimeError("No ADB devices connected")
    serial = devices[0]["serial"]
    return get_device_details(serial)


def get_device_details(serial: str) -> dict:
    """Get detailed info about a device."""
    def prop(name: str) -> str:
        try:
            return _run_adb(["shell", "getprop", name], serial)
        except Exception:
            return ""

    api_level = prop("ro.build.version.sdk")
    model = prop("ro.product.model")
    manufacturer = prop("ro.product.manufacturer")
    soc = prop("ro.hardware.chipname") or prop("ro.board.platform")
    gpu = ""

    try:
        gpu_info = _run_adb(["shell", "dumpsys", "SurfaceFlinger"], serial)
        for line in gpu_info.splitlines():
            if "GLES" in line:
                gpu = line.strip()
                break
    except Exception:
        pass

    try:
        meminfo = _run_adb(["shell", "cat", "/proc/meminfo"], serial)
        for line in meminfo.splitlines():
            if line.startswith("MemTotal:"):
                ram_kb = int(line.split()[1])
                ram_mb = ram_kb // 1024
                break
        else:
            ram_mb = 0
    except Exception:
        ram_mb = 0

    vulkan_version = None
    try:
        vulkan_out = _run_adb(["shell", "cmd", "gpu", "vkjson"], serial)
        if "apiVersion" in vulkan_out:
            vulkan_version = "1.1+"
    except Exception:
        pass

    return {
        "serial": serial,
        "model": model,
        "manufacturer": manufacturer,
        "soc": soc,
        "gpu": gpu,
        "api_level": int(api_level) if api_level.isdigit() else 0,
        "ram_mb": ram_mb,
        "vulkan_version": vulkan_version,
        "adb_root": _check_adb_root(serial),
    }


def _check_adb_root(serial: str) -> bool:
    try:
        output = _run_adb(["shell", "id"], serial)
        return "uid=0" in output
    except Exception:
        return False


def push_config(serial: str, config: dict):
    """Push run configuration to the device."""
    import tempfile
    with tempfile.NamedTemporaryFile(mode="w", suffix=".json", delete=False) as f:
        json.dump(config, f)
        f.flush()
        _run_adb(["push", f.name, "/data/local/tmp/sump_config.json"], serial)


def start_benchmark(serial: str, config: dict):
    """Start the SUMP benchmark on device via am instrument or broadcast."""
    backend = config.get("backend", "both")
    _run_adb([
        "shell", "am", "broadcast",
        "-a", "com.sump.app.START_BENCHMARK",
        "--es", "config_path", "/data/local/tmp/sump_config.json",
        "--es", "backend", backend,
    ], serial)


def stream_metrics(serial: str, port: int = 7700) -> Iterator[dict]:
    """Connect to the ADB-forwarded metric stream and yield events."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    sock.settimeout(30)

    try:
        sock.connect(("127.0.0.1", port))

        while True:
            header = _recv_exact(sock, 4)
            if not header:
                break
            length = struct.unpack(">I", header)[0]
            payload = _recv_exact(sock, length)
            if not payload:
                break
            event = json.loads(payload.decode("utf-8"))
            yield event

    except socket.timeout:
        pass
    finally:
        sock.close()


def _recv_exact(sock: socket.socket, n: int) -> bytes | None:
    data = b""
    while len(data) < n:
        chunk = sock.recv(n - len(data))
        if not chunk:
            return None
        data += chunk
    return data
