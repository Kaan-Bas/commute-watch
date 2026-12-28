package com.commutewatch;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON;

class CommuteWatchApplicationIT {

    @Test
    void migratesPostgresAndServesHealthAndProblemDetailsAfterRestart() {
        try (var postgres = new PostgreSQLContainer("postgres:17-alpine").withUsername("commutewatch")) {
            postgres.start();

            try (var app = startApplication(postgres)) {
                var jdbc = app.getBean(JdbcTemplate.class);
                assertEquals(5, jdbc.queryForObject("""
                        SELECT count(*) FROM public.flyway_schema_history
                        WHERE version IN ('1', '2', '3', '4', '5') AND success
                        """, Integer.class));
                assertEquals("commutewatch", jdbc.queryForObject(
                        "SELECT to_regnamespace('commutewatch')::text", String.class));
            }

            try (var app = startApplication(postgres)) {
                var port = app.getEnvironment().getRequiredProperty("local.server.port");
                var client = RestClient.create("http://127.0.0.1:" + port);
                var health = client.get().uri("/actuator/health").retrieve().body(Map.class);
                assertEquals("UP", health.get("status"));
                assertFalse(health.containsKey("components"));

                var missing = assertThrows(HttpClientErrorException.NotFound.class,
                        () -> client.get().uri("/missing").retrieve().toBodilessEntity());
                assertEquals(APPLICATION_PROBLEM_JSON, missing.getResponseHeaders().getContentType());
            }
        }
    }

    private ConfigurableApplicationContext startApplication(PostgreSQLContainer postgres) {
        return new SpringApplicationBuilder(CommuteWatchApplication.class)
                .profiles("test")
                .properties(Map.of(
                        "test.database.url", postgres.getJdbcUrl(),
                        "test.database.username", postgres.getUsername(),
                        "test.database.password", postgres.getPassword()))
                .run();
    }
}
