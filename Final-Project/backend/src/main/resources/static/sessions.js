const sessionUrl = apiDevice + "/sessions";
const startForm = document.querySelector("#start-session");
const labelInput = document.querySelector("#session-label");
const startButton = startForm.querySelector("button");
const endButton = document.querySelector("#end-session");
const activePanel = document.querySelector("#active-session");
const activeSummary = document.querySelector("#active-summary");
const sessionStatus = document.querySelector("#session-status");
const compareForm = document.querySelector("#compare-sessions");
const compareButton = compareForm.querySelector("button");
const baselineSelect = document.querySelector("#baseline");
const candidateSelect = document.querySelector("#candidate");
const comparisonStatus = document.querySelector("#comparison-status");
const comparisonResult = document.querySelector("#comparison-result");
const comparisonCharts = document.querySelector("#comparison-charts");
const detailForm = document.querySelector("#session-detail-form");
const detailSelect = document.querySelector("#detail-session");
const detailButton = detailForm.querySelector("button");
const detailStatus = document.querySelector("#detail-status");
const detailCharts = document.querySelector("#detail-charts");
let activeId;
let closedCount = 0;
let detailRequest = 0;

async function sessionRequest(path = "", options) {
  const response = await fetch(sessionUrl + path, { cache: "no-store", ...options });
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    throw new Error(problem.detail || "The session request failed (HTTP " + response.status + ").");
  }
  return response.json();
}

async function loadSessions() {
  const sessions = await sessionRequest();
  const previousDetail = detailSelect.value;
  detailSelect.replaceChildren();
  if (!sessions.length) detailSelect.add(new Option("No sessions available", ""));
  for (const session of sessions) {
    const time = new Date(session.startedAt).toLocaleString();
    detailSelect.add(new Option(session.label + " · " + time + (session.endedAt ? "" : " · Active"), session.id));
  }
  detailSelect.disabled = detailButton.disabled = !sessions.length;
  if (sessions.some(session => session.id === previousDetail)) detailSelect.value = previousDetail;
  detailCharts.hidden = true;
  detailStatus.textContent = sessions.length ? "Choose a session to view its timeline." : "No sessions available.";
  detailRequest++;
  const active = sessions.find(session => !session.endedAt);
  const closed = sessions.filter(session => session.endedAt);
  activeId = active?.id;
  startForm.hidden = Boolean(active);
  startButton.disabled = Boolean(active);
  activePanel.hidden = !active;
  if (active) {
    activeSummary.textContent = active.label + " · Started at " + formatTime.format(Date.parse(active.startedAt));
  }

  closedCount = closed.length;
  for (const [select, fallback] of [[baselineSelect, 1], [candidateSelect, 0]]) {
    const previous = select.value;
    select.replaceChildren();
    if (!closedCount) select.add(new Option("No closed sessions", ""));
    for (const session of closed) {
      const time = new Date(session.startedAt).toLocaleString();
      select.add(new Option(session.label + " · " + time, session.id));
    }
    select.disabled = !closedCount;
    select.value = closed.find(session => session.id === previous)?.id || closed[fallback]?.id || closed[0]?.id || "";
  }
  if (closedCount >= 2 && baselineSelect.value === candidateSelect.value) {
    candidateSelect.value = closed.find(session => session.id !== baselineSelect.value).id;
  }
  compareButton.disabled = closedCount < 2;
  if (comparisonResult.hidden) {
    comparisonStatus.textContent = closedCount < 2 ? "Close two sessions to compare them." : "Choose two different sessions.";
  }
}

function timelineFor(id) {
  return sessionRequest("/" + encodeURIComponent(id) + "/timeline");
}

detailSelect.addEventListener("change", () => {
  detailRequest++;
  detailCharts.hidden = true;
  detailStatus.textContent = "Select Show timeline to view this session.";
});

detailForm.addEventListener("submit", async event => {
  event.preventDefault();
  const current = ++detailRequest;
  detailCharts.hidden = true;
  detailStatus.textContent = "Loading timeline…";
  try {
    const timeline = await timelineFor(detailSelect.value);
    if (current !== detailRequest) return;
    renderTimelines(detailCharts, [timeline]);
    detailStatus.textContent = timeline.session.label + " · " + timeline.samples.length +
      " readings · Elapsed time from session start" + (timeline.session.endedAt ? "." : " (active session snapshot).");
  } catch (error) {
    if (current === detailRequest) detailStatus.textContent = error.message;
  }
});

startForm.addEventListener("submit", async event => {
  event.preventDefault();
  startButton.disabled = true;
  try {
    const session = await sessionRequest("", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ label: labelInput.value }),
    });
    labelInput.value = "";
    sessionStatus.textContent = "Started “" + session.label + "”. Keep the collector running while you record.";
    await loadSessions();
    endButton.focus();
  } catch (error) {
    await loadSessions().catch(() => {});
    sessionStatus.textContent = error.message;
  } finally {
    startButton.disabled = Boolean(activeId);
  }
});

endButton.addEventListener("click", async () => {
  if (!activeId) return;
  endButton.disabled = true;
  try {
    const session = await sessionRequest("/" + activeId + "/close", { method: "PATCH" });
    sessionStatus.textContent = "Closed “" + session.label + "”.";
    await loadSessions();
    labelInput.focus();
  } catch (error) {
    sessionStatus.textContent = error.message;
  } finally {
    endButton.disabled = false;
  }
});

const percentage = value => value == null ? "—" : value.toFixed(1) + "%";
const deltaFormat = new Intl.NumberFormat(undefined, { signDisplay: "exceptZero", maximumFractionDigits: 1 });
const delta = value => value == null ? "—" : deltaFormat.format(value) + " pp";

