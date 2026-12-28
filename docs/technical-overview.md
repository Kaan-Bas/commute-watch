# CommuteWatch technical overview

[Architecture and contracts](architecture.md) · [API examples](reference.md) · [OpenAPI](openapi.yaml) · [Five-minute walkthrough](demo-guide.md)

## Three different kinds of evidence

| Question | Data | Boundary |
| --- | --- | --- |
| What can I take now? | NS advice and hourly Open-Meteo forecasts | A manual check is temporary and cannot trigger delivery. |
| What did monitoring observe? | Scheduled estimates saved for the signed-in passenger | Multiple checks of one departure count once. The passenger may never have boarded. |
| How has this route performed? | Published Rijden de Treinen stops | Shared archive. Only direct services with a valid stop order count. |

Scenario inputs form a separate test environment. They never fill missing provider responses. The demo profile runs the real assessment and alert code against a temporary commute, reads the generated inbox entries and rolls the transaction back. A separate Compose volume and cookie keep persistent demo accounts separate from regular accounts. The regular stack disables simulator routes.

## Why one application and PostgreSQL?

The Java 21 backend groups controllers, application services and persistence by feature. A single database transaction can record an observation, reconcile its alerts and create a delivery job. Splitting those operations across services would require a new consistency mechanism. JPA handles aggregates such as accounts and commutes. JDBC handles set aggregation, batch inserts and conditional claims where the SQL expresses the invariant directly.

React uses the same origin through Vite or Nginx. Spring Security owns the session and rotates it on login. Writes require a CSRF token. User IDs come from the authenticated principal. Owner checks also apply when accessing a child through a commute, such as a notification through its alert. UUIDs alone do not authorize a request. Session storage in the application limits horizontal scaling and sessions end on restart.

The historical date range defaults to the latest imported month and two preceding calendar months, clipped to available days. The report URL doubles as a TanStack Query key. Direction, dates and station codes matter. Editing personal commutes invalidates personal reports while leaving shared archive queries cached. The planner requests history only after station selection, independently of live advice.

## Following a scheduled check

1. **Claim work.** A conditional PostgreSQL update acquires the scheduler lease. An expiring token allows recovery if the worker exits. The stored cursor rotates through a bounded candidate set. Disabled accounts, commutes and schedules are skipped.
2. **Resolve time.** A weekly schedule is a local time in Europe/Amsterdam. Check adjacent dates for windows crossing midnight. The start is inclusive and end exclusive. A spring gap shifts forward and an autumn overlap chooses the earlier occurrence.
3. **Collect inputs.** Outside database transactions, request trip advice, the disruption feed and forecasts for station coordinates. Reuse matching inputs within the run. One commute's failure cannot abort the rest of the batch.
4. **Select and evaluate.** Choose the earliest departure at or after the target, or latest arrival at or before it, within an hour. Exclude impossible transfers. Preserve cancellations. Apply the commuter's delay threshold, match rail sections and evaluate weather independently. An unavailable source is different from a successful search with no connections.
5. **Commit evidence.** Check the lease token, commute version, eligibility and freshness before writing. A unique commute/run pair prevents duplicate observations. Stale input or an intervening edit can invalidate a result.

The bounded sequential worker limits provider traffic but can miss a short window under load. A manual check claims separate user and commute limits, evaluates from the current departure time and returns up to three connections. It persists only throttle metadata.

## Alerts and delivery

The event key identifies the affected departure, external incident or condition. A partial unique index allows only one open alert per commute and key. Unchanged evidence advances the last observation time. A meaningful change increments the revision. Resolution requires usable evidence from the relevant source. An outage alone cannot close an incident.

The synchronous event listener applies category and channel preferences. A unique alert/revision pair prevents duplicate notification rows. The committed row can serve simultaneously as an inbox item and a pending SMTP job. In-app reads never wait for SMTP.

Workers claim jobs with `FOR UPDATE SKIP LOCKED`, recheck current preferences and send outside the transaction. Three attempts bound failures. A crash between SMTP acceptance and the success update can cause a repeat. Acceptance does not prove delivery to an inbox. Email remains opt-in.

## From monthly file to route report

The launcher discovers monthly Gzip files and skips successful whole-file imports by filename. The Spring runner accepts individual files and optional inclusive timetable dates. Apache Commons CSV streams records into JDBC batches of 1,000. Each file commits as one transaction. Validation failures roll back its stops, while a separate metadata row records the failure.

The stop primary key handles partial imports and retries with `ON CONFLICT DO NOTHING`. A repeat of the same ID cannot correct previously published data. A corrected archive would require explicit reconciliation. One file transaction trades sustained write and rollback costs for an unambiguous recovery boundary.

A directional self-join pairs stops on service ID and timetable date, requiring departure before arrival. PostgreSQL keeps the first valid pair per service and computes overall, daily and weekday groups in SQL. Endpoint matching cannot reconstruct transfers. Coverage counts all stored dates. Days with a matching direct service can be fewer.

