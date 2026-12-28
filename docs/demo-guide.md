# CommuteWatch in five minutes

## Start the isolated demo

Use Docker Compose 2.24.4 or newer with Linux containers and Node.js 22 or 24. From the repository root run

```sh
node scripts/demo.mjs
```

Open [localhost:5174](http://localhost:5174) and register a demo account. The first build and import can take several minutes. The launcher starts a separate Compose project and database volume, discovers the three latest published months and caches the monthly Gzip files under `.artifacts`. Subsequent runs skip fully imported files by name. A partial import is expanded to the full month without duplicating stops. Earlier months remain available. Stop the demo with `node scripts/demo.mjs stop`. The volume is retained.

The launcher uses the existing root `.env` when present. On a clean checkout it generates a random database password in the ignored `.artifacts/demo.env`. Keep that file for the lifetime of the demo volume. No NS subscription is required for archive analytics or simulations. For live checks, supply `NS_API_KEY` through the process environment or the root `.env` and rerun the launcher. Keep secrets out of the web client. If the archive download fails, the scenario lab still works.

## Walkthrough

1. **Explore public history.** Open [Analytics → Historical routes](http://localhost:5174/analytics?mode=archive). Check the imported dates, service days and total stops above the station controls. The initial Amsterdam Centraal to Utrecht Centraal report defaults to the most recent three calendar months available. Inspect the daily and weekday charts, swap stations and change the dates. Switch to Personal commutes to see the separate observation history.
2. **Exercise the monitoring engine.** Open [Scenario lab](http://localhost:5174/simulator). Choose a significant delay, cancellation or heavy precipitation and run it. Compare normal travel, a railway disruption and a provider outage. Unavailable data produces an unknown condition. Run **Disruption resolved** to see an incident and its resolution in one run. Repeat or reset. The simulated inbox stays on this page. Open Notifications to confirm isolation.
3. **Check a real journey** when NS access is configured. Search the Travel planner, select two stations, compare the three historical metrics and save the route as a recurring commute. Edit the schedule and preferences. Choose **Check commute now** in the dashboard or commute details. Review upcoming departures, estimates, disruptions, recommendations and station forecasts. Scroll down to compare the historical route charts with your personal monitoring history. No manual result enters personal analytics or sends a notification. Wait 60 seconds before checking the same commute again.
4. **Inspect account boundaries.** Open Settings, update the profile, sign out and revisit a protected route. Demo and regular accounts are separate. The regular app on port 5173 supports scheduled monitoring. The demo disables automatic checks, SMTP and retention.

## Import another file

Download an individual month from the [Rijden de Treinen train archive](https://www.rijdendetreinen.nl/open-data/treinarchief). For offline demo setup, save the latest three monthly files under `.artifacts/` with their original `services-YYYY-MM.csv.gz` names. Rerun the launcher. If the archive index is unreachable, the launcher uses the latest three cached files and prints a warning.

For the regular installation, save a monthly Gzip file or extracted UTF-8 CSV under the ignored `archives/` directory. Keep the header unchanged. Replace `FILENAME` below with the actual filename and run from the project root with the configured `.env`.

```sh
docker compose --profile app up -d --build --wait postgres backend
docker compose --profile app run --rm --no-deps -v "./archives:/data:ro" backend --server.address=127.0.0.1 --server.port=0 --archive.file=/data/FILENAME --spring.datasource.hikari.data-source-properties.reWriteBatchedInserts=true
```

Repeat for each desired file. To restrict an import, append `--archive.from=YYYY-MM-DD --archive.to=YYYY-MM-DD` with inclusive timetable dates. For the isolated demo, replace `docker compose` with `docker compose -p commutewatch-demo -f compose.yaml -f compose.demo.yaml`. Add `--env-file .artifacts/demo.env` before `--profile` if the launcher generated that file.

The command reports records read, selected, inserted and skipped as duplicates. Reload the analytics page after the import. Invalid input rolls back the file. Check [archive definitions](architecture.md#railway-archive) for the calculation rules and data limitations.

Railway archive data © [Rijden de Treinen](https://www.rijdendetreinen.nl/open-data/treinarchief), [Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/). CommuteWatch filters and aggregates the original stop records. Screenshot accounts use example addresses.
