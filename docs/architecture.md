# CommuteWatch architecture

CommuteWatch is a modular monolith with one Spring Boot process, one Maven module and one PostgreSQL database. A single deployment keeps local development and transactions straightforward. Feature boundaries live in Java packages.

## Code organization

- `com.commutewatch.CommuteWatchApplication` is the application entry point and component scan root.
- `com.commutewatch.shared.web` owns cross-cutting HTTP error handling. Spring MVC exceptions retain their status codes and headers. Unexpected failures are logged and return a generic RFC 9457 problem response.
- `com.commutewatch.planning` contains the station and trip controller, request validation, planning service and public response records. Trip legs retain separate departure and arrival information for transfers. The service treats an offset timestamp as an instant and converts it to Europe/Amsterdam for NS.
- `com.commutewatch.planning.ns` owns the station and trip contracts and mapping.
- `com.commutewatch.disruptions` validates identifiers and filters. Its `ns` package owns the disruption client, external payloads and mapping. Public travel and disruption requests are transient. Scheduled checks persist only normalized observations.
- `com.commutewatch.shared.ns` provides the common Spring RestClient transport and timestamp conversion. Both features use `TravelException` to report safe, machine-readable errors to the central advice.

## Accounts and security

`auth` configures Spring Security and handles JSON authentication. `users` owns the account entity, normalized email lookup and profile DTOs. V2 enforces unique lowercase email addresses, roles and account states. The server assigns USER and ACTIVE at registration. Only trusted database administration can grant ADMIN. Both roles have identical ownership restrictions. No endpoint accepts a role, status or password hash as an editable account field.

Passwords use Spring Security's PBKDF2 encoder with HMAC-SHA256, 600,000 iterations and a random 16-byte salt. Registration requires 15–128 characters. Authentication failures use one generic response. The principal name is the immutable user UUID, so changing email preserves ownership. Private requests check account activity even for existing sessions.

Spring stores the security context in an in-memory servlet session. Successful login replaces the anonymous session. Logout invalidates the session and expires the cookie. Idle sessions expire after 30 minutes and restarting the backend ends all sessions. The cookie is HttpOnly, SameSite=Lax and uses cookie-only tracking. Serve over HTTPS with the servlet container aware of the secure request so the cookie is marked Secure. Local loopback development supports HTTP.

Travel and health reads remain public. Other API operations require a signed-in user except registration, login and CSRF token retrieval. Spring CSRF protection covers unsafe requests, including login and logout. The first-party frontend must use the same origin or a same-origin development proxy. No cross-origin credentials are enabled. Obtain a fresh token from `GET /api/v1/auth/csrf` after session changes.

## Personal commutes

V3 stores each commute, weekly schedule and opt-in notification settings in one versioned row. The owner is a foreign key to the account. Every lookup and mutation uses the authenticated UUID, including preferences. Missing and unowned resources both return 404. Optimistic write conflicts return 409. Lists order by creation time and ID and support pagination and active status.

Creation and full replacement validate both station codes in one NS directory request outside the write transaction. Replacement checks ownership before the call and again in the transaction. Station snapshots retain names, codes and available UIC codes and coordinates. One threshold backs both commute and preference writes.

`MonitoringPolicy` evaluates an explicit instant. The seven-bit weekday mask runs Monday through Sunday from the least significant bit. Arrival or departure time anchors a half-open interval with elapsed minutes on either side. The policy checks adjacent local dates to cover midnight. Europe/Amsterdam spring gaps move forward by the gap duration, and repeated autumn times use the earlier offset once. Either disabled switch suppresses monitoring.

## NS contracts

