"""Share the live Ryzen reading locally without starting a second SDK reader."""

import json
import math
import os
from pathlib import Path
import tempfile
import time


def snapshot_path():
    local = os.environ.get("LOCALAPPDATA")
    return Path(local) / "Ingesoft2Monitor" / "ryzen-temperature.json" if local else None


def publish_temperature(value, details=None):
    path = snapshot_path()
    if path is None or value is None:
        return
    temporary = None
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as stream:
            temporary = Path(stream.name)
            json.dump({"celsius": value, "observedAt": time.time(), "details": details or {}}, stream)
        temporary.replace(path)
        temporary = None
    except OSError:
        pass
    finally:
        if temporary is not None:
            try:
                temporary.unlink(missing_ok=True)
            except OSError:
                pass


def read_cpu_sensor():
    path = snapshot_path()
    if path is None:
        return {}
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        age = time.time() - data["observedAt"]
        value = data["celsius"]
        return data if 0 <= age <= 4 and math.isfinite(value) and 0 < value < 150 else {}
    except (OSError, ValueError, TypeError, KeyError):
        return {}
