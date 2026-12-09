"""Optional read-only AMD ADLX telemetry source."""

import math
import os
import sys
from contextlib import contextmanager
from pathlib import Path


class AmdSensor:
    def __init__(self, helper):
        system = helper.GetSystemServices()
        self.monitor = system.GetPerformanceMonitoringServices()
        self.gpu = self.method_name = self.scope = self.source = None
        self.supports_usage = False
        self.temperature_metrics = {}
        self.technical_metrics = {}
        self.technical_identity = {}
        for gpu in system.GetGPUs():
            support = self.monitor.GetSupportedGPUMetrics(gpu)
            if support is None:
                continue
            if support.IsSupportedGPUTotalBoardPower():
                method_name, scope = "GPUTotalBoardPower", "GPU_BOARD"
            elif support.IsSupportedGPUPower():
                method_name, scope = "GPUPower", "GPU"
            else:
                method_name, scope = None, None
            supports_usage = support.IsSupportedGPUUsage()
            temperatures = {
                key: metric for key, metric in (
                    ("gpuTempC", "GPUTemperature"),
                    ("gpuHotspotC", "GPUHotspotTemperature"),
                ) if getattr(support, "IsSupported" + metric, lambda: False)()
            }
            if not method_name and not supports_usage and not temperatures:
                continue
            self.gpu, self.method_name, self.scope = gpu, method_name, scope
            self.supports_usage = supports_usage
            self.temperature_metrics = temperatures
            self.technical_metrics = {
                key: method for key, method in (
                    ("clockMHz", "GPUClockSpeed"), ("memoryClockMHz", "GPUVRAMClockSpeed"),
                    ("fanRpm", "GPUFanSpeed"), ("vramUsedMB", "GPUVRAM"),
                ) if getattr(support, "IsSupported" + method, lambda: False)()
            }
            self.technical_identity = {"model": gpu.Name(), "vramTotalMB": self.read_metric(gpu, "TotalVRAM")}
            if method_name:
                self.source = f"AMD ADLX {method_name} ({gpu.Name()}, {gpu.UniqueId()})"
            break

    def read(self, *, include_temperatures=False, technical=None):
        try:
            metrics = self.monitor.GetCurrentGPUMetrics(self.gpu)
        except RuntimeError:
            return {}
        if metrics is None:
            return {}
        values = {}
        usage = self.read_metric(metrics, "GPUUsage") if self.supports_usage else None
        if usage is not None and 0 <= usage <= 100:
            values["gpuPct"] = usage
        watts = self.read_metric(metrics, self.method_name) if self.method_name else None
        if watts is not None and 0 <= watts <= 1_000_000:
            values["power"] = {"watts": watts, "source": self.source, "scope": self.scope}
        if include_temperatures:
            for key, method in self.temperature_metrics.items():
                temperature = self.read_metric(metrics, method)
                if temperature is not None:
                    values[key] = temperature
        if technical is not None:
            technical.update(self.technical_identity)
            for key, method in self.technical_metrics.items():
                value = self.read_metric(metrics, method)
                if value is not None and value >= 0:
                    technical[key] = value
        return values

    @staticmethod
    def read_metric(metrics, name):
        try:
            value = getattr(metrics, name)()
        except (AttributeError, RuntimeError):
            return None
        return value if value is not None and math.isfinite(value) else None

    def release(self):
        self.gpu = None
        self.monitor = None


@contextmanager
def amd_sensor():
    local = os.environ.get("LOCALAPPDATA")
    if local:
        addon = Path(local) / "Ingesoft2Monitor" / "adlx-python"
        if (addon / "adlx").is_dir() and str(addon) not in sys.path:
            sys.path.append(str(addon))
    try:
        from adlx import ADLX
    except (ImportError, OSError):
        yield None
        return

    helper = ADLX.ADLXHelper()
    try:
        initialized = helper.Initialize() == ADLX.ADLX_RESULT.ADLX_OK
    except (OSError, RuntimeError):
        initialized = False
    if not initialized:
        yield None
        return

    sensor = None
    try:
        try:
            sensor = AmdSensor(helper)
        except (AttributeError, RuntimeError):
            sensor = None
        yield sensor if sensor and sensor.gpu is not None else None
    finally:
        if sensor is not None:
            sensor.release()
        helper.Terminate()
