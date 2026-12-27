# CommuteWatch development conventions

- Write code, documentation and commit messages in English.
- Use Java 21 and the Maven Wrapper. Prefer Spring Boot dependency management and stable releases.
- Keep one deployable application. Group code by feature under `com.commutewatch`. Add packages when they have real responsibilities.
- Use constructor injection and keep dependencies explicit. Keep business decisions and transaction boundaries in services. Avoid speculative interfaces and generic base classes.
- Use DTOs for HTTP contracts. Keep JPA entities internal. Return Spring `ProblemDetail` errors through centralized advice without leaking internal details.
- Keep secrets out of code, logs, images and Git. Document new configuration in the README and add placeholders to `.env.example` when needed.
- Add versioned Flyway SQL under `src/main/resources/db/migration`. Qualify application objects with `commutewatch.` and never edit a migration that has already been applied.
- Name JUnit 5 unit tests `*Test` and integration tests `*IT`. Use Mockito where a test needs a collaborator. Exercise persistence against real PostgreSQL via Testcontainers.
- Run `./mvnw clean verify` before handoff, or `.\mvnw.cmd clean verify` on Windows. Report checks that could not run. Verify Compose startup when changing deployment configuration.
- Keep changes scoped to the requested phase. Introduce infrastructure only for a demonstrated need. Update documentation when setup or architecture changes.
