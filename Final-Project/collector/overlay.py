"""Read-only desktop overlay for Windows borderless games."""

import argparse
import ctypes
import json
import queue
import sys
import threading
import time
import tkinter as tk
from ctypes import wintypes

import psutil
from amd_power import amd_sensor
from cpu_temperature import CpuTemperatureSensor
from temperature_snapshot import publish_temperature


def readings(sensor, cpu_sensor):
    return {
        "cpuPct": psutil.cpu_percent(),
        "ramPct": psutil.virtual_memory().percent,
        "cpuTempC": cpu_sensor.read(),
        **(sensor.read(include_temperatures=True) if sensor else {}),
    }


def format_value(value, unit):
    return "N/A" if value is None else f"{value:.0f}{unit}"


class Overlay:
    HOTKEY_MESSAGE = 0x0312
    TOGGLE = 1
    EXIT = 2

    def __init__(self, sensor, cpu_sensor, corner):
        self.sensor = sensor
        self.cpu_sensor = cpu_sensor
        self.root = tk.Tk(className="PCMonitorOverlay")
        self.root.title("PC Monitor Overlay")
        self.root.withdraw()
        self.root.overrideredirect(True)
        self.root.attributes("-alpha", 0.91)
        self.root.configure(background="#122125", padx=13, pady=9)
        self.window = ctypes.WinDLL("user32", use_last_error=True)
        self.hidden = False
        self.corner = corner
        self.labels = []

        for row, label in enumerate(("CPU", "RAM", "GPU", "CPU TEMP", "GPU TEMP", "GPU HOTSPOT", "GPU POWER")):
            tk.Label(self.root, text=label, font=("Segoe UI", 9), bg="#122125", fg="#a8c8c6",
                     anchor="w").grid(row=row, column=0, sticky="w", padx=(0, 14))
            value = tk.Label(self.root, text="N/A", width=7, font=("Consolas", 11, "bold"),
                             bg="#122125", fg="#f4fbfa", anchor="e")
            value.grid(row=row, column=1, sticky="e")
            self.labels.append(value)
        tk.Label(self.root, text="Ctrl+Alt+F9 hide/show · Ctrl+Alt+F10 exit",
                 font=("Segoe UI", 8), bg="#122125", fg="#a8c8c6").grid(
                     row=len(self.labels), columnspan=2, pady=(6, 0))

    def show(self):
        self.root.update_idletasks()
        window = self.window
        window.GetAncestor.argtypes = [wintypes.HWND, wintypes.UINT]
        window.GetAncestor.restype = wintypes.HWND
        handle = window.GetAncestor(self.root.winfo_id(), 2)
        if not handle:
            raise OSError("Could not find the overlay window.")
        window.GetWindowLongW.argtypes = [wintypes.HWND, ctypes.c_int]
        window.SetWindowLongW.argtypes = [wintypes.HWND, ctypes.c_int, wintypes.LONG]
        style = window.GetWindowLongW(handle, -20)
        # Tool window, click-through, no activation, layered for transparency.
        window.SetWindowLongW(handle, -20, (style | 0x080800A0) & ~0x00040000)
        work_area = wintypes.RECT()
        if not window.SystemParametersInfoW(0x0030, 0, ctypes.byref(work_area), 0):
            raise ctypes.WinError(ctypes.get_last_error())
        width, height = self.root.winfo_reqwidth(), self.root.winfo_reqheight()
        x = work_area.left + 16 if self.corner.endswith("left") else work_area.right - width - 16
        y = work_area.top + 16 if self.corner.startswith("top") else work_area.bottom - height - 16
        window.SetWindowPos.argtypes = [wintypes.HWND, wintypes.HWND, ctypes.c_int, ctypes.c_int,
                                      ctypes.c_int, ctypes.c_int, wintypes.UINT]
        # HWND_TOPMOST; show without stealing focus.
        if not window.SetWindowPos(handle, ctypes.c_void_p(-1), x, y, width, height, 0x0050):
            raise ctypes.WinError(ctypes.get_last_error())
        self.handle = handle

    def update_metrics(self):
        sample = readings(self.sensor, self.cpu_sensor)
        publish_temperature(sample.get("cpuTempC"), self.cpu_sensor.details)
        power = sample.get("power")
        values = [
            (sample.get("cpuPct"), "%"), (sample.get("ramPct"), "%"), (sample.get("gpuPct"), "%"),
            (sample.get("cpuTempC"), " °C"), (sample.get("gpuTempC"), " °C"), (sample.get("gpuHotspotC"), " °C"),
            (power["watts"] if power else None, " W"),
        ]
        for label, (value, unit) in zip(self.labels, values):
            label.config(text=format_value(value, unit))
        self.root.after(1000, self.update_metrics)

    def toggle_visibility(self):
        self.hidden = not self.hidden
        self.window.ShowWindow(ctypes.c_void_p(self.handle), 0 if self.hidden else 4)

    def listen_for_hotkeys(self):
        # A dedicated Windows message queue keeps Tk from consuming WM_HOTKEY.
        kernel = ctypes.WinDLL("kernel32")
        self.hotkey_thread_id = kernel.GetCurrentThreadId()
        message = wintypes.MSG()
        self.window.PeekMessageW(ctypes.byref(message), None, 0, 0, 0)
        registered = []
        try:
            for hotkey, key in ((self.TOGGLE, 0x78), (self.EXIT, 0x79)):
                if not self.window.RegisterHotKey(None, hotkey, 0x4003, key):
                    shortcut = "F9" if hotkey == self.TOGGLE else "F10"
                    error = ctypes.WinError(
                        ctypes.get_last_error(),
                        f"Could not register Ctrl+Alt+{shortcut}. Close the other overlay or free that shortcut.",
                    )
                    self.hotkey_ready.put(error)
                    return
                registered.append(hotkey)
            self.hotkey_ready.put(None)
            while self.window.GetMessageW(ctypes.byref(message), None, 0, 0) > 0:
                if message.message == self.HOTKEY_MESSAGE:
                    self.hotkey_actions.put(message.wParam)
        finally:
            for hotkey in registered:
                self.window.UnregisterHotKey(None, hotkey)

    def poll_hotkeys(self):
        while not self.hotkey_actions.empty():
            action = self.hotkey_actions.get_nowait()
            if action == self.EXIT:
                self.root.quit()
                return
            if action == self.TOGGLE:
                self.toggle_visibility()
        self.root.after(50, self.poll_hotkeys)

    def run(self):
        self.hotkey_ready = queue.SimpleQueue()
        self.hotkey_actions = queue.SimpleQueue()
        listener = threading.Thread(target=self.listen_for_hotkeys, daemon=True)
        listener.start()
        try:
            error = self.hotkey_ready.get(timeout=5)
            if error is not None:
                raise error
            self.root.deiconify()
            self.show()
            psutil.cpu_percent()
            self.root.after(1000, self.update_metrics)
            self.root.after(50, self.poll_hotkeys)
            self.root.mainloop()
        finally:
            if listener.is_alive() and hasattr(self, "hotkey_thread_id"):
                self.window.PostThreadMessageW(self.hotkey_thread_id, 0x0012, 0, 0)  # WM_QUIT
                listener.join(timeout=1)
            self.root.destroy()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--probe", action="store_true", help="Print one local sample without opening a window")
    parser.add_argument("--corner", choices=("top-right", "top-left", "bottom-right", "bottom-left"),
                        default="top-right")
    args = parser.parse_args()
    if sys.platform != "win32":
        parser.error("This overlay requires Windows.")
    with CpuTemperatureSensor() as cpu_sensor, amd_sensor() as sensor:
        if args.probe:
            psutil.cpu_percent()
            deadline = time.monotonic() + (6 if cpu_sensor.status is None else 1)
            sample = readings(sensor, cpu_sensor)
            while sample["cpuTempC"] is None and time.monotonic() < deadline:
                time.sleep(0.25)
                sample = readings(sensor, cpu_sensor)
            print(json.dumps({**sample, "cpuTempStatus": cpu_sensor.status}))
        else:
            Overlay(sensor, cpu_sensor, args.corner).run()


if __name__ == "__main__":
    main()
