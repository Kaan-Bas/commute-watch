package com.commutewatch.notifications;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import com.commutewatch.ApiSession;
import com.commutewatch.analytics.ObservationRetention;
import com.commutewatch.CommuteWatchApplication;
import com.commutewatch.monitoring.MonitoringEngine;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MonitoringIT {
    private static final WireMockServer provider = new WireMockServer(wireMockConfig().dynamicPort());
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private static final AtomicReference<Instant> now = new AtomicReference<>();
    private static final Clock clock = mock(Clock.class);
    private static ConfigurableApplicationContext app;
    private static MonitoringEngine engine;
    private static JdbcTemplate db;
    private static String base;
    private static final String TRIPS = "/reisinformatie-api/api/v3/trips";

    @BeforeAll static void start() {
        postgres.start();
        provider.start();
        now.set(Instant.parse("2026-12-28T06:35:00Z"));
        when(clock.instant()).thenAnswer(call -> now.get());
        app = new SpringApplicationBuilder(CommuteWatchApplication.class)
                .profiles("test", "demo")
                .initializers(ctx -> ((GenericApplicationContext) ctx).registerBean("testClock", Clock.class,
                        () -> clock, bean -> bean.setPrimary(true)))
                .properties(Map.of("test.database.url", postgres.getJdbcUrl(),
                        "test.database.username", postgres.getUsername(), "test.database.password", postgres.getPassword()))
                .run("--ns.base-url=" + provider.baseUrl(), "--ns.api-key=" + UUID.randomUUID(),
                        "--weather.base-url=" + provider.baseUrl(), "--monitor.enabled=false", "--smtp.enabled=false");
        base = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port") + "/api/v1";
        engine = app.getBean(MonitoringEngine.class);
        db = app.getBean(JdbcTemplate.class);
    }

    @AfterAll static void stop() {
        if (app != null) app.close();
        provider.stop();
        postgres.stop();
    }

    @BeforeEach void setup() {
        db.update("DELETE FROM commutewatch.commutes");
        db.update("UPDATE commutewatch.monitor_lease SET next_run='-infinity'");
        now.set(Instant.parse("2026-12-28T06:35:00Z"));
        provider.resetAll();
        provider.stubFor(get(urlPathEqualTo("/nsapp-stations/v3")).willReturn(okJson("""
                {"payload":[{"id":{"code":"ASD"},"names":{"long":"Amsterdam Centraal"},
                "location":{"lat":52.38,"lng":4.90}},{"id":{"code":"UT"},"names":{"long":"Utrecht Centraal"},
                "location":{"lat":52.09,"lng":5.11}}]}
                """)));
        provider.stubFor(get(urlPathEqualTo(TRIPS)).willReturn(ok().withHeader("Content-Type","application/json")
                .withBodyFile("ns/trips.json").withFixedDelay(150)));
        provider.stubFor(get(urlPathEqualTo("/disruptions/v3")).willReturn(okJson("[]")));
        provider.stubFor(get(urlPathEqualTo("/v1/forecast")).willReturn(okJson("""
                {"hourly":{"time":[%d],"temperature_2m":[6],"precipitation":[0],"precipitation_probability":[5],
                "wind_speed_10m":[16],"wind_gusts_10m":[25]}}
                """.formatted(Instant.parse("2026-12-28T08:00:00Z").getEpochSecond()))));
    }

    private String save(ApiSession user, boolean subscribe) throws Exception {
        var result = user.send("POST", "/commutes", """
                {"name":"Morning","originCode":"ASD","destinationCode":"UT","active":true,
                "delayThresholdMinutes":2,"schedule":{"preferredTime":"08:00","basis":"DEPARTURE",
                "days":["MONDAY"],"minutesBefore":45,"minutesAfter":30,"enabled":true}}
                """, 201);
        var path = "/commutes/" + result.get("id").asString();
        if (subscribe) user.send("PUT", path + "/preferences", """
                {"delays":true,"disruptions":true,"cancellations":true,"weather":true,
                "inApp":true,"email":true,"delayThresholdMinutes":2}
                """, 200);
        return path;
    }

    private JsonNode read(ApiSession user, String path) throws Exception {
        return user.send("GET", path, "", 200);
    }

    private void tick() {
        now.updateAndGet(t -> t.plusSeconds(301));
        engine.run();
    }

    @Test void groupsConcurrentWorkAndMaintainsOwnerScopedHistoryAndLifecycle() throws Exception {
        try (var a = new ApiSession(base); var b = new ApiSession(base)) {
            a.send("GET", "/alerts", "", 401);
            a.send("GET", "/notifications", "", 401);
            a.signUp();
            b.signUp();
            String path = save(a, true);
            save(b, false);
            assertEquals("UNAVAILABLE", read(a, path + "/status").get("freshness").asString());
            try (var executor = Executors.newFixedThreadPool(2)) {
                var one = executor.submit(engine::run);
                var two = executor.submit(engine::run);
                one.get();
                two.get();
            }
            provider.verify(1, getRequestedFor(urlPathEqualTo(TRIPS)));
            provider.verify(1, getRequestedFor(urlPathEqualTo("/disruptions/v3")));
            provider.verify(2, getRequestedFor(urlPathEqualTo("/v1/forecast")));
            assertEquals(2, db.queryForObject("SELECT count(*) FROM commutewatch.observations", Integer.class));
            var status = read(a, path + "/status");
            assertEquals("WARNING", status.get("condition").asString());
            assertEquals(3.0, status.at("/latest/assessment/journey/delayMinutes").asDouble());
            assertEquals(6, read(a, path + "/weather").at("/weather/origin/temperatureC").asInt());
            assertEquals("NEW", read(a, "/alerts?active=true&type=DELAY").at("/items/0/status").asString());
            var notification = read(a, "/notifications").at("/items/0");
            assertEquals("DISABLED", notification.get("emailStatus").asString());
            var mark = "/notifications/" + notification.get("id").asString() + "/read";
            for (String endpoint : List.of("/status", "/weather", "/monitoring-results")) {
                b.send("GET", path + endpoint, "", 404);
            }
            assertEquals(0, read(b, "/alerts?commuteId=" + path.substring(10)).get("totalElements").asInt());
            assertEquals(0, read(b, "/notifications").get("totalElements").asInt());
            b.send("PATCH", mark, "", 404);
            b.send("PATCH", "/notifications/read-all", "", 204);
            assertEquals(1, read(a, "/notifications/unread-count").get("count").asInt());
            a.send("PATCH", mark, "", 204);
            tick();
            assertEquals("ONGOING", read(a, "/alerts").at("/items/0/status").asString());
            assertEquals(1, read(a, "/notifications").get("totalElements").asInt());
            provider.stubFor(get(urlPathEqualTo(TRIPS)).willReturn(serverError()));
            tick();
            assertEquals("UNKNOWN", read(a, path + "/status").get("condition").asString());
            assertEquals(1, read(a, "/alerts?active=true").get("totalElements").asInt());

            var fixture = new String(getClass().getResourceAsStream("/__files/ns/trips.json").readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            provider.stubFor(get(urlPathEqualTo(TRIPS)).willReturn(okJson(fixture.replace("08:34:", "08:40:"))));
            tick();
            assertEquals("UPDATED", read(a, "/alerts").at("/items/0/status").asString());
            provider.stubFor(get(urlPathEqualTo(TRIPS)).willReturn(okJson(fixture.replace("08:34:", "08:31:"))));
            tick();
            assertEquals("RESOLVED", read(a, "/alerts?active=false").at("/items/0/status").asString());
            assertEquals(2, read(a, "/notifications/unread-count").get("count").asInt());
            a.send("PATCH", "/notifications/read-all", "", 204);
            assertEquals(0, read(a, "/notifications/unread-count").get("count").asInt());
            assertEquals(5, read(a, path + "/monitoring-results?size=2").get("totalElements").asInt());
            assertEquals(1, read(a, path + "/status").at("/latest/assessment/details/recommendations").size());
            now.updateAndGet(t -> t.plusSeconds(1000));
            assertEquals("STALE", read(a, path + "/status").get("freshness").asString());
        }
    }

    @Test void manualChecksAreOwnerScopedTransientAndThrottled() throws Exception {
        try (var a = new ApiSession(base); var b = new ApiSession(base)) {
            a.signUp();
            b.signUp();
            var path = save(a, true);
            var other = save(a, false);
            var check = path + "/check";
            b.send("POST", check, "", 404);
            a.send("PATCH", path + "/status", "{\"active\":false}", 200);
            var before = read(a, path);
            try (var executor = Executors.newSingleThreadExecutor()) {
                var response = executor.submit(() -> a.send("POST", check, "", 200));
                for (int i = 0; i < 100 && provider.findAll(getRequestedFor(urlPathEqualTo(TRIPS))).isEmpty(); i++) {
                    Thread.sleep(10);
                }
                a.send("POST", check, "", 429);
                var result = response.get();
                assertEquals("MANUAL", result.get("source").asString());
                assertEquals(3, result.at("/assessment/journey/delayMinutes").asInt());
                assertFalse(result.get("connections").isEmpty());
            }
            provider.verify(1, getRequestedFor(urlPathEqualTo(TRIPS)).withQueryParam("searchForArrival", equalTo("false")));
            a.send("POST", other + "/check", "", 429);
            now.updateAndGet(t -> t.plusSeconds(21));
            a.send("POST", check, "", 429);
            a.send("POST", other + "/check", "", 200);
            now.updateAndGet(t -> t.plusSeconds(40));
            provider.stubFor(get(urlPathEqualTo(TRIPS)).willReturn(serverError()));
            var unavailable = a.send("POST", check, "", 200);
            assertEquals("UNKNOWN", unavailable.at("/assessment/condition").asString());
            assertEquals(before, read(a, path));
            for (String endpoint : List.of(path + "/monitoring-results", "/alerts", "/notifications")) {
                assertEquals(0, read(a, endpoint).get("totalElements").asInt());
            }
        }
    }

    @Test void simulatorUsesRulesAndRollsBackEveryScenario() throws Exception {
        String run = "/demo/scenarios/";
        try (var user = new ApiSession(base)) {
            user.send("GET", "/features", "", 401);
            user.signUp();
            assertTrue(read(user, "/features").get("simulator").asBoolean());
            user.send("POST", run + "UNKNOWN", "", 400);
            for (var entry : Map.of("DELAY", "DELAY", "CANCELLATION", "CANCELLATION",
                    "DISRUPTION", "DISRUPTION", "RAIN", "RAIN").entrySet()) {
                var result = user.send("POST", run + entry.getKey(), "", 200);
                assertEquals("SIMULATED", result.get("source").asString());
                assertEquals(entry.getValue(), result.at("/assessment/details/warnings/0/type").asString());
                assertFalse(result.at("/assessment/details/recommendations").isEmpty());
                assertEquals("NEW", result.at("/alerts/0/status").asString());
                assertEquals("NEW", result.at("/notifications/0/transition").asString());
            }
            for (String scenario : List.of("NORMAL", "OUTAGE")) {
                var result = user.send("POST", run + scenario, "", 200);
                assertEquals(scenario.equals("NORMAL") ? "NORMAL" : "UNKNOWN", result.at("/assessment/condition").asString());
                assertTrue(result.get("notifications").isEmpty());
            }
            var resolved = user.send("POST", run + "RESOLUTION", "", 200);
            assertEquals("RESOLVED", resolved.at("/alerts/0/status").asString());
            assertEquals("RESOLVED", resolved.at("/notifications/1/transition").asString());
            assertEquals(resolved, user.send("POST", run + "RESOLUTION", "", 200));
            assertEquals(0, provider.getAllServeEvents().size());
            for (String endpoint : List.of("/commutes", "/alerts", "/notifications")) {
                assertEquals(0, read(user, endpoint).get("totalElements").asInt());
            }
            assertEquals(0, db.queryForObject("SELECT count(*) FROM commutewatch.observations", Integer.class));
        }
    }

    @Test void estimatesDeduplicateAndRespectDatesOwnershipAndMissingValues() throws Exception {
        try (var a = new ApiSession(base); var b = new ApiSession(base)) {
            String overview = "/analytics/overview";
            a.send("GET", overview, "", 401);
            a.signUp();
            b.signUp();
            String path = save(a, true);
            var report = path + "/analytics";
            b.send("GET", report, "", 404);
            b.send("GET", report + "/trends", "", 404);
            a.send("GET", report + "?from=2025-01-01&to=2026-12-01", "", 400);
            assertTrue(read(a, overview).at("/metrics/averageDelay").isNull());
            var id = UUID.fromString(path.substring("/commutes/".length()));
            sample(id, "A", "2026-12-20 23:15Z", 20, 50.0, false);
            sample(id, "A", "2026-12-20 23:15Z", 10, 8.0, false);
            sample(id, "B", "2026-12-21 09:00Z", 5, -1.0, false);
            sample(id, "C", "2026-12-22 07:00Z", 5, null, true);
            sample(id, "D", "2026-12-23 07:00Z", 5, null, null);
            sample(id, "E", "2026-12-28 09:00Z", 5, 120.0, false);
            var result = read(a, report);
            assertEquals("ESTIMATES", result.get("evidence").asString());
            var m = result.get("metrics");
            assertEquals(4, m.get("journeys").asInt());
            assertEquals(2, m.get("delaySamples").asInt());
            assertEquals(4.0, m.get("averageDelay").asDouble());
            assertEquals(8.0, m.get("maximumDelay").asDouble());
            assertEquals(50.0, m.get("onTimePercent").asDouble());
            assertEquals(100.0/3, m.get("reliabilityPercent").asDouble(), 0.001);
            assertEquals(100.0/3, m.get("cancellationPercent").asDouble(), 0.001);
            assertEquals(1, m.get("disruptions").asInt());
            assertEquals(0, result.get("weather").size());
            assertEquals(0, read(b, overview).at("/metrics/journeys").asInt());
            var trends = read(a, report + "/trends?from=2026-12-21&to=2026-12-21");
            assertEquals(2, trends.at("/daily/0/samples").asInt());
            assertEquals("1", trends.at("/weekdays/0/label").asString());
            assertEquals(1, trends.at("/weekdays/0/overFive").asInt());
            for (int i = 0; i < 10; i++) sample(id, "W" + i, "2026-12-24 0" + i + ":00Z", 1, (double)i, false);
            assertEquals(2, read(a, overview).get("weather").size());
        }
    }

    private void sample(UUID id, String key, String departure, int minutes, Double delay, Boolean cancelled) {
        db.update("""
                INSERT INTO commutewatch.observations(id,commute_id,commute_version,run_id,observed_at,target_time,
                        journey_key,planned_departure,delay_minutes,cancelled,condition,details)
                VALUES (gen_random_uuid(),?,0,gen_random_uuid(),?::timestamptz-?*interval '1 minute',?::timestamptz,
                        ?,?::timestamptz,?,?,'UNKNOWN',?::jsonb)
                """, id, departure, minutes, departure, key, departure, delay, cancelled,
                """
                {"weather":{"origin":{"precipitationMm":%s}},"reliableSources":["RAIL"],"warnings":%s}
                """.formatted(delay != null && delay >= 5 ? "1" : "0",
                        key.equals("A") ? "[{\"type\":\"DISRUPTION\"}]" : "[]"));
    }

    @Test void retentionRequiresOptInAndPreservesCurrentHistoryAndInbox() throws Exception {
        try (var user = new ApiSession(base)) {
            user.signUp();
            String path = save(user, true);
            var id = UUID.fromString(path.substring("/commutes/".length()));
            engine.run();
            sample(id, "old1", "2024-12-01 09:00Z", 5, 1.0, false);
            sample(id, "old2", "2024-12-02 09:00Z", 5, 2.0, false);
            app.getBean(ObservationRetention.class).expire();
            String count = "SELECT count(*) FROM commutewatch.observations";
            assertEquals(3, db.queryForObject(count, Integer.class));
            var job = new ObservationRetention(db, clock, true, 30, 1);
            job.expire();
            assertEquals(2, db.queryForObject(count, Integer.class));
            job.expire();
            job.expire();
            assertEquals(1, db.queryForObject(count, Integer.class));
            assertEquals(1, read(user, "/alerts").get("totalElements").asInt());
            assertEquals("DELAY", read(user, "/notifications").at("/items/0/type").asString());
        }
    }

    @Test void concurrentWorkersSendOnceAndRecheckPreferences() throws Exception {
        try (var a = new ApiSession(base); var b = new ApiSession(base)) {
            a.signUp();
            b.signUp();
            save(a, true);
            var path = save(b, true);
            engine.run();
            assertEquals(2, db.update("""
                    UPDATE commutewatch.notifications SET email_status='PENDING',next_attempt=created_at
                    WHERE email_status='DISABLED'
                    """));
            b.send("PATCH", path + "/status", "{\"active\":false}", 200);
            var sender = mock(EmailSender.class);
            when(sender.enabled()).thenReturn(true);
            var worker = new EmailDelivery(db, sender, clock);
            try (var executor = Executors.newFixedThreadPool(2)) {
                var one = executor.submit(worker::deliver);
                var two = executor.submit(worker::deliver);
                one.get();
                two.get();
            }
            verify(sender).send(anyString(), anyString());
            var item = read(a, "/notifications").at("/items/0");
            assertEquals("SENT", item.get("emailStatus").asString());
            assertFalse(item.get("sentAt").isNull());
            assertEquals("CANCELLED", read(b, "/notifications").at("/items/0/emailStatus").asString());
            assertEquals("STALE", read(b, path + "/status").get("freshness").asString());
        }
    }

    @Test void retriesFailedMailAtMostThreeTimesWithoutLosingInbox() throws Exception {
        try (var user = new ApiSession(base)) {
            user.signUp();
            save(user, true);
            engine.run();
            // Enable only the simulated dispatcher, never a real SMTP transport.
            assertEquals(1, db.update("""
                    UPDATE commutewatch.notifications SET email_status='PENDING',next_attempt=created_at
                    WHERE email_status='DISABLED'
                    """));
            var sender = mock(EmailSender.class);
            when(sender.enabled()).thenReturn(true);
            doThrow(new MailSendException("test failure")).when(sender).send(anyString(), anyString());
            var worker = new EmailDelivery(db, sender, clock);
            worker.deliver();
            worker.deliver();
            verify(sender, times(1)).send(anyString(), anyString());
            now.updateAndGet(t -> t.plusSeconds(61));
            worker.deliver();
            now.updateAndGet(t -> t.plusSeconds(301));
            worker.deliver();
            worker.deliver();
            verify(sender, times(3)).send(anyString(), anyString());
            var item = read(user, "/notifications").at("/items/0");
            assertEquals("FAILED", item.get("emailStatus").asString());
            assertTrue(item.get("sentAt").isNull());
        }
    }
}
