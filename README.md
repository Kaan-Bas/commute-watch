# CommuteWatch

CommuteWatch will monitor recurring Dutch train journeys and notify passengers of delays and disruptions. This repository contains the Java backend foundation. Journey monitoring, NS and Open-Meteo integrations, authentication and the React client are planned.

## Start with Docker

Install Docker with Compose v2 and start the engine in Linux container mode. Run commands from the repository root.

1. Copy `.env.example` to `.env` using `cp .env.example .env` or `Copy-Item .env.example .env` in PowerShell.
2. Set `POSTGRES_PASSWORD` to a unique, randomly generated alphanumeric value. Leave it unquoted so Compose and Spring read the same value. No external API keys are needed.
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

## Build and test

| Command | Result |
| --- | --- |
| `./mvnw test` | JUnit 5 and Mockito unit tests |
| `./mvnw clean verify` | Executable JAR in `target/`, unit tests and PostgreSQL integration tests |

Verification needs a running Docker engine. Testcontainers provides an isolated PostgreSQL instance and the test profile selects a random HTTP port. No Compose services or `.env` file are needed. GitHub Actions runs the same verification on pushes and pull requests.

See the [architecture](docs/architecture.md), [roadmap](PLAN.md) and [development conventions](AGENTS.md).
