# Backend architecture

CommuteWatch is a modular monolith with one Spring Boot process, one Maven module and one PostgreSQL database. A single deployment keeps local development and transactions straightforward. Feature boundaries live in Java packages.

## Code organization

- `com.commutewatch.CommuteWatchApplication` is the application entry point and component scan root.
- `com.commutewatch.shared.web` owns cross-cutting HTTP error handling. Spring MVC exceptions retain their status codes and headers. Unexpected failures are logged and return a generic RFC 9457 problem response.
- Future features such as journeys and monitoring will each own their HTTP DTOs, services, persistence and provider adapters. Controllers translate requests, services coordinate use cases and repositories handle persistence. Features should call each other's service APIs and keep entities and repositories private to the owning feature.

NS and Open-Meteo clients will live alongside their first consumers. External calls, background scheduling, identity and notification delivery are outside the current implementation.

## Startup and persistence

Spring reads database settings from the environment. The local profile also imports the ignored `.env` file. Compose binds published ports to loopback and starts the optional backend after PostgreSQL reports readiness.

Flyway applies versioned SQL before Hibernate validates mappings. Migration V1 creates the `commutewatch` schema. PostgreSQL can change the active schema when a schema matches the login name, so Flyway stores history explicitly in `public.flyway_schema_history`. Future migrations must qualify application tables with `commutewatch.`. Hibernate uses that schema by default. Open Session in View is disabled.

## Operations and verification

Actuator exposes health over HTTP at `/actuator/health`, including database availability in its aggregate status. Component details remain hidden. No business endpoints exist yet.

Surefire runs unit tests. Failsafe runs integration tests during `verify`. The integration test starts the application on a random port with a PostgreSQL Testcontainer, checks migration state, restarts against the same database and exercises the HTTP server. The test profile is packaged only on the test classpath.
