# CommuteWatch in five minutes

## Prepare once

Use Node.js 22 or 24, Docker with Linux containers and Compose 2.24.4 or newer. From the repository root run

```sh
node scripts/demo.mjs
```

Allow several minutes for the initial build and import. The launcher checks API readiness, discovers the three latest monthly files, saves validated Gzip downloads in `.artifacts` and skips completed whole-file imports. A partial import is expanded without replacing existing stops. Older records stay available.

Open [localhost:5174](http://localhost:5174) and register a demo account. The separate database volume persists accounts and imports. A clean checkout generates database credentials in the ignored `.artifacts/demo.env` unless a root `.env` already exists. Keep the original credentials with the volume. Reuse the same checkout or select a unique `CW_DEMO_INSTANCE` suffix for another isolated volume. Only one demo can bind port 5174 at once.

For repeat runs use `node scripts/demo.mjs offline`. This selects the three newest local files without contacting the archive publisher. Docker still needs its image and dependency caches. Use `node scripts/demo.mjs stop` to stop the instance without deleting data. The simulator also works with no archive. A cache with fewer than three months produces a warning and nonzero launcher exit.

## Walkthrough

1. **First minute · Coverage.** Open [Historical routes](http://localhost:5174/analytics?mode=archive). Point out the service dates and imported stop count. Swap Amsterdam Centraal and Utrecht Centraal. Explain why the two directions have different service counts. Narrow the date range and inspect a weekday bar.
2. **Second minute · Delay.** In [Scenario lab](http://localhost:5174/simulator), run a significant delay. Follow the selected connection through the recommendation, alert and inbox entry. These are simulated inputs evaluated by the same rules as scheduled checks.
3. **Third minute · Recovery.** Run the outage and compare unknown information with normal travel. Run **Disruption resolved** to see detection and recovery together. Open Notifications to confirm the temporary rows have disappeared. Scheduled checks, email and expiry are disabled in this environment.
4. **Fourth minute · Passenger workflow.** With `NS_API_KEY` configured before launch, select two stations in Travel planner, compare historical metrics with current options and save a recurring commute. Run **Check commute now**. The manual snapshot cannot send a notification or change personal statistics. Without a subscription, compare the empty personal analytics page with the populated public archive.
5. **Final minute · Evidence.** Open [the benchmark](technical-overview.md#benchmark-method). Compare a single day with three months and explain why reimporting overlapping files preserves the previous stop IDs. Sign out and revisit a protected route.

## Import another file

Download an individual month from the [Rijden de Treinen train archive](https://www.rijdendetreinen.nl/open-data/treinarchief). For offline demo setup, save the latest three monthly files under `.artifacts/` with their original `services-YYYY-MM.csv.gz` names. Run `node scripts/demo.mjs offline`. If the archive index is unreachable, the launcher uses the latest three cached files and prints a warning.

For the regular installation, save a monthly Gzip file or extracted UTF-8 CSV under the ignored `archives/` directory. Keep the header unchanged. Replace `FILENAME` below with the actual filename and run from the project root with the configured `.env`.

```sh
docker compose --profile app up -d --build --wait postgres backend
docker compose --profile app run --rm --no-deps -v "./archives:/data:ro" backend --server.address=127.0.0.1 --server.port=0 --archive.file=/data/FILENAME --spring.datasource.hikari.data-source-properties.reWriteBatchedInserts=true
```

Repeat for each desired file. To restrict an import, append `--archive.from=YYYY-MM-DD --archive.to=YYYY-MM-DD` with inclusive timetable dates. For the default isolated demo, replace `docker compose` with `docker compose -p commutewatch-demo -f compose.yaml -f compose.demo.yaml`. Add `--env-file .artifacts/demo.env` before `--profile` if the launcher generated that file. For a named instance use `-p commutewatch-demo-SUFFIX` with the original suffix.

The command reports records read, selected, inserted and skipped as duplicates. Reload the analytics page after the import. Invalid input rolls back the file. Check [archive definitions](architecture.md#railway-archive) for the calculation rules and data limitations.

Railway archive data © [Rijden de Treinen](https://www.rijdendetreinen.nl/open-data/treinarchief), [Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/). CommuteWatch filters and aggregates the original stop records. Screenshot accounts use example addresses.