Authenticated checks on 27 December 2026 exercised the [NS gateway](https://apiportal.ns.nl/startersguide) using the local Spring profile and Docker Compose. Both used `NS_API_KEY` from the ignored `.env` file. The [Reisinformatie OpenAPI document](https://gateway.apiportal.ns.nl/reisinformatie-api/api/openapi) identifies the dedicated Stations and Disruptions services as replacements for the deprecated operations. The document requires a subscription key.

| Operation | Verified upstream contract |
| --- | --- |
| Station discovery | `GET /nsapp-stations/v3?countryCodes=nl` with optional `q` returns `payload[]`. Station data comes from `id.code`, `id.uicCode`, `names.long` and `location.lat/lng`. |
| Journey search | `GET /reisinformatie-api/api/v3/trips` with `fromStation`, `toStation`, `dateTime` and `searchForArrival=false` (departure) or `true` (arrival) returns an object containing `trips[]`. |
| Disruption feed | `GET /disruptions/v3` returns full records in a top-level array. The [NS Disruptions API](https://apiportal.ns.nl/api-details#api=disruptions-api&operation=getDisruptions_v3) includes disruption, engineering work and calamity records. |
| Direct detail | `GET /disruptions/v3/{type}/{id}` takes a lowercase type. A valid lookup returned the same record as the feed. A missing ID returned 404. |

### Planning

The Dutch directory returned 397 entries without a name filter. NS returned HTTP 400 for an unknown station without a distinct station error code. After a rejected or empty trip search, the service checks both codes against this directory to distinguish unknown stations, invalid requests and missing travel options. Successful searches need only one request.

Amsterdam–Utrecht, Rotterdam–Den Haag and Eindhoven–Utrecht all returned a single advice object. The parser also accepts the array wrapper specified in the OpenAPI export. NS uses compact offsets such as `+0100`. Delay is the elapsed time between the planned and actual instants, including across daylight saving changes. Live results included changed platforms, a one-minute delay and cancelled legs with a planned platform but no actual track or time. Trip status, leg cancellation and partial cancellation are distinct fields. Timetable-only responses can repeat planned values. When `realtime` is false the client suppresses updated duration, endpoint estimates, delay and actual tracks. Unrecognized statuses do not imply a known cancellation flag. The planner and monitoring engine exclude impossible transfers.

### Disruptions

The list and ID-only detail endpoints use one feed request each. The provider requires both type and ID for its detail operation. Supplying `?type=` with the ID selects that operation directly. An untyped lookup is limited to items in the current feed. Numeric and UUID identifiers are opaque strings.

Filters run locally against the same snapshot. The service uses `isActive` directly because maintenance can span multiple periods. It checks station codes in both the published route and the narrower consequence section. NS's station-specific feed also returned items without the requested station in their published routes. The CommuteWatch filter deliberately matches explicit codes only. A published station match does not establish that every service at that station is affected.

The response preserves NS's phase, impact value, additional travel time, per-period conditions and alternative transport boarding points when supplied. For rail incidents the situation labels provide the description when the top-level description is absent. Expected end uses `expectedDuration.endTime`, then `end` when available. Network-wide calamities can lack times and station information. `retrievedAt` is the UTC response receipt time shared by all items in one fetch.

### Reliability

Only the gateway sets the subscription header. It disables redirects, enforces connection and read timeouts and discards error bodies. A GET can retry once after 200 ms on HTTP 502 or 503 without `Retry-After`. Client errors, malformed responses, network failures and timeouts are never retried by application code. For 429 and server errors, a valid delay or HTTP date pauses further calls across the shared gateway until the indicated time. The API returns the remaining seconds in `Retry-After`. This state is process-local.

## Scheduled monitoring

Spring Scheduling runs `monitoring.MonitoringEngine` with a fixed delay. A conditional PostgreSQL update acquires one renewable three-minute lease and sets the next permitted start. The engine scans active schedules for active users in UUID order, at most 20 times the configured batch size. A persisted cursor rotates work across batches. Each run processes at most one batch of eligible commutes sequentially. Under heavy load a short window can be missed. Size the interval and batch for the number of commuters and provider quotas.

The engine releases the read transaction before HTTP. A run shares trip searches by station pair, target instant and arrival/departure basis, one disruption feed and forecasts by coordinates and hour. The cache lasts one execution and includes failures. Unexpected failures are isolated per commute. A short write transaction checks the lease token, account, commute version and enabled flags. Expired workers and concurrent edits cannot commit outdated results. A unique commute/run pair guards against duplicate writes.

### Selection and rules

- A departure search selects the earliest planned departure at or after the target. An arrival search uses `searchForArrival=true` and selects the latest planned arrival at or before the target. Both require matching endpoints and a gap of at most one hour. A successful search with no matching options can trigger `NO_OPTIONS`. Failed or incomplete advice is unknown.
- The selected connection can be cancelled. Searches skip `CHANGE_NOT_POSSIBLE` transfers. Advice only points to a different returned connection with a future departure, an available service status and no cancellation flags. The largest available endpoint delay in minutes must strictly exceed the commuter's threshold. Partial cancellation counts. Timetable-only responses supply no real-time estimates.
- Feed disruptions and maintenance must overlap travel time and match a published section. An explicit disruption or maintenance flag on the selected NS connection can supply a warning when no feed item matches. Prefer affected stations when provided. Match by station codes and intermediate stop UIC codes. Require two matches unless the section describes a single station. This is a route approximation. It can miss network-wide incidents and cannot establish effects on a particular train. Impact values of four and above are classified as severe by application policy.
- `weather.WeatherClient` requests [Open-Meteo hourly forecasts](https://open-meteo.com/en/docs) from `/v1/forecast` in GMT with Unix timestamps. Estimate travel times first and fall back to planned times. Without a journey, only the scheduled endpoint has a known time. Select the UTC hour ending at or just after that instant. Precipitation, probability and peak gusts cover the preceding hour. Temperature and wind speed are sampled at the hour. Missing coordinates, time, values and provider errors remain explicit. Rain and wind thresholds are inclusive. Warnings describe local forecasts without inferring rail delays.
- A known warning or severe condition remains visible alongside limitations from incomplete sources. Otherwise an incomplete assessment is unknown. Status becomes stale when the observation or any retrieved input reaches the freshness limit, or the commute version changes. Retrieval times indicate receipt by CommuteWatch. They do not measure forecast model age.

### Observations and delivery

V4 stores planned and estimated times, delay, cancellation and a route/departure key in indexed observation rows. JSONB holds typed weather, relevant warnings, recommendations, limitations and source timestamps. No raw provider payloads or confirmed journey outcomes are recorded. Deleting a commute cascades to its history, alerts and notifications. Observation expiry is separately controlled.

`alerts.AlertLifecycle` reconciles open problems in the observation transaction. A partial unique index allows one open alert per commute and event key. Keys identify a planned departure, NS incident, weather category and endpoint, or lack of options. Repeated evidence advances the last observation time. New, changed and resolved alerts publish synchronous events. Only usable evidence from the corresponding source can clear a problem. Open alerts may therefore persist outside the monitoring window. A resolution means the problem is no longer reported for the selected commute.

The `notifications` listener checks category and channel preferences and writes one row per alert revision in the same transaction. The row serves as the optional inbox entry and email job. Inbox reads and mutations are scoped through the authenticated owner's commute. Email-only rows stay out of the inbox.

Every 30 seconds the enabled email worker claims up to ten jobs using `FOR UPDATE SKIP LOCKED` with a three-minute claim timeout. It checks account, commute, preferences and alert revision before sending outside a transaction. Failures retry after one and five minutes, with three total attempts. Expired final claims are recorded as unconfirmed failures. A crash after SMTP acceptance but before recording success can cause another send. Disabled email jobs are never automatically replayed.

## Historical analytics

The analytics service scopes SQL to the authenticated owner and checks ownership before commute-specific requests. PostgreSQL uses the V5 departure index and `DISTINCT ON` to keep the newest snapshot by journey key within the requested set. The UUID breaks timestamp ties. The key is the station pair plus planned departure instant, so two saved commutes covering the same departure count once in the overview. Simultaneous services on that pair can be merged and timetable changes can split a service. Missing journey keys and future departures are excluded. Results cover planned departure dates in Amsterdam, including 23- and 25-hour days.

One grouping query computes totals, daily means, weekday counts and precipitation groups. Java receives only aggregates. Each metric has its own sample count. Trends count zero, positive up to five minutes, and over five minutes separately. Missing measurements remain null. Counts of zero are valid.

| Metric | Definition |
| --- | --- |
| Average and maximum delay | Non-cancelled departures with a known estimate. Use the larger available departure or arrival delay and clamp early running to zero. |
| On time | Zero-delay estimates divided by delay samples. |
| Cancellations | Reported cancellations, including partial ones, divided by departures with a known cancellation flag. |
| Reliability | Non-cancelled estimates at most five minutes late divided by delay samples plus known cancellations. This fixed comparison threshold is independent of notification settings. |
| Disruption frequency | Departures with a disruption or engineering warning divided by departures with that evidence or a reliable rail assessment. Multiple incidents count once per departure. |
| Weather comparison | Mean delay by forecast precipitation at departure, wet above zero mm and dry at zero. Require at least five delay samples in each group. Missing precipitation is excluded. |

The report labels evidence as `ESTIMATES` and provides the latest included observation time. There are no confirmed outcomes. Missing days, unavailable providers, limited monitoring windows and deleted observations can bias the sample. The UI flags fewer than ten delay samples as limited coverage. Neither threshold is a statistical significance test. Weather comparisons are descriptive.

An hourly job is inert unless explicitly enabled. The expiry cutoff uses elapsed days from the injected clock. The oldest eligible observations are selected by indexed timestamp and ID with `FOR UPDATE SKIP LOCKED` and deleted in a single bounded statement. Alerts and notification jobs reference commutes and alerts independently. Retention does not change their lifecycle.

## Railway archive

The source is the [Rijden de Treinen train archive](https://www.rijdendetreinen.nl/open-data/treinarchief) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Each row describes a station stop. The importer keeps a subset of columns and filters by inclusive `Service:Date`. This timetable date can differ from a stop's calendar date around midnight. Timestamps retain their instants. These are archived railway reports, independent of user activity.

V6 introduces separate imports and stops. A command-line Spring runner reads a local UTF-8 CSV or Gzip file through Apache Commons CSV. Scheduling is disabled for this process. The parser validates required headers, record width, IDs, station fields, dates, offsets, arrival delays and cancellation flags. It passes up to 1,000 selected records at a time to JDBC. All batches commit together. Malformed input rolls back the file and marks the import failed. A forcibly terminated process can leave a RUNNING metadata row. The stop ID primary key ignores repeats, including overlapping periods. The first imported version wins. Corrections to existing stop IDs require a separate reconciliation policy.

The demo launcher discovers the three latest monthly files in the publisher's index or uses the local archive cache in offline mode. New downloads are streamed to a partial file and checked for gzip integrity before publication. It skips filenames recorded as complete unfiltered imports with selected rows. It reuses cached files and imports missing months sequentially with JDBC batch rewriting. Older records remain in place.

Authenticated users share archive coverage and aggregates. Coverage uses a single database snapshot for the station catalogue and daily stop counts. The first and last stored service dates bound the date pickers. Any inclusive subrange is selectable, including one day or the entire span. The 366-day limit applies only to personal analytics. The station picker uses the imported catalogue without querying NS. The route query joins origin and destination on `Service:RDT-ID` and service date. It requires a planned departure before the planned arrival and picks the earliest valid pair per service. The route and date indexes support these joins. Train numbers are unnecessary and can change within a service. Transfers, fares and proof that a particular passenger rode are outside this dataset.

- Counts include qualifying cancelled services. A fully cancelled service, cancelled origin departure or cancelled destination arrival counts as a cancellation. A partial cancellation elsewhere alone does not. Cancellation rate uses known cancellation states.
- Mean, peak and on-time rate use known arrival delays for known non-cancelled services. Early arrivals count as zero. On-time means zero minutes. Weekday bins are zero, over zero through five, and over five minutes. Daily points use timetable dates.
- Reliability divides arrivals within five minutes by measured non-cancelled arrivals plus known cancellations. Missing values are excluded from the relevant denominators. A zero denominator yields null. The shared grouping query also powers personal analytics, with distinct source inputs and evidence labels.
- Coverage counts imported service days, stations and stops. A date span can contain gaps. The UI shows days with route matches and flags fewer than ten arrival measurements. No significance or personal travel outcome is inferred. Observation expiry never touches the archive.

## Manual checks and scenario isolation

Manual checks resolve the authenticated owner's saved route and use departure time now. The monitoring engine shares connection selection, weather timing, warning rules and advice with scheduled runs. Up to three upcoming connections accompany the assessment. V7 persists only throttle metadata. A short transaction atomically claims the user and commute limits using unique keys, including one null commute per user. The two-minute claim expiry allows crash recovery. Provider requests run outside transactions. No scheduled observation, inbox item or email job is written. The UI reuses the snapshot across routes during the cooldown.

The simulator controller and fixture factory require the explicit `demo` Spring profile. The demo Compose project uses a separate volume, private PostgreSQL network, distinct session cookie and port 5174. Automatic monitoring, email and expiry are off. Account and commute changes are local to the demo volume. The simulator accepts only enumerated scenarios. It creates a private commute in a transaction marked rollback-only before writing. Synthetic inputs feed the monitoring engine's evaluation path without any provider requests. The synchronous alert and notification listeners write inside that same transaction. The response reads only this temporary commute's rows, then the transaction rolls back. The resolution scenario first observes a signal failure and then evaluates a clear feed. Reset discards the displayed result. No production path substitutes simulated conditions for missing live information.

## Web client

The React application in `frontend` groups pages by feature and shares typed API contracts, date utilities and visual components. React Router guards application pages through a session query. Spring Security remains the authorization boundary. Vite in development and nginx in Compose serve the client and forward same-origin API requests. History fallback serves deep links. The browser manages the HttpOnly cookie. The client obtains a fresh CSRF token before each mutation and keeps query state in memory. Losing the session removes personal queries and returns the user to login.

TanStack Query shares reads, debounces station searches through the station picker and limits background refresh to mounted views. Dashboard schedules are computed in Amsterdam time. Trip estimates and warnings come from saved backend checks. The analytics page loads Recharts on demand. The notification response also includes the related alert type and current severity. Client tests use Vitest, Testing Library and Playwright with test-only fixtures.

## Startup and persistence

Spring reads database settings from the environment. The local profile also imports the ignored `.env` file. Compose binds published ports to loopback and starts the optional backend after PostgreSQL reports readiness.

Flyway applies versioned SQL before Hibernate validates mappings. Migration V1 creates the `commutewatch` schema. PostgreSQL can change the active schema when a schema matches the login name, so Flyway stores history explicitly in `public.flyway_schema_history`. Future migrations must qualify application tables with `commutewatch.`. Hibernate uses that schema by default. Open Session in View is disabled.

## Operations and verification

Actuator exposes health over HTTP at `/actuator/health`, including database availability in its aggregate status. Component details remain hidden. Health checks make no NS calls.

Surefire runs unit tests. Failsafe runs integration tests during `verify`. Testcontainers exercises Flyway migrations and restarts against PostgreSQL. WireMock exercises planning and disruption requests with abbreviated, synthetic examples under `src/test/resources/__files/ns`. Tests use generated credentials and loopback URLs. Monitoring tests use an injectable clock, isolated PostgreSQL, WireMock and simulated mail. CI makes no live provider calls. The test profile and fixtures exist only on the test classpath.
