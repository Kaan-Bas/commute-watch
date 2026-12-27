# CommuteWatch

CommuteWatch is a Java 21 backend for Dutch rail passengers. It searches Dutch stations and retrieves live travel advice, disruptions and scheduled engineering works from NS. Recurring journeys, alerts, weather information, accounts and a web client are planned.

## Start with Docker

Install Docker with Compose v2 and start the engine in Linux container mode. Run commands from the repository root.

1. If `.env` does not already exist, copy `.env.example` to `.env` using `cp .env.example .env` or `Copy-Item .env.example .env` in PowerShell.
2. Set `POSTGRES_PASSWORD` to a unique, randomly generated alphanumeric value. Leave it unquoted so Compose and Spring read the same value. Set [NS credentials](#ns-configuration) for live queries.
3. Start PostgreSQL 17 and the backend.

```sh
docker compose --profile app up --build -d
docker compose logs -f backend
```

Once the application has started, open [Actuator health](http://localhost:8080/actuator/health) or run `curl http://localhost:8080/actuator/health`. Expect HTTP 200 and a top-level `status` of `UP`. The root path returns 404.

Stop both services with `docker compose --profile app down`. The named volume retains database contents. PostgreSQL uses the initial database name, user and password only when creating the volume.

## Develop with Java 21

Install a JDK 21 and point `JAVA_HOME` at it. The wrapper downloads Maven 3.9.16 on first use. On Windows, replace `./mvnw` with `.\mvnw.cmd`.

Prepare `.env` as above. Stop any containerized backend first to free port 8080. Start just PostgreSQL, then run Spring Boot on the host.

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

## NS configuration

Follow the [NS portal starter guide](https://apiportal.ns.nl/startersguide) to request a product subscription covering **NS-APP Stations**, **Reisinformatie** and **Disruptions**. Set `NS_API_KEY` in your deployment environment or the ignored local `.env` file before starting the backend. Restart the process or recreate the Compose backend after changing it. Keep the key on the server.

| Variable | Default | Purpose |
| --- | --- | --- |
| `NS_API_KEY` | Empty | Product subscription key sent in the `Ocp-Apim-Subscription-Key` header |
| `NS_BASE_URL` | `https://gateway.apiportal.ns.nl` | Trusted gateway origin for both APIs |
| `NS_CONNECT_TIMEOUT` | `2s` | Connection timeout |
| `NS_READ_TIMEOUT` | `5s` | Response timeout |

Without a key, health remains available and live requests return HTTP 503. CommuteWatch never substitutes sample results. Both the local profile and Compose have been verified with an authenticated subscription. See [verified NS contracts](docs/architecture.md#ns-contracts).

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
| 404 | `UNKNOWN_STATION`, `NO_TRIPS`, `DISRUPTION_NOT_FOUND` or `NOT_FOUND` |
| 429 | NS request limit reached |
| 502 | Invalid provider response |
| 503 | Missing or rejected NS credentials, network failure or unavailable provider |
| 504 | Provider timeout |

## Build and test

| Command | Result |
| --- | --- |
| `./mvnw test` | JUnit 5 and Mockito unit tests |
| `./mvnw clean verify` | Executable JAR in `target/`, unit tests and PostgreSQL and WireMock integration tests |

Verification needs a running Docker engine. Testcontainers provides isolated PostgreSQL instances. WireMock serves synthetic NS responses on a random local port. No Compose services, `.env` file or NS credentials are needed. GitHub Actions runs the same verification on pushes and pull requests.

Use `./mvnw -o clean verify` offline after the wrapper, Maven dependencies, PostgreSQL and Testcontainers helper images have been cached locally.

See the [architecture](docs/architecture.md), [roadmap](PLAN.md) and [development conventions](AGENTS.md).
