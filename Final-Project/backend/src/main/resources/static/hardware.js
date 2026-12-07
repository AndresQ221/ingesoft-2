const hardwareGrid = document.querySelector("#hardware-parts");
const hardwareStatus = document.querySelector("#hardware-status");
const hardwareRefresh = document.querySelector("#hardware-refresh");

function hardwareElement(tag, value, className) {
  const element = document.createElement(tag);
  if (value) element.textContent = value;
  if (className) element.className = className;
  return element;
}

function hardwareCard(part) {
  const card = hardwareElement("article", "", "hardware-card");
  card.append(hardwareElement("span", part.category, "hardware-category"),
    hardwareElement("h3", part.name?.trim() || "Model unavailable"));
  if (part.summary?.trim()) card.append(hardwareElement("p", part.summary));

  const details = hardwareElement("details");
  details.append(hardwareElement("summary", "Technical specifications"));
  const fields = Object.entries(part.details).filter(([, value]) => value != null && String(value).trim());
  if (fields.length) {
    const list = hardwareElement("dl");
    for (const [name, value] of fields) list.append(hardwareElement("dt", name), hardwareElement("dd", value));
    details.append(list);
  } else {
    details.append(hardwareElement("p", "Windows did not report further specifications."));
  }
  card.append(details);
  return card;
}

async function loadHardware() {
  hardwareRefresh.disabled = true;
  hardwareStatus.textContent = "Reading components from Windows…";
  try {
    const response = await fetch("/api/v1/hardware", { cache: "no-store" });
    if (!response.ok) {
      hardwareStatus.textContent = response.status === 501
        ? "The component inventory requires Windows."
        : "Hardware information is unavailable. Try refreshing the components.";
      return;
    }
    const parts = await response.json();
    hardwareGrid.replaceChildren(...parts.map(hardwareCard));
    hardwareStatus.textContent = parts.length ? "" : "Windows did not return any component information.";
  } catch {
    hardwareStatus.textContent = "Could not read the component inventory. Check that the local monitor is running.";
  } finally {
    hardwareRefresh.disabled = false;
  }
}

if (!demoMode) {
  hardwareRefresh.addEventListener("click", loadHardware);
  loadHardware();
}
