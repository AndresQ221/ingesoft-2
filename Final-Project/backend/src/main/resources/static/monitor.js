const chart = document.querySelector("#chart");
const demoMode = location.pathname === "/demo" || location.pathname === "/demo/";
const apiDevice = "/api/v1/devices/" + (demoMode ? "demo-pc" : "local-pc");
const temperatureChart = document.querySelector("#temperature-chart");
const temperatureStatus = document.querySelector("#temperature-status");
const cpuTemp = document.querySelector("#cpu-temp");
const gpuTemp = document.querySelector("#gpu-temp");
const limit = document.querySelector("#limit");
const status = document.querySelector("#status");
const cpu = document.querySelector("#cpu");
const ram = document.querySelector("#ram");
const gpu = document.querySelector("#gpu");
const connection = document.querySelector("#connection");
const latestPower = document.querySelector("#latest-power");
const powerLabel = document.querySelector("#power-label");
const formatTime = new Intl.DateTimeFormat(undefined, { timeStyle: "medium" });
let requestNumber = 0;

function showConnection(state, label) {
  connection.dataset.state = state;
  connection.textContent = label;
}

function addSvg(target, tag, attributes, label) {
  const element = document.createElementNS("http://www.w3.org/2000/svg", tag);
  for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
  if (label !== undefined) element.textContent = label;
  target.append(element);
}

function draw(target, samples, series, ticks, unit) {
  const times = samples.map(sample => Date.parse(sample.capturedAt));
  const start = times[0] ?? 0;
  const end = times.at(-1) ?? start;
  const labels = times.length ? [...new Set([start, end])] : [];
  drawTracks(target, [{ samples, times }], series, ticks, unit, start, end, labels, time => formatTime.format(time));
}

function drawTracks(target, tracks, series, ticks, unit, start, end, labels, labelTime) {
  target.replaceChildren();
  const add = (tag, attributes, label) => addSvg(target, tag, attributes, label);
  const bounds = { left: 64, right: 732, top: 20, bottom: 280 };
  const min = ticks[0];
  const range = ticks.at(-1) - min;
  const y = value => bounds.bottom - (value - min) * (bounds.bottom - bounds.top) / range;
  for (const tick of ticks) {
    add("line", { x1: bounds.left, x2: bounds.right, y1: y(tick), y2: y(tick), stroke: "var(--line)" });
    add("text", { x: 52, y: y(tick) + 5, "text-anchor": "end" }, tick + unit);
  }
  const x = time => end === start ? bounds.left
    : bounds.left + (time - start) / (end - start) * (bounds.right - bounds.left);
  for (const time of labels) {
    const anchor = time === start ? "start" : time === end ? "end" : "middle";
    add("text", { x: x(time), y: 306, "text-anchor": anchor }, labelTime(time));
  }
  for (const track of tracks) drawTrack(add, track, series, x, y);
}

function drawTrack(add, { samples, times, dash }, series, x, y) {
  for (const [key, color] of series) {
    const path = [];
    for (const [i, time] of times.entries()) {
      const value = samples[i][key];
      if (value == null) continue;
      const isolatedBefore = !connects(samples[i - 1], samples[i], key) || time - times[i - 1] > 30000;
      const isolatedAfter = !connects(samples[i], samples[i + 1], key) || times[i + 1] - time > 30000;
      path.push((isolatedBefore ? "M" : "L") + x(time) + " " + y(value));
      if ((isolatedBefore && isolatedAfter) || i === times.length - 1) {
        add("circle", { cx: x(time), cy: y(value), r: 3.5, fill: color });
      }
    }
    if (path.length) {
      const attrs = { d: path.join(" "), stroke: color, fill: "none", "stroke-width": 2.5 };
      if (dash) attrs["stroke-dasharray"] = dash;
      add("path", attrs);
    }
  }
}

function connects(first, second, key) {
  if (first?.[key] == null || second?.[key] == null) return false;
  return key !== "watts" || (first.power.source === second.power.source && first.power.scope === second.power.scope);
}

function drawTemperature(samples) {
  const readings = samples.flatMap(sample => [sample.cpuTempC, sample.gpuTempC]).filter(Number.isFinite);
  const min = Math.floor(Math.min(20, ...readings) / 10) * 10;
  const step = Math.ceil((Math.max(100, ...readings) - min) / 40) * 10;
  draw(temperatureChart, samples, [["cpuTempC", "var(--cpu)"], ["gpuTempC", "var(--gpu)"]],
    Array.from({ length: 5 }, (_, index) => min + step * index), " °C");
  const latest = samples.at(-1);
  for (const [label, value] of [[cpuTemp, latest?.cpuTempC], [gpuTemp, latest?.gpuTempC]]) {
    label.textContent = value == null ? "Unavailable" : value.toFixed(1) + " °C";
  }
  const message = readings.length ? "" : "No temperature readings in this range.";
  if (temperatureStatus.textContent !== message) temperatureStatus.textContent = message;
}

async function refresh() {
  const current = ++requestNumber;
  try {
    const response = await fetch(apiDevice + "/samples?limit=" + limit.value, { cache: "no-store" });
    if (!response.ok) throw new Error("HTTP " + response.status);
    const samples = await response.json();
    if (current !== requestNumber) return;
    draw(chart, samples, [["cpuPct", "var(--cpu)"], ["ramPct", "var(--ram)"], ["gpuPct", "var(--gpu)"]],
      [0, 25, 50, 75, 100], "%");
    drawTemperature(samples);
    const latest = samples.at(-1);
    cpu.textContent = latest ? latest.cpuPct.toFixed(1) + "%" : "—";
    ram.textContent = latest ? latest.ramPct.toFixed(1) + "%" : "—";
    gpu.textContent = latest?.gpuPct != null ? latest.gpuPct.toFixed(1) + "%" : "Unavailable";
    const power = latest?.power;
    latestPower.textContent = power ? power.watts.toFixed(1) + " W" : "Unavailable";
    powerLabel.textContent = power?.scope === "WHOLE_PC" ? "PC power" : power ? "GPU power" : "Measured power";
    if (demoMode) showConnection("demo", "Synthetic demo");
    else if (!latest) showConnection("waiting", "Waiting for readings");
    else if (Date.now() - Date.parse(latest.capturedAt) > 30000) showConnection("waiting", "Readings paused");
    else showConnection("live", "Receiving readings");
    const message = latest ? demoMode ? samples.length + " synthetic readings · The gap separates the two sessions."
      : samples.length + " readings · Last sample at " + formatTime.format(Date.parse(latest.capturedAt)) + " (local time)."
      : "No readings yet. Start the local collector to see activity.";
    if (status.textContent !== message) status.textContent = message;
  } catch {
    if (current === requestNumber) {
      showConnection("error", "API unavailable");
      status.textContent = "Could not refresh readings. Check that the API is running.";
      temperatureStatus.textContent = "Could not refresh temperatures.";
    }
  }
}

limit.addEventListener("change", refresh);
if (demoMode) {
  document.title = "Synthetic demo · PC Resource Monitor";
  document.querySelector("#dashboard-subtitle").textContent = "Synthetic CPU, memory, GPU, and temperature history";
  document.querySelector("#demo-notice").hidden = false;
  document.querySelector("#live-link").hidden = false;
  document.querySelector("#demo-link").hidden = true;
  document.querySelector("#hardware-link").hidden = true;
  document.querySelector("#hardware-section").hidden = true;
  document.querySelector("#session-heading").closest("section").hidden = true;
}
refresh();
if (!demoMode) setInterval(refresh, 5000);
