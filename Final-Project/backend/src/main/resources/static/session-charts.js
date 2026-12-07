const timelineCharts = [
  { title: "Resource usage", fields: [["cpuPct", "CPU", "--cpu"], ["ramPct", "RAM", "--ram"],
    ["gpuPct", "GPU", "--gpu"]], min: 0, max: 100, increment: 25, unit: "%" },
  { title: "Temperature", fields: [["cpuTempC", "CPU", "--cpu"], ["gpuTempC", "GPU", "--gpu"]],
    min: 20, max: 100, increment: 10, unit: " °C" },
  { title: "Power", fields: [["watts", "Sensor power", "--gpu"]],
    min: 0, max: 100, increment: 25, unit: " W" },
];

function formatElapsed(ms, durationMs) {
  const seconds = Math.floor(ms / 1000);
  if (durationMs < 4000 && ms !== 0) return (ms / 1000).toFixed(durationMs < 100 ? 3 : 1) + "s";
  return Math.floor(seconds / 60) + ":" + String(seconds % 60).padStart(2, "0");
}

function renderTimelines(container, timelines) {
  container.replaceChildren();
  container.hidden = false;
  const comparison = timelines.length === 2;
  const duration = Math.max(1, ...timelines.map(timeline => timeline.durationMs));
  const tracks = timelines.map((timeline, i) => {
    const start = Date.parse(timeline.session.startedAt);
    return {
      samples: timeline.samples.map(sample => ({ ...sample, watts: sample.power?.watts })),
      times: timeline.samples.map(sample => Date.parse(sample.capturedAt) - start),
      dash: i ? "7 5" : undefined,
    };
  });

  if (comparison) {
    const key = document.createElement("p");
    key.textContent = `Solid: ${timelines[0].session.label} · Dashed: ${timelines[1].session.label}. Both start at 0:00.`;
    container.append(key);
  }
  for (const spec of timelineCharts) {
    const figure = document.createElement("figure");
    figure.className = "session-chart";
    const caption = document.createElement("figcaption");
    caption.textContent = spec.title;
    figure.append(caption);
    const present = spec.fields.filter(([field]) => tracks.some(track =>
      track.samples.some(sample => Number.isFinite(sample[field]))));
    if (!present.length) {
      const empty = document.createElement("p");
      empty.textContent = "No readings available.";
      figure.append(empty);
    } else {
      const key = document.createElement("div");
      key.className = "timeline-key";
      for (const [, label, color] of present) {
        const item = document.createElement("span");
        item.style.color = `var(${color})`;
        item.textContent = label;
        key.append(item);
      }
      figure.append(key);
      const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
      svg.setAttribute("viewBox", "0 0 760 320");
      svg.setAttribute("role", "img");
      svg.setAttribute("aria-label", spec.title + " by elapsed time");
      figure.append(svg);
      let min = spec.min;
      let max = spec.max;
      for (const track of tracks) {
        for (const sample of track.samples) {
          for (const [field] of present) {
            if (Number.isFinite(sample[field])) {
              min = Math.min(min, sample[field]);
              max = Math.max(max, sample[field]);
            }
          }
        }
      }
      min = Math.floor(min / spec.increment) * spec.increment;
      const step = Math.ceil((max - min) / 4 / spec.increment) * spec.increment;
      const ticks = Array.from({ length: 5 }, (_, i) => min + step * i);
      const labels = duration < 1000 ? [0, duration] : [0, duration / 2, duration];
      drawTracks(svg, tracks, present.map(([field, , color]) => [field, `var(${color})`]),
        ticks, spec.unit, 0, duration, labels, time => formatElapsed(time, duration));
    }
    container.append(figure);
  }
}
