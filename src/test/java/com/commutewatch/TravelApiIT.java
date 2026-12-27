package com.commutewatch;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;

class TravelApiIT {

    private static final String SEARCH = "/stations?query=Amsterdam";
    private static final String TRIPS = "/trips?from=ASD&to=UT&departureTime=2026-12-28T08:00:00%2B01:00";
    private static final String KEY = UUID.randomUUID().toString();
    private static final WireMockServer ns = new WireMockServer(wireMockConfig().dynamicPort());
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private static ConfigurableApplicationContext app;
    private static String baseUrl;
    private static final RestClient http = RestClient.create();

    @BeforeAll
    static void start() {
        postgres.start();
        ns.start();
        app = new SpringApplicationBuilder(CommuteWatchApplication.class)
                .profiles("test")
                .properties(Map.of(
                        "test.database.url", postgres.getJdbcUrl(),
                        "test.database.username", postgres.getUsername(),
                        "test.database.password", postgres.getPassword()))
                .run("--ns.base-url=" + ns.baseUrl(), "--ns.api-key=" + KEY, "--ns.read-timeout=750ms");
        baseUrl = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port") + "/api/v1";
    }

    @BeforeEach
    void resetServer() {
        ns.resetAll();
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
        ns.stop();
        postgres.stop();
    }

    @Test
    void returnsNormalizedStationResultsAndExplicitNulls() {
        ns.stubFor(get(urlPathEqualTo("/nsapp-stations/v3")).withQueryParam("q", equalTo("Amsterdam"))
                .willReturn(ok().withHeader("Content-Type", "application/json").withBodyFile("ns/stations.json")));
        var stations = request(SEARCH);
        assertEquals(2, stations.size());
        assertEquals("Amsterdam Centraal", stations.get(0).get("name").asString());
        assertEquals("ASD", stations.get(0).get("code").asString());
        assertTrue(stations.get(1).get("latitude").isNull());
        assertFalse(stations.get(0).has("id"));
    }

