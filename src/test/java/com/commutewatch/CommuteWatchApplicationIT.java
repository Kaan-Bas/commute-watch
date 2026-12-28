package com.commutewatch;

import java.util.Map;
import java.nio.file.*;
import java.util.zip.GZIPOutputStream;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;

import com.commutewatch.archive.ArchiveImporter;
import org.junit.jupiter.api.io.TempDir;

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
    @TempDir Path temp;

    @Test
    void migratesPostgresAndServesHealthAndProblemDetailsAfterRestart() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:17-alpine").withUsername("commutewatch")) {
            postgres.start();

            try (var app = startApplication(postgres)) {
                var jdbc = app.getBean(JdbcTemplate.class);
                assertEquals(7, jdbc.queryForObject("""
                        SELECT count(*) FROM public.flyway_schema_history
                        WHERE version IN ('1', '2', '3', '4', '5', '6', '7') AND success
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

                verifyArchive(app, "http://127.0.0.1:" + port + "/api/v1");

                var missing = assertThrows(HttpClientErrorException.NotFound.class,
                        () -> client.get().uri("/missing").retrieve().toBodilessEntity());
                assertEquals(APPLICATION_PROBLEM_JSON, missing.getResponseHeaders().getContentType());
            }
        }
    }

    private void verifyArchive(ConfigurableApplicationContext app, String base) throws Exception {
        var importer = app.getBean(ArchiveImporter.class);
        // Synthetic archive-shaped records, including a quoted station and a reverse service.
        String header = "Service:RDT-ID,Service:Date,Service:Completely cancelled,Stop:RDT-ID,Stop:Station code,"
                + "Stop:Station name,Stop:Arrival time,Stop:Arrival delay,Stop:Arrival cancelled,"
                + "Stop:Departure time,Stop:Departure cancelled\n";
        var csv = new StringBuilder(header);
        for (int i = 1; i <= 501; i++) {
            var date = i < 5 ? "2026-01-01" : "2027-01-02";
            csv.append(i).append(",").append(date).append(",false,").append(i*2)
                    .append(",ASD,\"A, Central\",,,,").append(date).append("T08:00:00+01:00,false\n");
            csv.append(i).append(",").append(date).append(",false,").append(i*2+1)
                    .append(",UT,U,").append(date).append(i == 4 ? "T07:00" : "T09:00")
                    .append(":00+01:00,").append(i == 1 ? 8 : 0).append(",").append(i == 3).append(",,\n");
        }
        var file = temp.resolve("services.csv");
        Files.writeString(file, csv + "bad,row\n");
        assertThrows(IllegalArgumentException.class, () -> importer.load(file, null, null));
        var db = app.getBean(JdbcTemplate.class);
        assertEquals(0, db.queryForObject("SELECT count(*) FROM commutewatch.archive_stops", Integer.class));
        Files.writeString(file, csv);
        var day = LocalDate.of(2026,1,1);
        assertEquals(8, importer.load(file, day, day).inserted());
        var zipped = temp.resolve("services.csv.gz");
        try (var gzip = new GZIPOutputStream(Files.newOutputStream(zipped))) {
            gzip.write(csv.toString().getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(994, importer.load(zipped, null, null).inserted());
        assertEquals(1002, importer.load(zipped, null, null).duplicates());
        try (var client = new ApiSession(base)) {
            String url = "/analytics/archive?origin=asd&destination=UT&from=2026-01-01&to=2026-01-01";
            client.send("GET", url, "", 401);
            client.signUp();
            client.send("POST", "/demo/scenarios/DELAY", "", 404);
            var coverage = client.send("GET", "/analytics/archive/coverage", "", 200);
            assertEquals(2, coverage.get("days").asInt());
            var reverse = url.replace("origin=asd&destination=UT", "origin=UT&destination=ASD");
            assertEquals(0, client.send("GET", reverse, "", 200).at("/metrics/journeys").asInt());
            assertEquals("2026-01-01", coverage.get("from").asString());
            assertEquals("2027-01-02", coverage.get("to").asString());
            assertEquals(1002, coverage.get("stops").asInt());
            var full = client.send("GET", url.replace("to=2026-01-01", "to=2027-01-02"), "", 200);
            assertEquals(500, full.at("/metrics/journeys").asInt());
            assertEquals(2, full.at("/trends/daily").size());
            client.send("GET", url.replace("to=2026-01-01", "to=2025-12-31"), "", 400);
            client.send("GET", "/analytics/overview?from=2026-01-01&to=2027-01-02", "", 400);
            var report = client.send("GET", url, "", 200);
            assertEquals("ARCHIVE", report.get("evidence").asString());
            var metrics = report.get("metrics");
            assertEquals(3, metrics.get("journeys").asInt());
            assertEquals(4.0, metrics.get("averageDelay").asDouble());
            assertEquals(8.0, metrics.get("maximumDelay").asDouble());
            assertEquals(50.0, metrics.get("onTimePercent").asDouble());
            assertEquals(100.0/3, metrics.get("cancellationPercent").asDouble(), 0.001);
            assertEquals(100.0/3, metrics.get("reliabilityPercent").asDouble(), 0.001);
            assertEquals(1, report.at("/trends/daily/0/overFive").asInt());
            assertEquals(0, client.send("GET", url.replace("=UT", "=RTD"), "", 200).at("/metrics/journeys").asInt());
            assertEquals(0, client.send("GET", "/analytics/overview", "", 200).at("/metrics/journeys").asInt());
            client.send("GET", url.replace("=UT", "=ASD"), "", 400);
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
