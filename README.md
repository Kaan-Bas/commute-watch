# CommuteWatch

CommuteWatch is a React and Java 21 application for Dutch rail passengers. It offers public NS station, trip and disruption information. Signed-in passengers can save weekly commutes, monitoring windows and notification preferences. Scheduled checks combine travel advice, disruptions and weather forecasts to produce recommendations, alerts and optional email updates.

## Try the portfolio demo

With Docker Compose 2.24.4+ and Node.js 22 or 24, run this from the repository root.

```sh
node scripts/demo.mjs
```

Open [the demo](http://localhost:5174), register and choose **Analytics → Historical routes** or **Scenario lab**. The launcher downloads the three latest monthly train archives (about 100 MiB compressed), skips fully imported months and keeps earlier records. Neither view requires an NS subscription. Configure `NS_API_KEY` for live journey planning and **Check commute now**. See the [five-minute demo guide](docs/demo-guide.md) for a walkthrough, manual import and shutdown.

![CommuteWatch dashboard showing a saved Amsterdam to Utrecht schedule and live check button](docs/images/dashboard.png)

| Railway performance | Simulated disruption recovery |
| --- | --- |
| [![Direct route analytics with service counts and delay trends](docs/images/archive.png)](docs/images/archive.png) | [![Scenario lab showing the alert lifecycle and two simulated inbox messages](docs/images/scenario-lab.png)](docs/images/scenario-lab.png) |

### Engineering highlights

- One Spring Boot modular monolith, a React client and PostgreSQL. Session cookies and CSRF protection work through same-origin proxies.
- PostgreSQL coordinates scheduled checks and manual cooldowns. Manual previews reuse NS, Open-Meteo and travel rules without generating alerts or changing personal analytics.
- The streaming importer writes batches in a file transaction. PostgreSQL matches stops by service identity, direction and timetable date and computes the dashboard aggregates.
- Controlled inputs exercise the real rule engine, alert lifecycle and in-app notification listener. Each run rolls back before the response reaches the browser.

Historical routes displays the date span, service days and stop count from the local database. Source data by [Rijden de Treinen](https://www.rijdendetreinen.nl/open-data/treinarchief), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). CommuteWatch selects dates and fields, joins direct services and computes the displayed metrics. The data files stay outside Git.

## Start with Docker

Install Docker with Compose v2 and start the engine in Linux container mode. Run commands from the repository root.

1. If `.env` does not already exist, copy `.env.example` to `.env` using `cp .env.example .env` or `Copy-Item .env.example .env` in PowerShell.
2. Set `POSTGRES_PASSWORD` to a unique, randomly generated alphanumeric value. Leave it unquoted so Compose and Spring read the same value. Set [NS credentials](#ns-configuration) for live queries.
3. Start PostgreSQL 17, Spring Boot and the web client.

```sh
docker compose --profile app up --build -d
docker compose logs -f backend
```

Open [CommuteWatch](http://localhost:5173) and create an account. Use the same hostname throughout your session. The frontend proxies `/api` to Spring Boot. Only the backend needs provider credentials.

To check the backend, open [Actuator health](http://localhost:8080/actuator/health) or run `curl http://localhost:8080/actuator/health`. Expect HTTP 200 and a top-level `status` of `UP`. The backend root on port 8080 has no UI.

Stop the stack with `docker compose --profile app down`. The named volume retains database contents. PostgreSQL uses the initial database name, user and password only when creating the volume.

## Develop with Java 21

Install a JDK 21 and point `JAVA_HOME` at it. The wrapper downloads Maven 3.9.16 on first use. On Windows, replace `./mvnw` with `.\mvnw.cmd`.

Prepare `.env` as above. Stop the Compose backend and frontend first with `docker compose --profile app stop frontend backend` to free ports 8080 and 5173. Start just PostgreSQL, then run Spring Boot on the host.

```sh
docker compose up -d --wait postgres
./mvnw spring-boot:run "-Dspring-boot.run.profiles=local"
```

The `local` Spring profile reads `.env` from the working directory. The Compose `app` profile runs the backend with the default Spring configuration and supplies its environment directly.

| Variable | Purpose |
| --- | --- |
| `POSTGRES_DB` | Database name, initially `commutewatch` in the example |
| `POSTGRES_USER` | Database login, initially `commutewatch` |
| `POSTGRES_PASSWORD` | Required password, kept out of Git |
| `POSTGRES_PORT` | Host port, defaults to 5432. Change it in `.env` if occupied |
| `POSTGRES_HOST` | Defaults to `127.0.0.1` for local development. Compose uses `postgres` on its internal network |

Outside these development modes, supply the database host, name, user and password through the process environment. The database must exist and allow Flyway to create the application schema. Use the Compose database credentials for local development only.

## Develop the web client

With the backend running on port 8080, use Node.js 24 and npm in a second terminal.

```sh
cd frontend
npm ci
npm run dev
```

Open [the Vite app](http://localhost:5173). Vite proxies `/api` to `http://127.0.0.1:8080`. Set `API_PROXY_TARGET` in the Vite process environment only when using a different trusted local backend. Keep the root `.env` outside the web project. No browser-side secrets are required.

| Routes | Purpose |
| --- | --- |
| `/login`, `/register` | Session login and account creation |
| `/` | Dashboard with schedules, monitoring, rail reports and notifications |
| `/commutes`, `/commutes/new`, `/commutes/:id`, `/commutes/:id/edit` | Journeys, schedules and preferences |
| `/planner`, `/disruptions` | Search connections and explore the rail network |
| `/notifications`, `/analytics`, `/settings` | Inbox, estimated performance and profile |

Run `npm run lint`, `npm run format:check`, `npm test` and `npm run build` inside `frontend`. The build includes `npm run typecheck` and produces `dist/`. Install the test browser once with `npx playwright install chromium --only-shell`, then run `npm run e2e`. Browser tests use an isolated Vite server on port 5180 with intercepted API calls. The frontend workflow runs these checks independently of Maven.

## NS configuration

Follow the [NS portal starter guide](https://apiportal.ns.nl/startersguide) to request a product subscription covering **NS-APP Stations**, **Reisinformatie** and **Disruptions**. Set `NS_API_KEY` in your deployment environment or the ignored local `.env` file before starting the backend. Restart the process or recreate the Compose backend after changing it. Keep the key on the server.

| Variable | Default | Purpose |
| --- | --- | --- |
| `NS_API_KEY` | Empty | Product subscription key sent in the `Ocp-Apim-Subscription-Key` header |
| `NS_BASE_URL` | `https://gateway.apiportal.ns.nl` | Trusted gateway origin for NS requests |
| `NS_CONNECT_TIMEOUT` | `2s` | Connection timeout |
| `NS_READ_TIMEOUT` | `5s` | Response timeout |

Without a key, health remains available and live requests return HTTP 503. CommuteWatch never substitutes sample results. Both the local profile and Compose have been verified with an authenticated subscription. See [verified NS contracts](docs/architecture.md#ns-contracts).

## Accounts and sessions

The API uses JSON and a server-side session with a 30-minute idle timeout. A first-party React client should use a same-origin proxy, include cookies and fetch `GET /api/v1/auth/csrf` before its first write. Send the returned token using the returned header name on every POST, PUT, PATCH and DELETE, including registration, login and logout. Fetch a new token after login, logout or session expiry. Use HTTPS in deployment and keep the HttpOnly session cookie under browser control.

The following browser-console examples run on the backend origin, for example on the health page. Use a unique email and a password of 15 to 128 characters. Registration creates an active USER account and leaves login as a separate step.

```js
const api = '/api/v1'
const read = path => fetch(api + path, { credentials: 'same-origin' }).then(r => r.json())
async function write(method, path, body) {
  const { headerName, token } = await read('/auth/csrf')
  const response = await fetch(api + path, {
    method, credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json', [headerName]: token },
    body: JSON.stringify(body)
  })
  if (!response.ok) throw new Error((await response.json()).detail)
  if (response.status !== 204) return response.json()
}
const email = 'passenger@example.org'
const password = crypto.randomUUID() // Disposable example account
await write('POST', '/auth/register', { firstName: 'Sam', lastName: 'Vos', email, password })
await write('POST', '/auth/login', { email, password })
await read('/users/me')
await write('PATCH', '/users/me', { firstName: 'Samira' })
```

Profile updates accept first name, last name and email only. Email comparisons ignore surrounding whitespace and case. Registration and profile updates cannot grant roles or change account status.

## Personal commutes

The following examples continue the session above. A commute has one weekly schedule, edited through the commute itself. Creation and replacement resolve both station codes using the live NS directory. Reading, toggling, configuring preferences and deleting saved commutes work without NS.

```js
const journey = {
  name: 'Office', originCode: 'ASD', destinationCode: 'UT', active: true,
  delayThresholdMinutes: 5,
  schedule: {
    preferredTime: '08:15', basis: 'DEPARTURE', days: ['MONDAY', 'WEDNESDAY'],
    minutesBefore: 30, minutesAfter: 10, enabled: true
  }
}
const saved = await write('POST', '/commutes', journey)
const path = '/commutes/' + saved.id
await read('/commutes?page=0&size=20&active=true')
await read(path)
await write('PUT', path, { ...journey, name: 'Morning train' })
await write('PATCH', path + '/status', { active: true })
await write('PUT', path + '/preferences', {
  delays: true, cancellations: true, disruptions: true, weather: false,
  inApp: true, email: false, delayThresholdMinutes: 10
})
await read(path + '/preferences')
```

Lists use zero-based pages of 1–100 items and an optional `active` filter. Stations must differ. Use `DEPARTURE` or `ARRIVAL`, minute precision in Europe/Amsterdam and at least one weekday. Each window side accepts 0–720 minutes with a positive combined duration. Both the commute and schedule must be enabled. Notification flags start off. The nonnegative delay threshold is shared between commute and preference writes. The next eligible scheduled check uses saved settings.

## Monitoring and notifications

Use the session and `path` from the examples above. These reads use saved observations. Refreshing a page never triggers a provider request.

```js
await read(path + '/status')
await read(path + '/weather')
await read(path + '/monitoring-results?page=0&size=20')
await read('/alerts?active=true&commuteId=' + saved.id)
await read('/alerts?active=false&type=DELAY')
const inbox = await read('/notifications?page=0&size=20')
await read('/notifications/unread-count')
if (inbox.items.length) await write('PATCH', '/notifications/' + inbox.items[0].id + '/read')
await write('PATCH', '/notifications/read-all')
await write('POST', '/auth/logout')
```

- Status starts as `UNAVAILABLE` until the first eligible check. A current check reports `NORMAL`, `WARNING`, `SEVERE` or `UNKNOWN`. A stale result retains its original assessment but the current condition becomes `UNKNOWN`. Check `latest.assessment.details` for timestamps, warnings, recommendations and provider limitations.
- Weather includes origin and destination forecasts with separate availability states. Times and delays are predictions. The service does not confirm actual arrivals.
- Alert filters are optional. Types include `DELAY`, `CANCELLATION`, `DISRUPTION`, `MAINTENANCE`, `NO_OPTIONS`, `RAIN` and `WIND`. The disruption preference covers maintenance and unavailable connections. Alert history is available even when delivery is off.
- History, alerts and the inbox accept zero-based `page` and `size` of 1–100. Deleting a commute with `DELETE /api/v1/commutes/{id}` also deletes its observations, alerts and notifications.

### Configuration

Set these in the ignored `.env` or process environment and restart the backend. The default [Open-Meteo forecast API](https://open-meteo.com/en/docs) needs no key for eligible non-commercial use. Check provider terms and request limits before deployment. Forecast requests include station coordinates and date.

| Variable | Default | Purpose |
| --- | --- | --- |
| `MONITOR_ENABLED` | `true` | Enable scheduled checks of active accounts, commutes and schedules |
| `MONITOR_INTERVAL` | `5m` | Fixed delay between batches, minimum 10 seconds |
| `MONITOR_BATCH_SIZE` | `20` | Maximum eligible commutes per batch, 1–100 |
| `MONITOR_STALE_AFTER` | `15m` | Maximum observation and source age. Edits also invalidate previous results |
| `MONITOR_RAIN_MM` | `5` | Hourly precipitation warning threshold in mm |
| `MONITOR_WIND_KMH`, `MONITOR_GUST_KMH` | `50`, `75` | Wind speed and gust thresholds in km/h |
| `WEATHER_BASE_URL` | `https://api.open-meteo.com` | Forecast service origin |
| `WEATHER_CONNECT_TIMEOUT`, `WEATHER_READ_TIMEOUT` | `2s`, `5s` | Forecast HTTP timeouts |

Enable `inApp` and the desired categories on each commute for immediate inbox updates on alert changes. Email is optional. Set `SMTP_ENABLED=true`, `SMTP_HOST`, `SMTP_PORT` (default 587), `SMTP_USERNAME`, `SMTP_PASSWORD` and `SMTP_FROM` for an authenticated STARTTLS server, then opt into `email` on the commute. Use trusted test accounts while email addresses remain unverified. Missing configuration leaves email disabled without affecting the inbox. The outbox allows three attempts. `SENT` means SMTP accepted the message. An interrupted attempt can lead to duplicate delivery. See [monitoring design](docs/architecture.md#scheduled-monitoring) for coverage and retention limits.

## Manual commute checks

Use **Check commute now** on the dashboard or a commute page. The authenticated endpoint `POST /api/v1/commutes/{id}/check` requires CSRF and always searches for departures from now, including for paused and arrival-based schedules. The result is a timestamped snapshot. A 20-second account limit and 60-second commute limit protect provider quotas. HTTP 429 includes `Retry-After`.

## Historical analytics

Switch between **Personal commutes** and **Historical routes** at `/analytics`. For the archive, use `GET /api/v1/analytics/archive/coverage` and `GET /api/v1/analytics/archive?origin=ASD&destination=UT&from={from}&to={to}` after signing in. Use the inclusive dates returned by coverage or a smaller range. Historical routes, Commute Details and Travel Planner use the latest imported month and the preceding two calendar months, clipped to the available dates. Historical routes also lets you select earlier dates. The planner shows delay, punctuality and cancellation statistics independently of live journey options. These records describe direct train services and are independent of personal journeys. [Archive methods and limitations](docs/architecture.md#railway-archive) explain the denominators.

Signed-in clients can request `GET /api/v1/analytics/overview`, `GET /api/v1/commutes/{id}/analytics` or `GET /api/v1/commutes/{id}/analytics/trends`. Optional `from` and `to` dates use YYYY-MM-DD and include both endpoints in Europe/Amsterdam. Personal analytics defaults to 30 days ending today and allows up to 366 days.

For personal analytics, only past planned departures with journey identifiers qualify. Counts describe monitored departures. No provider confirms whether a passenger travelled or the actual arrival time. Empty metrics return null when there is no denominator. See [metric definitions and limitations](docs/architecture.md#historical-analytics).

Automatic expiry is **disabled by default**. Explicitly enabling `RETENTION_ENABLED=true` permits hourly deletion of up to `RETENTION_BATCH` observations (default 500, range 1–10000) older than `RETENTION_DAYS` elapsed days (default 365, range 1–36500). Expiry permanently reduces analytics coverage and may remove the latest observation of an inactive commute. It leaves alerts, notifications, accounts and commutes intact.

## Planning API

### GET /api/v1/stations

Search by name using a `query` of 2 to 100 characters after trimming. The result is a JSON array with `code`, `name`, `latitude`, `longitude` and `uicCode` per station. No matches return HTTP 200 and `[]`.

```sh
curl -G 'http://localhost:8080/api/v1/stations' --data-urlencode 'query=Amsterdam'
```

### GET /api/v1/trips

Supply distinct `from` and `to` station codes (1 to 6 letters, case-insensitive) and an ISO 8601 `departureTime` with an offset or `Z`. Use a date within the NS planning horizon. URL-encode the plus sign as `%2B` or use curl's `--data-urlencode`.

```sh
curl -G 'http://localhost:8080/api/v1/trips' \
  --data-urlencode 'from=ASD' --data-urlencode 'to=UT' \
  --data-urlencode "departureTime=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
```

The result is a JSON array. Each option contains `plannedDurationMinutes`, `updatedDurationMinutes`, `transfers`, `cancelled` and ordered `legs`. Each leg provides `departure`, `arrival`, `trainType` (such as `IC`), `cancelled` and `partiallyCancelled`. The first departure and final arrival define the whole journey.

Each stop provides `stationCode`, `stationName`, `plannedTime`, `updatedTime`, `delaySeconds`, `plannedPlatform` and `updatedPlatform`. Times retain the instant and use the Europe/Amsterdam offset for that date. Delay is the signed elapsed time between the planned and updated instants. Missing values are `null`.

## Disruption API

### GET /api/v1/disruptions

Returns the current NS feed, including scheduled work. All filters are optional and can be combined. No matches return HTTP 200 and `[]`.

| Parameter | Accepted values |
| --- | --- |
| `type` | `disruption`, `maintenance` or `calamity` |
| `active` | `true` or `false`, using NS's current activity flag |
| `station` | Station code such as `UT`, matched against published routes and affected track sections |

```sh
curl 'http://localhost:8080/api/v1/disruptions'
curl 'http://localhost:8080/api/v1/disruptions?station=UT&type=maintenance&active=true'
```

### GET /api/v1/disruptions/{id}

Use the `id` from the current feed. Supplying the optional `type` enables a direct lookup at NS. These shell examples use `jq` to select an ID that exists at request time.

```sh
base='http://localhost:8080/api/v1/disruptions'
id=$(curl -fsS "$base" | jq -r '.[0].id // empty')
if [ -n "$id" ]; then curl "$base/$id"; fi
```

Each item includes its ID, type, title, description, active flag, phase, start and expected end, impact, extra travel time and UTC `retrievedAt`. The latter records when CommuteWatch received the feed. `sections` distinguishes the published route from the affected track. `periods` and `alternativeTransport` preserve separate time windows and boarding information. Missing optional fields are null or empty arrays. Some network-wide notices have no station codes and will be absent from station-filtered results.

## Errors

Errors use `application/problem+json`. Travel errors include a machine-readable `code`. Honor the `Retry-After` delay in seconds when present.

| HTTP | Meaning |
| --- | --- |
| 400 | Missing, invalid or rejected parameters |
| 401 | Login failed or a session is required |
| 403 | Invalid or missing CSRF token or denied access |
| 404 | Unknown station, unavailable journey, missing disruption or missing/unowned commute |
| 409 | Account details unavailable or concurrent edit |
| 429 | NS request limit reached |
| 502 | Invalid provider response |
| 503 | Missing or rejected NS credentials, network failure or unavailable provider |
| 504 | Provider timeout |

## Build and test

| Command | Result |
| --- | --- |
| `./mvnw test` | JUnit 5 and Mockito unit tests |
| `./mvnw clean verify` | Executable JAR in `target/`, unit tests and PostgreSQL and WireMock integration tests |

Verification needs a running Docker engine. Testcontainers provides isolated PostgreSQL instances. WireMock serves synthetic NS and weather responses on loopback. Tests use a simulated mail sender. No Compose services, `.env` file, SMTP server or provider credentials are needed. GitHub Actions runs the same verification on pushes and pull requests.

Use `./mvnw -o clean verify` offline after the wrapper, Maven dependencies, PostgreSQL and Testcontainers helper images have been cached locally.

See the [architecture](docs/architecture.md), [roadmap](PLAN.md) and [development conventions](AGENTS.md).
