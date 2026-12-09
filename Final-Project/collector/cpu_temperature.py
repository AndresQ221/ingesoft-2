"""Read the package temperature from AMD's installed, read-only monitoring SDK."""

import csv
import ctypes
import math
import os
import re
from pathlib import Path
import subprocess
import tempfile
import time
import winreg


class CpuTemperatureSensor:
    SDK_KEY = r"SOFTWARE\AMD\RyzenMasterMonitoringSDK"
    LOGGER = Path("RyzenMasterMonitoringSampleApp/bin-prebuilt/AMDRyzenMasterMonitoringSampleApp.exe")
    COLUMN = "Current Temperature (Celsius)"

    def __init__(self):
        self.exe = self.sdk_logger()
        self.process = self.directory = self.path = self.column = None
        self.offset = 0
        self.sample = None
        self.details = {}
        self.core_columns = {}
        self.ppt_column = None
        self.sample_time = self.next_start = 0.0

    def sdk_logger(self):
        try:
            with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, self.SDK_KEY, 0,
                                winreg.KEY_READ | winreg.KEY_WOW64_64KEY) as key:
                directory, _ = winreg.QueryValueEx(key, "InstallationPath")
        except OSError:
            return None
        path = Path(directory) / self.LOGGER
        return path if path.is_file() else None

    @property
    def status(self):
        if self.exe is None:
            return "AMD monitoring SDK not found"
        if not ctypes.windll.shell32.IsUserAnAdmin():
            return "Run the overlay as administrator for CPU temperature"
        return None

    def __enter__(self):
        if self.status is None:
            self.start()
        return self

    def __exit__(self, *_):
        self.stop()

    def start(self):
        self.stop()
        self.next_start = time.monotonic() + 10
        # AMD's logger writes relative to its working directory.
        self.directory = tempfile.TemporaryDirectory(prefix="pc-monitor-ryzen-", dir=os.environ.get("LOCALAPPDATA"))
        try:
            self.process = subprocess.Popen(
                [str(self.exe), "-L", "5", "1"], cwd=self.directory.name,
                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                creationflags=subprocess.CREATE_NO_WINDOW,
            )
        except OSError:
            self.stop()

    def stop(self):
        if self.process is not None and self.process.poll() is None:
            self.process.terminate()
            self.process.wait(timeout=3)
        if self.directory is not None:
            self.directory.cleanup()
        self.process = self.directory = self.path = self.column = None
        self.offset = 0

    def read(self):
        now = time.monotonic()
        if self.process is None or self.process.poll() is not None:
            if now >= self.next_start and self.status is None:
                self.start()
        if self.directory is not None:
            try:
                self.read_new_rows()
            except (OSError, ValueError, csv.Error):
                pass
        return self.sample if now - self.sample_time <= 4 else None

    def read_new_rows(self):
        if self.path is None:
            self.path = next(Path(self.directory.name).glob("RMSDK_Parameter_log_*.csv"), None)
        if self.path is None:
            return
        with self.path.open("rb") as stream:
            stream.seek(self.offset)
            chunk = stream.read()
        end = chunk.rfind(b"\n")
        if end < 0:
            return
        self.offset += end + 1
        for line in chunk[:end + 1].decode("utf-8-sig", errors="replace").splitlines():
            row = [value.strip() for value in next(csv.reader([line]))]
            if self.COLUMN in row:
                self.column = row.index(self.COLUMN)
                self.core_columns = {
                    int(match[1]): index for index, name in enumerate(row)
                    if (match := re.fullmatch(r"Core (\d+) CurrentTemperature \(C\)", name))
                }
                self.ppt_column = row.index("PPT Current Value (W)") if "PPT Current Value (W)" in row else None
            elif self.column is not None and len(row) > self.column:
                value = float(row[self.column])
                if math.isfinite(value) and 0 < value < 150:
                    self.sample = value
                    self.sample_time = time.monotonic()
                    temperatures = {
                        core: reading for core, index in self.core_columns.items()
                        if (reading := self.read_number(row, index)) is not None and 0 < reading < 150
                    }
                    watts = self.read_number(row, self.ppt_column)
                    self.details = {
                        "coreTemperaturesC": temperatures,
                        "packagePowerW": watts if watts is not None and watts >= 0 else None,
                    }

    @staticmethod
    def read_number(row, index):
        if index is None or index >= len(row):
            return None
        try:
            value = float(row[index])
        except ValueError:
            return None
        return value if math.isfinite(value) else None
