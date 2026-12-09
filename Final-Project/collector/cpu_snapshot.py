"""Publish a single live technical snapshot for the local dashboard."""

import json
import os
from pathlib import Path
import shutil
import tempfile
import time

import psutil
from windows_cpu import core_groups, logical_frequencies


def optional_read(read, *args):
    try:
        return read(*args)
    except (OSError, NotImplementedError, SystemError):
        return None


def rate(current, previous, field, elapsed):
    if current is None or previous is None or elapsed <= 0:
        return None
    delta = getattr(current, field) - getattr(previous, field)
    return delta / elapsed if delta >= 0 else None


class TechnicalSnapshot:
    def __init__(self):
        self.disk = None
        self.network = None
        self.previous_time = time.monotonic()
        self.logical_count = 0
        self.groups = []

    def publish(self, sample, logical_usage, memory, gpu, ryzen):
        local = os.environ.get("LOCALAPPDATA")
        if not local:
            return
        now = time.monotonic()
        elapsed = now - self.previous_time
        disk = optional_read(psutil.disk_io_counters)
        network = optional_read(psutil.net_io_counters)
        system_drive = os.environ.get("SystemDrive", "C:") + "\\"
        capacity = optional_read(shutil.disk_usage, system_drive)
        frequency = optional_read(psutil.cpu_freq)
        if len(logical_usage) != self.logical_count:
            self.logical_count = len(logical_usage)
            self.groups = core_groups(self.logical_count)
        snapshot = {
            "capturedAt": sample["capturedAt"],
            "physicalCores": psutil.cpu_count(logical=False),
            "frequencyMHz": frequency.current if frequency and frequency.current > 0 else None,
            "logicalUsagePct": logical_usage,
            "physicalCoreGroups": self.groups,
            "logicalFrequencyMHz": logical_frequencies(self.logical_count),
            "cpuUsagePct": sample["cpuPct"],
            "cpuTempC": sample.get("cpuTempC"),
            "ryzen": ryzen,
            "memory": {
                "usagePct": memory.percent, "totalBytes": memory.total,
                "availableBytes": memory.available, "usedBytes": memory.total - memory.available,
            },
            "gpu": gpu,
            "storage": {
                "systemVolume": system_drive,
                "totalBytes": capacity.total if capacity else None,
                "freeBytes": capacity.free if capacity else None,
                "usagePct": 100 * capacity.used / capacity.total if capacity and capacity.total else None,
                "readBytesPerSec": rate(disk, self.disk, "read_bytes", elapsed),
                "writeBytesPerSec": rate(disk, self.disk, "write_bytes", elapsed),
            },
            "network": {
                "receivedBytesPerSec": rate(network, self.network, "bytes_recv", elapsed),
                "sentBytesPerSec": rate(network, self.network, "bytes_sent", elapsed),
            },
        }
        self.disk, self.network, self.previous_time = disk, network, now
        directory = Path(local) / "PCResourceMonitor"
        temporary = None
        try:
            directory.mkdir(parents=True, exist_ok=True)
            with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=directory, delete=False) as stream:
                temporary = Path(stream.name)
                json.dump(snapshot, stream, allow_nan=False)
            temporary.replace(directory / "cpu-details.json")
        except (OSError, ValueError):
            # Optional diagnostics must not interrupt normal session telemetry.
            pass
        finally:
            if temporary is not None:
                try:
                    temporary.unlink(missing_ok=True)
                except OSError:
                    pass
