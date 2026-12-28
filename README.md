# CommuteWatch

CommuteWatch monitors recurring Dutch rail journeys and helps passengers compare live advice with historical service reliability. Save a route and weekly schedule, choose a delay threshold and check the next connection or let the application monitor the travel window.

[Quick demo](docs/demo-guide.md) · [Technical overview](docs/technical-overview.md) · [API and configuration](docs/reference.md) · [OpenAPI](docs/openapi.yaml) · [Architecture](docs/architecture.md)

[![Dashboard with the next Amsterdam Centraal to Utrecht Centraal commute and the live check action](docs/images/dashboard.png)](docs/images/dashboard.png)

## Start locally

Use Docker with Linux containers and Compose 2.24.4 or newer. Run commands from the repository root.

### Isolated demo

With Node.js 22 or 24, run

```sh
node scripts/demo.mjs
```

Open [localhost:5174](http://localhost:5174) and register. **Historical routes** and **Scenario lab** work without an NS subscription. The launcher caches three monthly archives under `.artifacts` (roughly 100 MiB compressed) and imports missing months. Allow several minutes on first use. With cached archives, `node scripts/demo.mjs offline` skips the publisher entirely. Docker may still need images or build dependencies. Stop with `node scripts/demo.mjs stop`.

Run **Disruption resolved** in Scenario lab to see how a signal failure opens an alert and how the simulated inbox records its resolution.

[![Scenario lab showing a resolved signal failure and the two simulated notifications](docs/images/scenario-lab.png)](docs/images/scenario-lab.png)

### Regular application

1. If there is no `.env`, copy `.env.example` to `.env`. Set a random alphanumeric `POSTGRES_PASSWORD` before first startup. Keep it with the database volume.
2. Set `NS_API_KEY` for station search, saving routes and live advice. See [NS subscriptions](docs/reference.md#ns-configuration). The regular database starts without an archive. [Import files independently](docs/demo-guide.md#import-another-file).
3. Start the stack and check health.

```sh
docker compose --profile app up -d --build --wait
curl --retry 10 --retry-connrefused --retry-delay 2 http://localhost:8080/actuator/health
```

Open [localhost:5173](http://localhost:5173). Sign in, select stations in **Travel planner** and save a recurring commute. Enable categories and delivery channels under **Commute details**. Scheduling runs in the regular stack. SMTP and automatic observation expiry are opt-in. Stop with `docker compose --profile app stop`.

## How it works

```mermaid
flowchart LR
    UI[React + TypeScript] -->|Session cookie and CSRF| API
    subgraph Spring Boot
      API[REST controllers] --> Engine[Monitoring rules]
      Jobs[Spring Scheduling] --> Engine
      Engine --> Alerts[Alert lifecycle]
      Alerts --> Inbox[Inbox and email jobs]
      API --> Reports[Analytics]
      Import[CSV and Gzip importer]
    end
    API --> NS[NS travel information]
    Engine --> NS
    Engine --> Weather[Open-Meteo]
    Engine --> DB[(PostgreSQL)]
    Inbox --> DB
    Inbox -. optional .-> SMTP[SMTP]
    Reports --> DB
    Archive[Rijden de Treinen] --> Import --> DB
```

- **Travel planning** pairs NS timetable changes, platforms and cancellation information with route statistics. Forecasts use station coordinates and the journey hour.
- **Monitoring** selects a connection relative to the preferred departure or arrival. PostgreSQL coordinates workers. Each run shares compatible provider requests and releases database transactions before HTTP calls.
- **Alerts** track new, changed and resolved conditions. A provider outage cannot clear an alert. The notification record also serves as a durable email job.
- **Manual checks** reuse the rules without adding observations or triggering deliveries. The scenario lab exercises real alert and inbox code inside a rolled-back transaction.
- **Analytics** distinguishes archived direct services from personal monitoring estimates. Both use SQL aggregation with explicit sample counts and nullable metrics.

### Historical route performance

The Amsterdam Centraal → Utrecht Centraal report covers 12,038 direct services. The charts show how average delay changed over time and how delays varied by weekday.

[![Historical routes showing service reliability, daily delays and weekday distributions for September through November 2026](docs/images/archive.png)](docs/images/archive.png)

### Data model

```mermaid
erDiagram
    USERS ||--o{ COMMUTES : owns
    COMMUTES ||--o{ OBSERVATIONS : records
    COMMUTES ||--o{ ALERTS : raises
    ALERTS ||--o{ NOTIFICATIONS : generates
    USERS ||--o{ MANUAL_CHECKS : throttles
    COMMUTES o|--o{ MANUAL_CHECKS : scopes
    ARCHIVE_IMPORTS ||--o{ ARCHIVE_STOPS : inserts
```

Schedules, station metadata and preferences live on the commute. A separate lease row coordinates scheduled runs. Public archive records have no user association. [Schema and invariants](docs/technical-overview.md) · [Flyway migrations](src/main/resources/db/migration)

## Measured performance

A local Docker Desktop run with PostgreSQL 17.12 imported **5,724,648 stops** covering 1 September through 30 November 2026. Recorded import time was **216.194 seconds** across three files, or approximately **26,479 stops/s**. Replaying all 1,909,750 November rows inserted zero duplicates.

| SQL workload | Direct services | Median execution |
| --- | ---: | ---: |
| Amsterdam Centraal → Utrecht Centraal, 91 days | 12,038 | 255.25 ms |
| Utrecht Centraal → Amsterdam Centraal, 91 days | 11,951 | 249.63 ms |
| Amsterdam Centraal → Utrecht Centraal, last day | 142 | 4.02 ms |
| Archive station catalogue | — | 378.60 ms |
| Archive coverage by service date | — | 248.10 ms |

Each SQL result is the median of five warm executions after one warm-up. Times exclude browser, network and application overhead. [Method, plans and reproduction](docs/technical-overview.md#benchmark-method)

## Testing

Java 21, the Maven Wrapper, Docker and Node.js 22 or 24 are required. No live credentials are needed. GitHub Actions runs both stacks.

```sh
./mvnw clean verify
node --test scripts/archive-cache.test.mjs
cd frontend
npm ci
npm run format:check
npm run lint
npm test
npm run build
npx playwright install chromium --only-shell
npm run e2e
```

On Windows use `.\mvnw.cmd clean verify`. The reviewed build passed 49 JUnit unit tests, 77 integration tests, 1 archive cache test, 7 Vitest tests and 16 Playwright executions across desktop and mobile. The frontend build includes strict type checking.

## Data sources and limits

- [Rijden de Treinen](https://www.rijdendetreinen.nl/open-data/treinarchief) supplies the train archive under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). CommuteWatch selects columns and dates, matches stops and aggregates direct services. The archive can have gaps and cannot establish individual passenger outcomes or reconstruct transfers.
- [NS](https://apiportal.ns.nl/) supplies live railway information. Personal observations are estimates. Scheduled batches may miss short windows under load.
- [Open-Meteo](https://open-meteo.com/) supplies hourly forecasts. Weather comparisons are descriptive and cannot establish why a train was delayed.
- SMTP acceptance does not guarantee inbox delivery. Retries can duplicate a message after a crash. Email verification, password recovery and public deployment hardening remain outside the current scope.

[Development conventions](AGENTS.md) · [Roadmap](PLAN.md)
