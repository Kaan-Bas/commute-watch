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
