const workspaceLinks = [...document.querySelectorAll("[data-workspace]")];
const workspaceViews = document.querySelectorAll("[data-view]");
const workspaceHeading = document.querySelector("#workspace-title");
const workspaceSubtitle = document.querySelector("#dashboard-subtitle");
document.querySelector("#cpu-details-link").hidden = demoMode;
const workspaceDescriptions = {
  overview: demoMode ? "Explore synthetic usage, temperatures, and power." : "Monitor usage, temperatures, and power on this PC.",
  sessions: demoMode ? "Explore the timelines of the two sample sessions." : "Record an activity and inspect its telemetry over time.",
  comparison: "Compare recorded sessions from the same elapsed time.",
  hardware: "Inspect the components and specifications of this PC.",
  "cpu-details": "Inspect live CPU, memory, graphics, storage, and network metrics.",
};

function openWorkspace() {
  const target = document.getElementById(location.hash.slice(1));
  const targetView = target?.closest("[data-view]")?.dataset.view;
  const selected = workspaceLinks.find(link => !link.hidden && link.dataset.workspace === targetView)
    ?? workspaceLinks[0];
  for (const link of workspaceLinks) link.removeAttribute("aria-current");
  selected.setAttribute("aria-current", "page");
  for (const view of workspaceViews) view.hidden = view.dataset.view !== selected.dataset.workspace;
  workspaceHeading.textContent = selected.textContent;
  workspaceSubtitle.textContent = workspaceDescriptions[selected.dataset.workspace];
  if (target?.closest("[data-view]")?.hidden === false && target !== document.getElementById(selected.hash.slice(1))) {
    target.scrollIntoView();
  } else if (location.hash !== "#main-content") {
    window.scrollTo(0, 0);
  }
}

window.addEventListener("hashchange", openWorkspace);
openWorkspace();
