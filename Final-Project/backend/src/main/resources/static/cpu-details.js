const cpuView = document.querySelector('[data-view="cpu-details"]');
const cpuDetailStatus = document.querySelector("#cpu-detail-status");
const technicalPanels = document.querySelector("#technical-panels");
let cpuRefreshPending = false;

function clearCpuDetails(message) {
  technicalPanels.hidden = true;
  if (cpuDetailStatus.textContent !== message) cpuDetailStatus.textContent = message;
}

function metric(value, unit, digits = 1) {
  return Number.isFinite(value) ? value.toFixed(digits) + unit : "Unavailable";
}

function dataSize(bytes, perSecond = false) {
  if (!Number.isFinite(bytes)) return "Unavailable";
  const units = ["B", "KiB", "MiB", "GiB", "TiB"];
  const index = bytes > 0 ? Math.min(Math.floor(Math.log(Math.max(bytes, 1)) / Math.log(1024)), units.length - 1) : 0;
  return metric(bytes / 1024 ** index, " " + units[index] + (perSecond ? "/s" : ""), index ? 1 : 0);
}

function renderTechnicalPanel(id, readings) {
  const values = readings.map(([name, value]) => {
    const row = document.createElement("div");
    const term = document.createElement("dt");
    const detail = document.createElement("dd");
    term.textContent = name;
    detail.textContent = value;
    row.append(term, detail);
    return row;
  });
  document.getElementById(id).replaceChildren(...values);
}

function renderTechnicalDetails({ memory, gpu, storage, network }) {
  technicalPanels.hidden = false;
  renderTechnicalPanel("technical-ram", [
    ["Usage", metric(memory?.usagePct, "%")],
    ["In use", dataSize(memory?.usedBytes)],
    ["Available", dataSize(memory?.availableBytes)],
    ["Total", dataSize(memory?.totalBytes)],
  ]);
  const powerScope = gpu?.power?.scope === "GPU_BOARD" ? "Board power" : "GPU power";
  renderTechnicalPanel("technical-gpu", [
    ["Model", gpu?.model ?? "Unavailable"],
    ["Usage", metric(gpu?.gpuPct, "%")],
    ["Temperature", metric(gpu?.gpuTempC, " °C")],
    ["Hotspot", metric(gpu?.gpuHotspotC, " °C")],
    [powerScope, metric(gpu?.power?.watts, " W")],
    ["Core clock", metric(gpu?.clockMHz, " MHz", 0)],
    ["Memory clock", metric(gpu?.memoryClockMHz, " MHz", 0)],
    ["VRAM in use", metric(gpu?.vramUsedMB, " MB", 0)],
    ["VRAM total", metric(gpu?.vramTotalMB, " MB", 0)],
    ["Fan speed", metric(gpu?.fanRpm, " RPM", 0)],
  ]);
  renderTechnicalPanel("technical-storage", [
    ["System volume", storage?.systemVolume ?? "Unavailable"],
    ["Volume usage", metric(storage?.usagePct, "%")],
    ["Volume capacity", dataSize(storage?.totalBytes)],
    ["Volume free", dataSize(storage?.freeBytes)],
    ["Total disk reads", dataSize(storage?.readBytesPerSec, true)],
    ["Total disk writes", dataSize(storage?.writeBytesPerSec, true)],
  ]);
  renderTechnicalPanel("technical-network", [
    ["Received across interfaces", dataSize(network?.receivedBytesPerSec, true)],
    ["Sent across interfaces", dataSize(network?.sentBytesPerSec, true)],
  ]);
}

async function refreshCpuDetails() {
  if (cpuView.hidden || cpuRefreshPending) return;
  cpuRefreshPending = true;
  try {
    const response = await fetch("/api/v1/hardware/telemetry", { cache: "no-store" });
    if (response.status === 204) {
      clearCpuDetails("Waiting for a fresh reading. Check that the local collector is running.");
      return;
    }
    if (!response.ok) throw new Error("CPU details unavailable");
    const details = await response.json();
    document.querySelector("#technical-cpu-usage").textContent = metric(details.cpuUsagePct, "%");
    document.querySelector("#technical-cpu-temperature").textContent = metric(details.cpuTempC, " °C");
    document.querySelector("#technical-cpu-power").textContent = metric(details.ryzen?.packagePowerW, " W");
    document.querySelector("#physical-cores").textContent = details.physicalCores ?? "Unavailable";
    document.querySelector("#logical-count").textContent = details.logicalUsagePct.length;
    document.querySelector("#cpu-frequency").textContent = details.frequencyMHz == null
      ? "Unavailable" : Math.round(details.frequencyMHz) + " MHz";
    renderTechnicalDetails(details);
    const updated = "Last reading at " + formatTime.format(new Date(details.capturedAt)) + ".";
    if (cpuDetailStatus.textContent !== updated) cpuDetailStatus.textContent = updated;
  } catch {
    clearCpuDetails("Could not load CPU details from the local API.");
  } finally {
    cpuRefreshPending = false;
  }
}

if (!demoMode) {
  window.addEventListener("hashchange", refreshCpuDetails);
  setInterval(refreshCpuDetails, 5000);
  refreshCpuDetails();
}