function duration(session) {
  const seconds = Math.round((Date.parse(session.endedAt) - Date.parse(session.startedAt)) / 1000);
  return Math.floor(seconds / 60) + "m " + seconds % 60 + "s";
}

const energyFormat = new Intl.NumberFormat(undefined, { maximumFractionDigits: 3 });
const signedEnergyFormat = new Intl.NumberFormat(undefined, { maximumFractionDigits: 3, signDisplay: "exceptZero" });
const coverageFormat = new Intl.NumberFormat(undefined, { style: "percent", maximumFractionDigits: 1 });
const scopeLabels = { GPU: "GPU", GPU_BOARD: "GPU board", WHOLE_PC: "Whole PC" };

function energyCell(result) {
  return result.wattHours == null ? "Unavailable" : energyFormat.format(result.wattHours) + " Wh";
}

function energySource(result) {
  if (result.scope) return scopeLabels[result.scope] + " · " + result.source;
  return result.unavailableReason === "MIXED_SOURCES" ? "Multiple measurement sources" : "No valid power intervals";
}

function showComparison({ baseline, candidate, difference, energy }) {
  document.querySelector("#baseline-title").textContent = baseline.session.label;
  document.querySelector("#candidate-title").textContent = candidate.session.label;
  const rows = [
    ["Duration", duration(baseline.session), duration(candidate.session), "—"],
    ["Readings", baseline.sampleCount, candidate.sampleCount, "—"],
  ];
  for (const [label, key] of [["Average CPU", "avgCpu"], ["Peak CPU", "peakCpu"],
    ["Average RAM", "avgRam"], ["Peak RAM", "peakRam"]]) {
    rows.push([label, percentage(baseline.metrics[key]), percentage(candidate.metrics[key]), delta(difference?.[key])]);
  }
  for (const [label, key] of [["Average GPU", "avgGpu"], ["Peak GPU", "peakGpu"]]) {
    rows.push([label, ...[baseline, candidate].map(session =>
      session.metrics[key] == null ? "Unavailable" : percentage(session.metrics[key])),
    difference?.[key] == null ? "Unavailable" : delta(difference[key])]);
  }
  rows.push(["GPU readings", baseline.gpuSampleCount, candidate.gpuSampleCount, "—"]);
  for (const [label, key] of [["Average CPU temperature", "avgCpuTemp"], ["Peak CPU temperature", "peakCpuTemp"],
    ["Average GPU temperature", "avgGpuTemp"], ["Peak GPU temperature", "peakGpuTemp"]]) {
    const values = [baseline, candidate].map(session => session.metrics[key] == null
      ? "Unavailable" : energyFormat.format(session.metrics[key]) + " °C");
    const change = difference?.[key];
    rows.push([label, ...values, change == null ? "Unavailable" : deltaFormat.format(change) + " °C"]);
  }
  rows.push(["CPU temperature readings", baseline.cpuTempSampleCount, candidate.cpuTempSampleCount, "—"],
    ["GPU temperature readings", baseline.gpuTempSampleCount, candidate.gpuTempSampleCount, "—"]);
  rows.push(
    [demoMode ? "Synthetic energy" : "Measured energy", energyCell(energy.baseline), energyCell(energy.candidate),
      energy.differenceWh == null ? "Unavailable" : signedEnergyFormat.format(energy.differenceWh) + " Wh"],
    ["Power source and scope", energySource(energy.baseline), energySource(energy.candidate), "—"],
    ["Energy coverage", coverageFormat.format(energy.baseline.coverage), coverageFormat.format(energy.candidate.coverage), "—"],
  );
  const body = document.querySelector("#comparison-rows");
  body.replaceChildren();
  for (const [label, ...cells] of rows) {
    const row = body.insertRow();
    const heading = document.createElement("th");
    heading.scope = "row";
    heading.textContent = label;
    row.append(heading);
    for (const value of cells) row.insertCell().textContent = value;
  }
  comparisonResult.hidden = false;
  comparisonStatus.textContent = difference
    ? "Differences show candidate minus baseline. Usage differences are in percentage points (pp). Energy in Wh covers only valid intervals."
    : "At least one session has no readings. Record a session with the collector running to get a difference.";
}

compareForm.addEventListener("submit", async event => {
  event.preventDefault();
  comparisonResult.hidden = true;
  comparisonCharts.hidden = true;
  if (baselineSelect.value === candidateSelect.value) {
    comparisonStatus.textContent = "Choose two different sessions.";
    return;
  }
  compareButton.disabled = true;
  baselineSelect.disabled = true;
  candidateSelect.disabled = true;
  try {
    const baselineId = baselineSelect.value;
    const candidateId = candidateSelect.value;
    const params = new URLSearchParams({ baselineId, candidateId });
    const [comparison, baseline, candidate] = await Promise.all([
      sessionRequest("/comparison?" + params), timelineFor(baselineId), timelineFor(candidateId),
    ]);
    showComparison(comparison);
    renderTimelines(comparisonCharts, [baseline, candidate]);
  } catch (error) {
    comparisonStatus.textContent = error.message;
  } finally {
    baselineSelect.disabled = false;
    candidateSelect.disabled = false;
    compareButton.disabled = closedCount < 2;
  }
});

loadSessions().then(() => {
  if (demoMode && closedCount >= 2) compareForm.requestSubmit();
}).catch(error => {
  (demoMode ? comparisonStatus : sessionStatus).textContent = error.message;
});
