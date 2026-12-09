import argparse
import json
import os
import time
from datetime import datetime, timezone
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from uuid import uuid4

import psutil
from amd_power import amd_sensor
from cpu_snapshot import TechnicalSnapshot
from temperature_snapshot import read_cpu_sensor


def send_sample(url, token, sample):
    request = Request(
        url,
        data=json.dumps([sample]).encode("utf-8"),
        headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
        method="POST",
    )
    for attempt in range(3):
        try:
            with urlopen(request, timeout=5) as response:
                return json.load(response)
        except HTTPError as error:
            if error.code < 500 or attempt == 2:
                raise
        except (URLError, TimeoutError):
            if attempt == 2:
                raise
        time.sleep(2**attempt)


def main():
    parser = argparse.ArgumentParser(description="Send real CPU and RAM readings to the local PC monitor.")
    parser.add_argument("--count", type=int, default=0, help="Number of samples, or 0 to run continuously")
    parser.add_argument("--interval", type=int, default=10, help="Sampling interval in seconds")
    args = parser.parse_args()
    if args.count < 0 or args.interval < 1:
        parser.error("Count must be nonnegative and interval must be at least one second.")

    token = os.environ.get("MONITOR_INGEST_TOKEN")
    if not token:
        parser.error("Set MONITOR_INGEST_TOKEN before starting the collector.")
    port = os.environ.get("MONITOR_PORT", "8080")
    url = f"http://127.0.0.1:{port}/api/v1/devices/local-pc/samples"
    with amd_sensor() as sensor:
        print(f"Power source: {(sensor.source if sensor else None) or 'unavailable'}", flush=True)
        print(f"GPU usage: {'supported' if sensor and sensor.supports_usage else 'unavailable'}", flush=True)
        collect(url, token, args, sensor, parser)


def collect(url, token, args, sensor, parser):
    remaining = args.count
    technical = TechnicalSnapshot()
    while args.count == 0 or remaining > 0:
        psutil.cpu_percent()
        logical_usage = psutil.cpu_percent(interval=args.interval, percpu=True)
        cpu = psutil.cpu_percent()
        memory = psutil.virtual_memory()
        sample = {
            "sampleId": str(uuid4()),
            "cpuPct": cpu,
            "ramPct": memory.percent,
            "capturedAt": datetime.now(timezone.utc).isoformat(),
        }
        gpu_details = {}
        if sensor:
            metrics = sensor.read(include_temperatures=True, technical=gpu_details)
            gpu_details.update(metrics)
            metrics.pop("gpuHotspotC", None)
            sample.update(metrics)
        cpu_sensor = read_cpu_sensor()
        cpu_temperature = cpu_sensor.get("celsius")
        if cpu_temperature is not None:
            sample["cpuTempC"] = cpu_temperature
        power = sample.get("power")
        try:
            result = send_sample(url, token, sample)
        except (URLError, TimeoutError) as error:
            parser.exit(1, f"Failed to send telemetry: {error}\n")
        technical.publish(sample, logical_usage, memory, gpu_details, cpu_sensor.get("details", {}))
        power_text = f"{power['watts']:g} W" if power is not None else "unavailable"
        gpu = sample.get("gpuPct")
        gpu_text = f"{gpu:g}%" if gpu is not None else "unavailable"
        print(f"{sample['capturedAt']}  CPU {cpu}%  RAM {memory.percent}%  GPU {gpu_text}  Power {power_text}  {result}", flush=True)
        remaining -= 1


if __name__ == "__main__":
    main()
