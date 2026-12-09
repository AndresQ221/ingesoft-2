"""Windows processor topology and frequency counters for the local monitor."""

import ctypes
from ctypes import wintypes
import json
import os
from pathlib import Path
import subprocess


class ProcessorInformation(ctypes.Structure):
    _fields_ = [
        ("mask", ctypes.c_size_t),
        ("relationship", wintypes.DWORD),
        ("details", ctypes.c_uint64 * 2),
    ]


def core_groups(logical_count):
    if os.name != "nt" or not 0 < logical_count <= ctypes.sizeof(ctypes.c_size_t) * 8:
        return []
    query = ctypes.WinDLL("kernel32", use_last_error=True).GetLogicalProcessorInformation
    query.argtypes = [ctypes.POINTER(ProcessorInformation), ctypes.POINTER(wintypes.DWORD)]
    size = wintypes.DWORD()
    query(None, ctypes.byref(size))
    if not size.value:
        return []
    entries = (ProcessorInformation * (size.value // ctypes.sizeof(ProcessorInformation)))()
    if not query(entries, ctypes.byref(size)):
        return []
    groups = [
        [index for index in range(logical_count) if entry.mask & (1 << index)]
        for entry in entries if entry.relationship == 0
    ]
    if sorted(index for group in groups for index in group) != list(range(logical_count)):
        return []
    return sorted(groups, key=lambda group: group[0])


def logical_frequencies(logical_count):
    if os.name != "nt":
        return []
    powershell = Path(os.environ.get("SystemRoot", "C:/Windows")) / (
        "System32/WindowsPowerShell/v1.0/powershell.exe"
    )
    command = (
        "Get-CimInstance Win32_PerfFormattedData_Counters_ProcessorInformation | "
        "Where-Object Name -Match '^0,[0-9]+$' | "
        "Select-Object Name,ActualFrequency | ConvertTo-Json -Compress"
    )
    try:
        result = subprocess.run(
            [powershell, "-NoProfile", "-NonInteractive", "-Command", command],
            creationflags=subprocess.CREATE_NO_WINDOW,
            capture_output=True, text=True, timeout=4, check=True,
        )
        rows = json.loads(result.stdout)
        if isinstance(rows, dict):
            rows = [rows]
        by_index = {int(row["Name"].split(",")[1]): row["ActualFrequency"] for row in rows}
        if set(by_index) != set(range(logical_count)):
            return []
        return [by_index[index] or None for index in range(logical_count)]
    except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError):
        return []