    @Test
    void returnsEmptyListForNoSearchResults() {
        ns.stubFor(get(anyUrl()).willReturn(okJson("{\"payload\":[]}")));
        assertTrue(request(SEARCH).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"%2B", "+"})
    void returnsNormalizedTripLegsWithAmsterdamOffsets(String plus) {
        ns.stubFor(get(urlPathEqualTo("/reisinformatie-api/api/v3/trips"))
                .withQueryParam("dateTime", equalTo("2026-12-28T08:00:00+01:00"))
                .willReturn(ok().withHeader("Content-Type", "application/json").withBodyFile("ns/trips.json")));
        var trips = request(TRIPS.replace("%2B", plus));
        var leg = trips.get(0).get("legs").get(0);
        assertEquals("ASD", leg.get("departure").get("stationCode").asString());
        assertEquals("UT", leg.get("arrival").get("stationCode").asString());
        assertEquals("2026-12-28T08:06:00+01:00", leg.get("departure").get("updatedTime").asString());
        assertEquals(180, leg.get("arrival").get("delaySeconds").asInt());
        assertTrue(trips.get(1).get("cancelled").asBoolean());
        assertFalse(leg.has("product"));
        assertFalse(trips.get(0).has("uid"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/stations", "/stations?query=%20%20", "/stations?query=A",
            "/trips?from=ASD&to=UT", "/trips?from=asd&to=ASD&departureTime=2026-12-28T07:00Z",
            "/trips?from=ASD&to=U1&departureTime=2026-12-28T07:00Z",
            "/trips?from=ASD&to=UT&departureTime=2026-12-28T08:00"})
    void rejectsBadRequestsBeforeContactingNs(String path) {
        problem(path, 400);
        assertTrue(ns.getAllServeEvents().isEmpty());
    }

    @Test
    void distinguishesNoOptionsFromUnknownStation() {
        ns.stubFor(get(urlPathEqualTo("/reisinformatie-api/api/v3/trips"))
                .willReturn(okJson("{\"source\":\"HARP\",\"trips\":[]}")));
        ns.stubFor(get(urlEqualTo("/nsapp-stations/v3?countryCodes=nl")).willReturn(okJson("""
                {"payload":[
                  {"id":{"code":"ASD"},"names":{"long":"Amsterdam Centraal"},"country":"NL"},
                  {"id":{"code":"UT"},"names":{"long":"Utrecht Centraal"},"country":"NL"}
                ]}
                """)));
        assertEquals("NO_TRIPS", problem(TRIPS, 404).get("code").asString());
        assertEquals("UNKNOWN_STATION", problem(TRIPS.replace("to=UT", "to=ZZZ"), 404).get("code").asString());
    }

    @ParameterizedTest
    @CsvSource({"401,503,ACCESS_DENIED", "403,503,ACCESS_DENIED", "429,429,RATE_LIMITED",
            "500,503,UNAVAILABLE", "200,502,INVALID_RESPONSE"})
    void reportsProviderErrorsWithoutEchoingTheUpstreamBody(int upstream, int status, String code) {
        ns.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(upstream).withBody("sensitive " + KEY)));
        assertEquals(code, problem(TRIPS, status).get("code").asString());
    }

    @Test
    void reportsTimeout() {
        ns.stubFor(get(anyUrl()).willReturn(okJson("{\"payload\":[]}").withFixedDelay(1800)));
        assertEquals("TIMEOUT", problem(SEARCH, 504).get("code").asString());
    }

    @Test
    void filtersDisruptionsAndLooksUpByIdUsingOneFeedRequestPerCall() {
        ns.stubFor(get(urlEqualTo("/disruptions/v3"))
                .withHeader("Ocp-Apim-Subscription-Key", equalTo(KEY))
                .willReturn(ok().withHeader("Content-Type", "application/json")
                        .withBodyFile("ns/disruptions.json")));
        var all = request("/disruptions");
        assertEquals(3, all.size());
        assertFalse(all.get(2).has("topic"));
        assertTrue(all.get(2).get("expectedEndTime").isNull());
        assertTrue(all.get(2).hasNonNull("retrievedAt"));

        var active = request("/disruptions?station=ledn&active=true&type=disruption");
        assertEquals(1, active.size());
        assertTrue(active.get(0).get("active").asBoolean());
        assertEquals("900001", active.get(0).get("id").asString());
        assertEquals(1, request("/disruptions?active=false").size());
        assertTrue(request("/disruptions?type=CALAMITY&station=UT").isEmpty());
        assertEquals("MAINTENANCE", request("/disruptions/900002").get("type").asString());
        assertEquals("DISRUPTION_NOT_FOUND", problem("/disruptions/999", 404).get("code").asString());
        ns.verify(6, getRequestedFor(urlEqualTo("/disruptions/v3")));
    }

    @Test
    void typedLookupCallsNsDirectlyAndChecksIdentity() {
        ns.stubFor(get(urlPathMatching("/disruptions/v3/maintenance/.*"))
                .withHeader("Ocp-Apim-Subscription-Key", equalTo(KEY))
                .willReturn(okJson("""
                        {"id":"123","type":"MAINTENANCE","isActive":false,"title":"Utrecht - Leiden"}
                        """)));
        var detail = request("/disruptions/123?type=MAINTENANCE");
        assertEquals("123", detail.get("id").asString());
        assertTrue(detail.get("description").isNull());
        assertFalse(detail.get("active").asBoolean());
        assertEquals("INVALID_RESPONSE", problem("/disruptions/456?type=maintenance", 502).get("code").asString());
        ns.verify(0, getRequestedFor(urlEqualTo("/disruptions/v3")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?active=1", "?active=", "?type=other", "?station=UT1", "?station=",
            "/123?type=unknown", "/bad!", "/123.4"})
    void rejectsInvalidDisruptionRequestsLocally(String suffix) {
        problem("/disruptions" + suffix, 400);
        assertTrue(ns.getAllServeEvents().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"401,503,ACCESS_DENIED", "403,503,ACCESS_DENIED", "404,404,DISRUPTION_NOT_FOUND",
            "429,429,RATE_LIMITED", "500,503,UNAVAILABLE", "200,502,INVALID_RESPONSE"})
    void handlesDisruptionErrorsWithoutLeakingProviderData(int upstream, int status, String code) {
        ns.stubFor(get(urlEqualTo("/disruptions/v3/disruption/123"))
                .willReturn(aResponse().withStatus(upstream).withBody("sensitive " + KEY)));
        assertEquals(code, problem("/disruptions/123?type=disruption", status).get("code").asString());
        ns.verify(1, getRequestedFor(anyUrl()));
    }

    @Test
    void forwardsRetryAfterWithoutRetryingUnavailableProvider() {
        ns.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(503)
                .withHeader("Retry-After", "0").withBody(KEY)));
        var error = assertThrows(RestClientResponseException.class, () -> request("/disruptions"));
        assertEquals(503, error.getStatusCode().value());
        assertEquals("0", error.getResponseHeaders().getFirst("Retry-After"));
        assertFalse(error.getResponseBodyAsString().contains(KEY));
        ns.verify(1, getRequestedFor(anyUrl()));
    }

    @Test
    void resolvesRealGatewayBadStationResponseViaDirectory() {
        ns.stubFor(get(urlPathEqualTo("/reisinformatie-api/api/v3/trips"))
                .willReturn(badRequest().withBody("{\"code\":400}")));
        ns.stubFor(get(urlEqualTo("/nsapp-stations/v3?countryCodes=nl"))
                .willReturn(okJson("""
                        {"payload":[{"id":{"code":"ASD"},"country":"NL","names":{"long":"Amsterdam Centraal"}}]}
                        """)));
        assertEquals("UNKNOWN_STATION", problem(TRIPS.replace("to=UT", "to=ZZZZZZ"), 404).get("code").asString());
    }

    @Test
    void authenticatesAndRotatesSessionAndCsrfWithoutAcceptingRoleInput() throws Exception {
        try (var user = new ApiSession(baseUrl)) {
            user.send("GET", "/users/me", "", 401);
            user.send("GET", "/commutes", "", 401);
            user.send("POST", "/auth/register", user.registration(), 403);
            user.send("POST", "/auth/login", user.login(), 403);
            user.token();
            var registered = user.send("POST", "/auth/register", user.registration(), 201);
            assertEquals("USER", registered.get("role").asString());
            assertEquals(user.email, registered.get("email").asString());
            user.send("POST", "/auth/register", user.registration().replace(user.email.toUpperCase(), user.email), 409);
            user.send("POST", "/auth/login", user.login().replace(user.password, UUID.randomUUID().toString()), 401);
            String before = user.sessionId();
            user.send("POST", "/auth/login", user.login(), 204);
            assertFalse(before.equals(user.sessionId()));
            user.send("POST", "/auth/logout", "", 403);
            user.token();
            var me = user.send("GET", "/users/me", "", 200);
            assertEquals(registered.get("id"), me.get("id"));
            user.send("PATCH", "/users/me", "{\"firstName\":\"  \"}", 400);
            var updated = user.send("PATCH", "/users/me", """
                    {"firstName":"Lina","role":"ADMIN","email":" New-%s "}
                    """.formatted(user.email), 200);
            assertEquals("Lina", updated.get("firstName").asString());
            assertEquals("USER", updated.get("role").asString());
            assertEquals("new-" + user.email, updated.get("email").asString());
            user.send("POST", "/auth/logout", "", 204);
            user.send("GET", "/users/me", "", 401);
        }
    }

    @Test
    void rejectsInvalidRegistrationAndDisabledAccounts() throws Exception {
        try (var user = new ApiSession(baseUrl)) {
            user.token();
            user.send("POST", "/auth/register", user.registration().replace(user.password, "short"), 400);
            user.send("POST", "/auth/register", user.registration().replace("@", ""), 400);
            user.send("POST", "/auth/register", user.registration().replace("Jane", " "), 400);
            user.send("POST", "/auth/register", user.registration(), 201);
            var jdbc = app.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
            String hash = jdbc.queryForObject("SELECT password_hash FROM commutewatch.users WHERE email=?",
                    String.class, user.email);
            assertTrue(app.getBean(org.springframework.security.crypto.password.PasswordEncoder.class)
                    .matches(user.password, hash));
            jdbc.update("UPDATE commutewatch.users SET role='ADMIN' WHERE email=?", user.email);
            user.send("POST", "/auth/login", user.login(), 204);
            user.token();
            assertEquals("ADMIN", user.send("GET", "/users/me", "", 200).get("role").asString());
            jdbc.update("UPDATE commutewatch.users SET status='DISABLED' WHERE email=?", user.email);
            user.send("GET", "/commutes", "", 403);
            user.send("POST", "/auth/logout", "", 204);
            user.token();
            user.send("POST", "/auth/login", user.login(), 401);
        }
    }

    private static final String COMMUTE = """
            {"name":"Morning","originCode":"asd","destinationCode":"ASDZ","active":true,
             "delayThresholdMinutes":5,"schedule":{"preferredTime":"08:15","basis":"DEPARTURE",
             "days":["MONDAY","WEDNESDAY"],"minutesBefore":45,"minutesAfter":15,"enabled":true}}
            """;
    private static final String PREFERENCES = """
            {"delays":true,"cancellations":true,"disruptions":true,"weather":false,
             "inApp":true,"email":false,"delayThresholdMinutes":9}
            """;

    private void directory() {
        ns.stubFor(get(urlEqualTo("/nsapp-stations/v3?countryCodes=nl"))
                .willReturn(ok().withHeader("Content-Type", "application/json").withBodyFile("ns/stations.json")));
    }

    @Test
    void managesCommuteScheduleStatusAndPreferences() throws Exception {
        directory();
        try (var user = new ApiSession(baseUrl)) {
            user.signUp();
            var created = user.send("POST", "/commutes", COMMUTE, 201);
            var path = "/commutes/" + created.get("id").asString();
            var stored = user.send("GET", path, "", 200);
            assertEquals("ASD", stored.get("origin").get("code").asString());
            assertEquals("8400058", stored.get("origin").get("uicCode").asString());
            assertEquals(52.378887, stored.get("origin").get("latitude").asDouble());
            assertTrue(stored.get("destination").get("latitude").isNull());
            assertEquals(2, stored.get("schedule").get("days").size());
            assertFalse(stored.get("schedule").has("windowValid"));
            assertFalse(stored.has("owner"));
            assertFalse(user.send("GET", path + "/preferences", "", 200).get("email").asBoolean());
            user.send("PUT", path + "/preferences", PREFERENCES, 200);
            assertTrue(user.send("GET", path + "/preferences", "", 200).get("inApp").asBoolean());
            assertEquals(9, user.send("GET", path, "", 200).get("delayThresholdMinutes").asInt());
            var replacement = COMMUTE.replace("Morning", "Office").replace("DEPARTURE", "ARRIVAL")
                    .replace("\"enabled\":true", "\"enabled\":false");
            user.send("PUT", path, replacement, 200);
            var edited = user.send("GET", path, "", 200);
            assertEquals("Office", edited.get("name").asString());
            assertEquals("ARRIVAL", edited.get("schedule").get("basis").asString());
            assertFalse(edited.get("schedule").get("enabled").asBoolean());
            assertTrue(user.send("GET", path + "/preferences", "", 200).get("delays").asBoolean());
            assertFalse(user.send("PATCH", path + "/status", "{\"active\":false}", 200).get("active").asBoolean());
            user.send("POST", "/commutes", COMMUTE, 201);
            var page = user.send("GET", "/commutes?page=1&size=1", "", 200);
            assertEquals(2, page.get("totalElements").asInt());
            assertEquals(1, page.get("items").size());
            assertEquals(1, user.send("GET", "/commutes?active=false", "", 200).get("totalElements").asInt());
            assertTrue(user.send("PATCH", path + "/status", "{\"active\":true}", 200).get("active").asBoolean());

            var jdbc = app.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
            for (String invalid : java.util.List.of("delay_threshold_minutes=-1", "travel_days=0",
                    "origin_code=destination_code", "minutes_before=0, minutes_after=0")) {
                assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                        jdbc.update("UPDATE commutewatch.commutes SET " + invalid + " WHERE id=?",
                                UUID.fromString(created.get("id").asString())));
            }
            user.send("DELETE", path, "", 204);
            user.send("GET", path, "", 404);
            user.send("GET", path + "/preferences", "", 404);
        }
    }

    @Test
    void preventsCrossAccountReadsAndWritesIncludingSchedulesAndPreferences() throws Exception {
        directory();
        try (var a = new ApiSession(baseUrl); var b = new ApiSession(baseUrl)) {
            a.signUp();
            b.signUp();
            var other = b.send("GET", "/users/me", "", 200);
            var spoof = COMMUTE.replace("\"name\":", "\"ownerId\":" + other.get("id") + ",\"name\":");
            var created = a.send("POST", "/commutes", spoof, 201);
            var path = "/commutes/" + created.get("id").asString();
            assertTrue(b.send("GET", "/commutes", "", 200).get("items").isEmpty());
            b.send("GET", path, "", 404);
            b.send("PUT", path, COMMUTE, 404);
            b.send("PATCH", path + "/status", "{\"active\":false}", 404);
            b.send("GET", path + "/preferences", "", 404);
            b.send("PUT", path + "/preferences", PREFERENCES, 404);
            b.send("DELETE", path, "", 404);
            assertTrue(a.send("GET", path, "", 200).get("active").asBoolean());
            a.send("PATCH", "/users/me", "{\"email\":\"" + b.email + "\"}", 409);
            ns.verify(1, getRequestedFor(anyUrl()));
        }
    }

    @Test
    void validatesCommuteAndPreferenceBoundaries() throws Exception {
        directory();
        try (var user = new ApiSession(baseUrl)) {
            user.signUp();
            for (var body : java.util.List.of(
                    COMMUTE.replace("ASDZ", "ASD"), COMMUTE.replace("08:15", "26:30"),
                    COMMUTE.replace("08:15", "08:15:12"), COMMUTE.replace("45", "-1"),
                    COMMUTE.replace("45", "721"), COMMUTE.replace(":45", ":0").replace(":15,", ":0,"),
                    COMMUTE.replace("Minutes\":5", "Minutes\":-1"),
                    COMMUTE.replace("[\"MONDAY\",\"WEDNESDAY\"]", "[]"),
                    COMMUTE.replace("MONDAY", "NEVER"), COMMUTE.replace("DEPARTURE", "UNKNOWN"))) {
                user.send("POST", "/commutes", body, 400);
            }
            user.send("GET", "/commutes?page=-1", "", 400);
            user.send("GET", "/commutes?size=101", "", 400);
            assertTrue(ns.getAllServeEvents().isEmpty());
            user.send("POST", "/commutes", COMMUTE.replace("ASDZ", "ZZZ"), 404);
            var id = user.send("POST", "/commutes", COMMUTE, 201).get("id").asString();
            user.send("PUT", "/commutes/" + id + "/preferences", PREFERENCES.replace("9", "-1"), 400);
            user.send("PUT", "/commutes/" + id + "/preferences", "{}", 400);
        }
    }

    private JsonNode request(String path) {
        return http.get().uri(URI.create(baseUrl + path)).retrieve().body(JsonNode.class);
    }

    private JsonNode problem(String path, int status) {
        var error = assertThrows(RestClientResponseException.class, () -> request(path));
        assertEquals(status, error.getStatusCode().value(), error.getResponseBodyAsString());
        assertEquals(MediaType.APPLICATION_PROBLEM_JSON, error.getResponseHeaders().getContentType());
        assertFalse(error.getResponseBodyAsString().contains(KEY));
        assertFalse(error.getResponseBodyAsString().contains("sensitive"));
        return error.getResponseBodyAs(JsonNode.class);
    }
}
