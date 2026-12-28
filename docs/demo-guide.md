# CommuteWatch in five minutes

## Start the isolated demo

Use Docker Compose 2.24.4 or newer with Linux containers and Node.js 22 or 24. From the repository root run

```sh
node scripts/demo.mjs
```

Open [localhost:5174](http://localhost:5174) and register a demo account. The first build and import can take several minutes. The launcher starts a separate Compose project and database volume, caches the official monthly download under `.artifacts` and imports one week. Subsequent runs safely skip existing stop IDs. Stop the demo with `node scripts/demo.mjs stop`. The volume is retained.

The launcher uses the existing root `.env` when present. On a clean checkout it generates a random database password in the ignored `.artifacts/demo.env`. Keep that file for the lifetime of the demo volume. No NS subscription is required for archive analytics or simulations. For live checks, supply `NS_API_KEY` through the process environment or the root `.env` and rerun the launcher. Keep secrets out of the web client. If the archive download fails, the scenario lab still works.

## Walkthrough

1. **Explore public history.** Open [Analytics → Historical routes](http://localhost:5174/analytics?mode=archive). Amsterdam Centraal to Utrecht Centraal shows 944 direct services in the imported week. Inspect the daily and weekday charts, swap stations and change the dates. Switch to Personal commutes to see the separate observation history.
2. **Exercise the monitoring engine.** Open [Scenario lab](http://localhost:5174/simulator). Choose a significant delay, cancellation or heavy precipitation and run it. Compare normal travel, a railway disruption and a provider outage. Unavailable data produces an unknown condition. Run **Disruption resolved** to see an incident and its resolution in one run. Repeat or reset. The simulated inbox stays on this page. Open Notifications to confirm isolation.
3. **Check a real journey** when NS access is configured. Search the Travel planner, select stations and save the route as a recurring commute. Edit the schedule and preferences. Choose **Check commute now** in the dashboard or commute details. Review upcoming departures, estimates, disruptions, recommendations and station forecasts. No manual result enters personal analytics or sends a notification. Wait 60 seconds before checking the same commute again.
4. **Inspect account boundaries.** Open Settings, update the profile, sign out and revisit a protected route. Demo and regular accounts are separate. The regular app on port 5173 supports scheduled monitoring. The demo disables automatic checks, SMTP and retention.

## Import another file

Download an individual month from the [Rijden de Treinen train archive](https://www.rijdendetreinen.nl/open-data/treinarchief). The demonstration uses [November 2026](https://opendata.rijdendetreinen.nl/public/services/services-2026-11.csv.gz) and timetable dates 2–8 November. Save the original Gzip file or an extracted UTF-8 CSV under the ignored `archives/` directory. Do not edit the header.

For an existing regular installation with a configured root `.env`, the following commands import the same sample from the repository root. They work with Docker Desktop and a POSIX shell or PowerShell using `curl.exe` where `curl` is an alias.

```sh
docker compose --profile app up -d --build --wait postgres backend
curl -fL --create-dirs -o archives/services-2026-11.csv.gz https://opendata.rijdendetreinen.nl/public/services/services-2026-11.csv.gz
docker compose --profile app run --rm --no-deps -v "./archives:/data:ro" backend --server.address=127.0.0.1 --server.port=0 --archive.file=/data/services-2026-11.csv.gz --archive.from=2026-11-02 --archive.to=2026-11-08
```

For the isolated demo, put the monthly download at `.artifacts/services-2026-11.csv.gz` and rerun the launcher. To import a different file or period there, replace `docker compose` in the import command with `docker compose -p commutewatch-demo -f compose.yaml -f compose.demo.yaml`. Add `--env-file .artifacts/demo.env` before `--profile` if the launcher generated that file.

Adjust the filename and inclusive date bounds as needed. Omit both bounds for a whole file. The command reports records read, selected, inserted and skipped as duplicates. Reload the analytics page after the import. Invalid input rolls back the file. Check [archive definitions](architecture.md#railway-archive) for the calculation rules and data limitations.

Railway archive data © [Rijden de Treinen](https://www.rijdendetreinen.nl/open-data/treinarchief), [Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/). CommuteWatch filters and aggregates the original stop records. Screenshot accounts use example addresses.
