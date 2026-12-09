# PC Resource and Energy Monitor

Course project for Software Engineering II.

**Author:** Andres Sebastian Sanchez Quintero

The application records PC telemetry in PostgreSQL and compares activity sessions in a web dashboard. Energy calculations depend on the availability and scope of a power reading.

## Final submission

| Evaluation item | Evidence |
| --- | --- |
| Final report in English | [Final-Project-Report.pdf](Final-Project-Report.pdf) |
| Running application and synthetic evaluation | [Launch and evaluation instructions](#evaluate-the-synthetic-demo) |
| REST contract and interactive Swagger UI | [API walkthrough](#try-the-api-in-swagger-ui) · [OpenAPI specification](backend/src/main/resources/static/openapi.yaml) |
| Layered design and two patterns | [Report page 2](Final-Project-Report.pdf#page=2) |
| Relational database | [Schema](backend/src/main/resources/schema.sql) · [Synthetic fixture](backend/src/main/resources/data.sql) |
| Backend tests and CI evidence | [Test instructions](#backend-tests-and-continuous-integration) · [Verified CI run](https://github.com/AndresQ221/ingesoft-2/actions/runs/47827266274) |
| Critical evaluation and references | [Report page 6](Final-Project-Report.pdf#page=6) |

`backend/` contains the Spring Boot REST API, dashboard, database scripts, and tests. `collector/` contains the Python telemetry collector and Windows overlay. The earlier proposal and workshop evidence are indexed from the [course repository README](../README.md).

## Evaluate the synthetic demo

1. With an empty local PostgreSQL database, follow the Java and backend setup steps below. Use your own database credentials and collector token.
2. Start Spring Boot and open [the synthetic demo](http://127.0.0.1:8080/demo). The backend seeds two fixed sessions at startup. The demo works without the collector, overlay, or hardware sensors.
3. Review the usage and temperature charts. The first segment is **Reposo** (idle), and the second is **Juego** (gaming). Scroll to **Compare sessions** for the preselected comparison.

Each session lasts four minutes. The expected synthetic GPU energy is **3 Wh** for Reposo and **11 Wh** for Juego, with full coverage and an **8 Wh** difference. The demo view only queries the read-only `demo-pc` device. The real collector continues writing to `local-pc`, and the demo skips hardware inventory.

## Try the API in Swagger UI

Start the backend, then open [Swagger UI](http://127.0.0.1:8080/swagger-ui.html). The [OpenAPI contract](backend/src/main/resources/static/openapi.yaml) is also served by the monitor at `/openapi.yaml`. Swagger's **Try it out** executes requests against the current local instance.

1. Use `GET /api/v1/devices/{deviceId}/samples` with `deviceId = demo-pc` and `limit = 3` to see synthetic telemetry.
2. Use `GET /api/v1/devices/{deviceId}/sessions` with `demo-pc` to list **Reposo** and **Juego**. Try the timeline endpoint with the prefilled Reposo UUID.
3. Execute the comparison with the prefilled demo UUIDs. Expect **3 Wh**, **11 Wh**, and a difference of **8 Wh**. Open [the demo dashboard](http://127.0.0.1:8080/demo) to see the same sessions as charts.

For write exercises, start another backend instance with a disposable PostgreSQL database, a separate local port, and a test-only token. In that instance, use `local-pc` to open a session. In Swagger, select **Authorize**, enter the test token, and send the sample example with a fresh UUID and the current UTC capture time before closing the session. Ingestion alone uses the bearer token. Demo writes are rejected.

## Run the local CPU and RAM monitor

The first increment collects real CPU and RAM readings, stores them through a Spring Boot REST API, and charts recent samples in the browser.

1. Use Java 21 or later, Maven 3.9, Python 3, and PostgreSQL. Create a development database with a user that can create tables. The default URL is `jdbc:postgresql://127.0.0.1:55432/pc_monitor` with user `monitor`. Override the URL and user with `MONITOR_DB_URL` and `MONITOR_DB_USER` as needed.
2. Set `MONITOR_DB_PASSWORD` and a strong `MONITOR_INGEST_TOKEN` in the backend's environment. Use the same token for the collector. Keep both values outside the repository.
3. From the repository root, run `mvn -f Final-Project/backend/pom.xml spring-boot:run`. Spring applies the initial schema and provisions the `local-pc` device.
4. In a second terminal, set `MONITOR_INGEST_TOKEN`, install dependencies with `python -m pip install -r Final-Project/collector/requirements.txt`, and run `python Final-Project/collector/collect.py`. It samples every 10 seconds until stopped. For a short capture, add `--count 6 --interval 2`.
5. Open [the local dashboard](http://127.0.0.1:8080/). If port 8080 is in use, set `MONITOR_PORT` to a free port in both processes.

### Local workspace

To start or restart the backend and collector together on Windows, first build
the backend with `mvn -f Final-Project/backend/pom.xml package`, install the
collector requirements, and start local PostgreSQL. Then run
`powershell -File Final-Project/Start-Monitor.ps1`. The first launch prompts for
the existing local PostgreSQL password, generates the collector token, and
saves both encrypted for your Windows account in `%LOCALAPPDATA%\PCResourceMonitor`.
Use `-Configure` to replace the saved configuration and `-DatabaseUrl` and
`-DatabaseUser` if your local database differs from the defaults. The launcher
opens the app after it verifies that a fresh CPU and RAM sample reached the API.
If the existing `Ingesoft2Monitor` PostgreSQL cluster is stopped, the launcher
starts it for the default connection. For a custom database, start PostgreSQL
before launching the monitor.
For installations that already have a local `Ingesoft2Monitor` configuration,
run the launcher once with `-ImportPreviousSetup` to migrate those credentials
into the encrypted launcher configuration.

The launcher connects to PostgreSQL on this PC and serves the app on
`127.0.0.1`. Real readings stay in the local database. Launcher credentials,
logs, and process IDs are stored outside the repository in Windows Local AppData.
Use the synthetic demo when sharing examples.

With Spring Boot running, open the monitor in a dedicated window on Windows with
`powershell -File Final-Project/Open-Monitor.ps1` from the repository root. Pass
`-Port <port>` if you configured a different port. The launcher uses Edge app mode
when available and opens the default browser otherwise.

- **Overview** shows the latest usage and power readings, connection state, and usage and temperature history.
- **Sessions** lets you start or end a recording and inspect its timeline.
- **Comparison** aligns the two selected sessions at 0:00 and shows their statistics.
- **Components** shows the local hardware inventory and expandable specifications.
- **Technical details** shows CPU usage, package temperature, reported frequency, core and thread counts, and Ryzen socket power (PPT) when available. The view also shows RAM, graphics, storage, and network readings. Only the latest technical snapshot is kept in local AppData. The synthetic demo hides this view.

| Endpoint | Behavior |
| --- | --- |
| `POST /api/v1/devices/local-pc/samples` | Accepts a JSON array of samples with `sampleId`, `capturedAt`, `cpuPct`, and `ramPct`. Requires a bearer token. An identical replay reports a duplicate. A conflicting sample ID rejects the entire batch. |
| `GET /api/v1/devices/local-pc/samples?limit=120` | Returns the latest samples, ordered from oldest to newest. The limit can be set between 1 and 600. |

The API listens only on loopback. The dashboard refreshes every five seconds.

## Inspect PC components

On Windows, **PC components** lists the detected CPU, graphics, memory, drives, motherboard, and operating system. Expand **Technical specifications** on a card for the fields reported by Windows. The loopback API reads them on request and excludes serial numbers. The inventory is not saved to PostgreSQL.

## Windows game overlay

Run `python Final-Project/collector/overlay.py` with the collector's Python environment, then set the game to **borderless windowed** mode on the primary display. The overlay refreshes once per second and starts in the top-right corner. Use `--corner bottom-left`, `bottom-right`, or `top-left` to change the position.

The shortcuts are global on Windows, so you can use them while another window has focus.

- **Ctrl+Alt+F9** hides the overlay. Press it again to show the same window. Metrics continue updating while it is hidden.
- **Ctrl+Alt+F10** exits the overlay. Run the command again to reopen it.

If Windows reports that a shortcut is already registered, close any previous overlay instance or release the shortcut in the other app, then relaunch the overlay.

The overlay reads CPU and RAM usage locally through psutil. With the optional AMD ADLX binding it also displays GPU utilization, temperature, hotspot temperature, and power when supported. For CPU temperature, install the [AMD Ryzen Master Monitoring SDK](https://www.amd.com/en/developer/ryzen-master-monitoring-sdk.html) and start the overlay from a terminal running as administrator. The overlay uses the SDK's installed monitoring utility in the background, reads its package temperature once per second, and removes its temporary log when it exits normally. Keep Afterburner closed when using this source. If the SDK or a fresh reading is unavailable, the overlay shows **N/A**. Run with `--probe` to check the CPU reading and SDK status. The existing collector handles session history independently.

## Record and compare activity sessions

1. Keep the collector running. In **Activity sessions**, enter a name such as `Idle` and select **Start session**. Let it record several samples before selecting **End session**.
2. Repeat for another activity, such as `Gaming`. Only one session can be active at a time.
3. Under **Compare sessions**, choose the baseline and candidate and select **Compare**. The dashboard shows duration, readings, average and peak CPU and RAM, and the candidate-minus-baseline difference in percentage points.

In **Session detail**, select a saved or active session and choose **Show timeline** to view usage, temperatures and sensor power. Comparisons show both timelines on the same scale, with the baseline solid and the candidate dashed. Each starts at elapsed time **0:00**. A shorter session ends at its own duration. Missing readings remain gaps, and power is displayed in watts for the recorded sensor scope.

Samples belong to a session when they were captured on the same device from the start time (inclusive) to the end time (exclusive). A session without readings shows unavailable metrics.

### Temperature history

On a configured Windows installation, run
`powershell -File Final-Project/Start-Temperatures.ps1` and approve the Windows
administrator prompt for the Ryzen overlay. This restarts the collector so it
loads AMD ADLX and keeps CPU temperatures available while the overlay runs,
even when it is hidden with **Ctrl+Alt+F9**.
Use `-OverlayOnly` to start the Ryzen overlay while keeping the existing
server and collector running.

The collector stores available Ryzen and GPU temperatures in PostgreSQL as `cpuTempC` and `gpuTempC`. The dashboard includes a Celsius chart and compares average and peak values, valid reading counts, and differences for both sensors. Older samples and periods without a sensor appear as unavailable and are excluded from temperature averages.

Keep the administrator-launched overlay and the collector running to record Ryzen temperature. The collector uses the latest local SDK reading shared by the overlay and drops it when it becomes stale. GPU temperature is captured directly by the collector. Readings remain in the local database.

Real CPU temperature currently uses the AMD Ryzen Master Monitoring SDK. An Intel CPU would need a separate Windows sensor provider. A candidate is the [LibreHardwareMonitor library](https://github.com/LibreHardwareMonitor/LibreHardwareMonitor#readme), integrated into a local helper that selects the processor's **CPU Package** sensor in Celsius when available. This path is planned and requires validation on an Intel PC. The same `cpuTempC` field and dashboard labels can serve both providers.

### Optional AMD power telemetry

With a compatible AMD driver, the same collector reports GPU utilization as an optional `gpuPct` value. The dashboard plots it alongside CPU and RAM, and session comparisons show the average, peak, and count of valid GPU readings. Missing GPU values remain unavailable and are excluded from averages.

On a PC with a compatible AMD driver, install the optional [AMD ADLX Python binding](https://pypi.org/project/amd-adlx/) with `python -m pip install amd-adlx==1.0.3` in the collector's Python environment, then restart the collector. Its startup message identifies the source it detected. The collector prefers GPU board power when supported and otherwise uses the AMD GPU power metric. Both measure a graphics component. Whole-PC energy requires a compatible meter at the outlet.

Each power sample includes watts, source, and measurement scope. The comparison integrates adjacent readings from the same source and scope, clips them to the session boundaries, and excludes intervals longer than 30 seconds. The result is measured-interval energy in Wh, alongside its percentage of session time covered. Sessions without usable intervals show **Unavailable**, and the energy difference requires matching sources and scope.

| Session endpoint | Behavior |
| --- | --- |
| `GET /api/v1/devices/local-pc/sessions` | Lists saved sessions, most recent first. |
| `GET /api/v1/devices/local-pc/sessions/{id}/timeline` | Returns session metadata, duration, and the ordered samples in its capture window. An open session returns a snapshot. |
| `POST /api/v1/devices/local-pc/sessions` | Opens a session using a JSON body such as `{"label":"Idle"}`. |
| `PATCH /api/v1/devices/local-pc/sessions/{id}/close` | Closes a session. Retrying preserves its original end time. |
| `GET /api/v1/devices/local-pc/sessions/comparison?baselineId=…&candidateId=…` | Summarizes and compares two distinct closed sessions. |

## Backend tests and continuous integration

Run `mvn -f Final-Project/backend/pom.xml test` from the repository root. The energy tests use synthetic values to verify boundary interpolation, gaps and missing readings, unavailable energy, and source compatibility. They require neither a GPU nor a database.

[Backend CI](https://github.com/AndresQ221/ingesoft-2/actions/workflows/ci.yml) runs with Java 21 and a disposable PostgreSQL service on a GitHub-hosted Ubuntu runner for pushes to `main` and pull requests targeting `main`. It can also be started manually. The integration tests start the real Spring Boot API against that database and submit synthetic readings. They check that session start is inclusive and session end is exclusive, validate averages and peaks with partially missing sensor data, and verify that the demo is isolated and read-only.

To run the integration tests locally, set `MONITOR_TEST_DB_URL`, `MONITOR_TEST_DB_USER`, and `MONITOR_TEST_DB_PASSWORD` for an empty, disposable PostgreSQL database and run the same Maven command. Without the test database URL, Maven runs the unit tests only. CI uses test-only credentials and synthetic fixtures.

## Deliveries

| Delivery | Start here | Status |
| --- | --- | --- |
| 01 · General project proposal | [Proposal PDF](entregas/entrega-01/Project-Proposal.pdf) · [Grading checklist](entregas/entrega-01/README.md) | Ready for submission |