For the measured Amsterdam Centraal → Utrecht Centraal sample, an independent stop join returned 12,038 unique service/date pairs. Of these, 1,443 reported cancellation and 10,595 had measured arrivals. There were 6,553 zero-delay or early arrivals and 9,729 within five minutes. These imply 61.85% on time, 11.99% cancelled and 80.82% reliable. Missing values are excluded from the relevant denominator. See [definitions](architecture.md#railway-archive).

## Benchmark method

Local Docker Desktop on Windows, Linux x86-64 containers, 16 logical CPUs and about 15.2 GiB available to Docker. PostgreSQL 17.12 used the seven migrated schema versions. A new named volume received three cached monthly Gzip files sequentially. The importer ran with a 384 MiB Java heap and PostgreSQL JDBC batch rewriting. No live API or SMTP dependency was needed.

| File | Selected | Inserted | Recorded seconds | Selected stops/s |
| --- | ---: | ---: | ---: | ---: |
| September 2026 | 1,863,470 | 1,863,470 | 70.877 | 26,291 |
| October 2026 | 1,951,428 | 1,951,428 | 74.629 | 26,148 |
| November 2026 | 1,909,750 | 1,909,750 | 70.688 | 27,017 |
| November replay | 1,909,750 | 0 | 37.745 | 50,596 |

The initial three files averaged 26,479 stops/s by total rows divided by total elapsed importer time. PostgreSQL timestamps span metadata creation through the final counts update, excluding final commit, download, container build and JVM startup. The entire cached launch took 248.8 s with local build caches. These are individual runs. The stop relation including indexes occupied 1,191 MB per PostgreSQL.

### Reproduce

Use a fresh checkout with cached monthly files as described in the [demo guide](demo-guide.md). Set `CW_DEMO_INSTANCE` to an unused lowercase suffix such as `bench` to select a separate project and volume. Port 5174 must be free. Keep the same suffix through shutdown. For the default project omit the suffix from the command below.

```sh
node scripts/demo.mjs offline
node scripts/benchmark.mjs commutewatch-demo-bench
node scripts/demo.mjs stop
```

The benchmark uses Node.js and Docker to run the application's SQL in read-only transactions against the named project's PostgreSQL container. Run from the repository root. It reads the Java SQL text blocks, so revisit the extractor when changing their structure. Use the explicit [file import command](demo-guide.md#import-another-file) to replay an existing file. The launcher itself skips completed files.

To inspect recorded import times, run this query in the selected database.

```sql
SELECT filename, selected, inserted, selected - inserted AS duplicates,
       extract(epoch FROM completed_at - started_at) AS seconds
FROM commutewatch.archive_imports WHERE status = 'COMPLETE' ORDER BY started_at;
```

### Plan observations

The script runs one warm-up and five measured executions with `EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, FORMAT JSON)`. Times are PostgreSQL execution times in milliseconds, excluding planning and network latency. Each run uses literals, not a long-lived prepared plan. No concurrent load or cold-cache claim is implied.

| Query | Min | Median | Max | Observed access |
| --- | ---: | ---: | ---: | --- |
| Station catalogue | 376.82 | 378.60 | 382.31 | Sequential scan |
| Daily counts and bounds | 247.45 | 248.10 | 257.01 | Sequential scan |
| ASD → UT, 91 days | 251.12 | 255.25 | 267.22 | Bitmap index and heap scans |
| UT → ASD, 91 days | 248.25 | 249.63 | 261.82 | Bitmap index and heap scans |
| ASD → UT, final day | 3.95 | 4.02 | 4.04 | Station/date and service index scans |

The station/date/service index narrowed multi-month joins. A single day also used the service/date index. The catalogue and bounds require all rows and run sequentially within one consistent snapshot. Their combined cost dominates initial loading. Another ordinary index would add write cost without eliminating that work. If the dataset grows, measure an import-maintained summary before adding infrastructure.

## Testing strategy

- Unit tests cover provider mapping, daylight saving transitions, alert thresholds, advice and uncertain evidence.
- WireMock exercises HTTP contracts, timeouts, rate limits and failures without credentials. PostgreSQL Testcontainers run Flyway, real SQL, constraints and concurrency checks.
- [MonitoringIT](../src/test/java/com/commutewatch/notifications/MonitoringIT.java) checks overlapping workers, owner isolation, notification revisions, retry exhaustion, manual limits and simulator rollback. [CommuteWatchApplicationIT](../src/test/java/com/commutewatch/CommuteWatchApplicationIT.java) checks archive rollback, repeated imports, direction and metric denominators.
- Vitest covers component and cache behavior. Playwright exercises desktop and mobile workflows with deterministic API fixtures. Those browser tests do not substitute for checking the running API against real imported records.
