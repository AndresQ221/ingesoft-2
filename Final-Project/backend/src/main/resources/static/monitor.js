const chart = document.querySelector("#chart");
const limit = document.querySelector("#limit");
const status = document.querySelector("#status");
const cpu = document.querySelector("#cpu");
const ram = document.querySelector("#ram");
const gpu = document.querySelector("#gpu");
const formatTime = new Intl.DateTimeFormat(undefined, { timeStyle: "medium" });
let requestNumber = 0;

function addSvg(tag, attributes, label) {
  const element = document.createElementNS("http://www.w3.org/2000/svg", tag);
  for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
  if (label !== undefined) element.textContent = label;
  chart.append(element);
}

function draw(samples) {
  chart.replaceChildren();
  const bounds = { left: 64, right: 732, top: 20, bottom: 280 };
  const y = value => bounds.bottom - value * (bounds.bottom - bounds.top) / 100;
  for (const percent of [0, 25, 50, 75, 100]) {
    addSvg("line", { x1: bounds.left, x2: bounds.right, y1: y(percent), y2: y(percent), stroke: "#dde6e3" });
    addSvg("text", { x: 52, y: y(percent) + 5, "text-anchor": "end" }, percent + "%");
  }
  if (!samples.length) return;

  const times = samples.map(sample => Date.parse(sample.capturedAt));
  const start = times[0];
  const end = times.at(-1);
  const x = time => end === start ? bounds.left
    : bounds.left + (time - start) / (end - start) * (bounds.right - bounds.left);
  addSvg("text", { x: bounds.left, y: 306 }, formatTime.format(start));
  if (end !== start) {
    addSvg("text", { x: bounds.right, y: 306, "text-anchor": "end" }, formatTime.format(end));
  }
  for (const [key, color] of [["cpuPct", "var(--cpu)"], ["ramPct", "var(--ram)"], ["gpuPct", "var(--gpu)"]]) {
    const path = [];
    for (const [i, time] of times.entries()) {
      const value = samples[i][key];
      if (value == null) continue;
      const isolatedBefore = samples[i - 1]?.[key] == null || time - times[i - 1] > 30000;
      const isolatedAfter = samples[i + 1]?.[key] == null || times[i + 1] - time > 30000;
      path.push((isolatedBefore ? "M" : "L") + x(time) + " " + y(value));
      if ((isolatedBefore && isolatedAfter) || i === times.length - 1) {
        addSvg("circle", { cx: x(time), cy: y(value), r: 3.5, fill: color });
      }
    }
    if (path.length) addSvg("path", { d: path.join(" "), stroke: color, fill: "none", "stroke-width": 2.5 });
  }
}

async function refresh() {
  const current = ++requestNumber;
  try {
    const response = await fetch("/api/v1/devices/local-pc/samples?limit=" + limit.value, { cache: "no-store" });
    if (!response.ok) throw new Error("HTTP " + response.status);
    const samples = await response.json();
    if (current !== requestNumber) return;
    draw(samples);
    const latest = samples.at(-1);
    cpu.textContent = latest ? latest.cpuPct.toFixed(1) + "%" : "—";
    ram.textContent = latest ? latest.ramPct.toFixed(1) + "%" : "—";
    gpu.textContent = latest?.gpuPct != null ? latest.gpuPct.toFixed(1) + "%" : "Unavailable";
    const message = latest ? samples.length + " readings · Last sample at " + formatTime.format(Date.parse(latest.capturedAt)) + " (local time)."
      : "No readings yet. Start the local collector to see activity.";
    if (status.textContent !== message) status.textContent = message;
  } catch {
    if (current === requestNumber) status.textContent = "Could not refresh readings. Check that the API is running.";
  }
}

limit.addEventListener("change", refresh);
refresh();
setInterval(refresh, 5000);
