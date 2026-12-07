"""Optional read-only AMD ADLX power source."""

import math
from contextlib import contextmanager


class AmdPowerSensor:
    def __init__(self, helper):
        system = helper.GetSystemServices()
        self.monitor = system.GetPerformanceMonitoringServices()
        self.gpu = self.method_name = self.scope = self.source = None
        for gpu in system.GetGPUs():
            support = self.monitor.GetSupportedGPUMetrics(gpu)
            if support is None:
                continue
            if support.IsSupportedGPUTotalBoardPower():
                method_name, scope = "GPUTotalBoardPower", "GPU_BOARD"
            elif support.IsSupportedGPUPower():
                method_name, scope = "GPUPower", "GPU"
            else:
                continue
            self.gpu, self.method_name, self.scope = gpu, method_name, scope
            self.source = f"AMD ADLX {method_name} ({gpu.Name()}, {gpu.UniqueId()})"
            break

    def read(self):
        if self.gpu is None:
            return None
        try:
            metrics = self.monitor.GetCurrentGPUMetrics(self.gpu)
            watts = getattr(metrics, self.method_name)() if metrics is not None else None
        except RuntimeError:
            return None
        if watts is None or not math.isfinite(watts) or watts < 0:
            return None
        return {"watts": watts, "source": self.source, "scope": self.scope}

    def release(self):
        self.gpu = None
        self.monitor = None


@contextmanager
def amd_sensor():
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
            sensor = AmdPowerSensor(helper)
        except (AttributeError, RuntimeError):
            sensor = None
        yield sensor if sensor and sensor.gpu is not None else None
    finally:
        if sensor is not None:
            sensor.release()
        helper.Terminate()
