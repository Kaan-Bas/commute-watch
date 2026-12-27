package com.commutewatch.planning.ns;

import java.net.URI;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import com.commutewatch.shared.TravelException;
import com.commutewatch.shared.TravelException.Reason;
import com.commutewatch.shared.ns.NsGateway;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;

class NsClientIT {

    private static final WireMockServer ns = new WireMockServer(wireMockConfig().dynamicPort());
    private static final String KEY = UUID.randomUUID().toString();
    private static NsGateway gateway;
    private static NsClient client;

    @BeforeAll
    static void start() {
        ns.start();
        gateway = createGateway(ns.baseUrl(), KEY, Duration.ofSeconds(3));
        client = new NsClient(gateway, new NsMapper(JsonMapper.builder().build()));
    }

    private static NsGateway createGateway(String url, String key, Duration timeout) {
        return new NsGateway(URI.create(url), key, Duration.ofSeconds(1), timeout);
    }

    @BeforeEach
    void resetServer() {
        ns.resetAll();
    }

    @AfterAll
    static void stop() {
        gateway.close();
        ns.stop();
    }

    @Test
    void sendsKeyOnlyInHeaderAndEscapesUserInput() {
        ns.stubFor(get(urlPathEqualTo("/nsapp-stations/v3"))
                .withHeader("Ocp-Apim-Subscription-Key", equalTo(KEY))
                .withQueryParam("countryCodes", equalTo("nl"))
                .withQueryParam("q", equalTo("Amsterdam & Zuid"))
                .willReturn(okJson("{\"payload\":[]}")));

        assertTrue(client.search("Amsterdam & Zuid").isEmpty());
        assertFalse(ns.getAllServeEvents().getFirst().getRequest().getUrl().contains(KEY));
    }

    @Test
    void sendsDepartureWithEncodedOffsetAndStationCodes() {
        ns.stubFor(get(urlPathEqualTo("/reisinformatie-api/api/v3/trips"))
                .withHeader("Ocp-Apim-Subscription-Key", equalTo(KEY))
                .withQueryParam("fromStation", equalTo("ASD"))
                .withQueryParam("toStation", equalTo("UT"))
                .withQueryParam("dateTime", equalTo("2026-12-28T08:00:00+01:00"))
                .withQueryParam("searchForArrival", equalTo("false"))
                .willReturn(ok().withHeader("Content-Type", "application/json").withBodyFile("ns/trips.json")));

        assertEquals(2, client.trips("ASD", "UT", OffsetDateTime.parse("2026-12-28T08:00+01:00")).size());
    }

    @ParameterizedTest
    @CsvSource({"400, REQUEST_REJECTED", "401, ACCESS_DENIED", "403, ACCESS_DENIED", "404, NOT_FOUND", "429, RATE_LIMITED",
            "419, UNAVAILABLE", "500, UNAVAILABLE", "503, UNAVAILABLE", "504, TIMEOUT", "204, INVALID_RESPONSE"})
    void discardsProviderErrorBodies(int status, Reason expected) {
        ns.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(status).withBody(KEY)));
        var failure = assertThrows(TravelException.class, () -> client.search("Amsterdam"));
        assertEquals(expected, failure.reason());
        assertFalse(failure.toString().contains(KEY));
        assertNull(failure.getCause());
        ns.verify(status == 503 ? 2 : 1, getRequestedFor(anyUrl()));
    }

    @Test
    void retriesOneTransientGatewayFailure() {
        ns.stubFor(get(anyUrl()).inScenario("recovery").whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(502)).willSetStateTo("recovered"));
        ns.stubFor(get(anyUrl()).inScenario("recovery").whenScenarioStateIs("recovered")
                .willReturn(okJson("{\"payload\":[]}")));
        assertTrue(client.search("Amsterdam").isEmpty());
        ns.verify(2, getRequestedFor(anyUrl()));
    }

    @Test
    void limitsFurtherCallsAfterRateLimit() {
        ns.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(429).withHeader("Retry-After", "60")));
        try (var limited = createGateway(ns.baseUrl(), KEY, Duration.ofSeconds(2))) {
            var failure = assertThrows(TravelException.class, () -> limited.get("/disruptions/v3"));
            assertEquals(60L, failure.retryAfterSeconds());
            var blocked = assertThrows(TravelException.class, () -> limited.get("/nsapp-stations/v3"));
            assertEquals(Reason.RATE_LIMITED, blocked.reason());
            assertTrue(blocked.retryAfterSeconds() > 0);
            ns.verify(1, getRequestedFor(anyUrl()));
        }
    }

    @Test
    void respectsHttpDateAcrossEndpointsOnServiceUnavailable() {
        var next = ZonedDateTime.now(ZoneOffset.UTC).plusMinutes(1).format(DateTimeFormatter.RFC_1123_DATE_TIME);
        ns.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(503).withHeader("Retry-After", next)));
        try (var paused = createGateway(ns.baseUrl(), KEY, Duration.ofSeconds(2))) {
            var failure = assertThrows(TravelException.class, () -> paused.get("/disruptions/v3"));
            assertTrue(failure.retryAfterSeconds() > 0 && failure.retryAfterSeconds() <= 60);
            var blocked = assertThrows(TravelException.class, () -> paused.get("/nsapp-stations/v3"));
            assertEquals(Reason.UNAVAILABLE, blocked.reason());
            ns.verify(1, getRequestedFor(anyUrl()));
        }
    }

    @Test
    void preventsRedirectsFromForwardingCredentials() {
        ns.stubFor(get(urlPathEqualTo("/nsapp-stations/v3")).willReturn(temporaryRedirect("/elsewhere")));
        assertEquals(Reason.INVALID_RESPONSE,
                assertThrows(TravelException.class, () -> client.search("Amsterdam")).reason());
        ns.verify(0, getRequestedFor(urlEqualTo("/elsewhere")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-json", "{}", "{\"payload\":[{}]}", "{\"payload\":null}"})
    void rejectsMalformedStationResponses(String body) {
        ns.stubFor(get(anyUrl()).willReturn(okJson(body)));
        assertEquals(Reason.INVALID_RESPONSE,
                assertThrows(TravelException.class, () -> client.search("Amsterdam")).reason());
    }

    @Test
    void refusesToSendCredentialsOverPlaintextOutsideLoopback() {
        assertThrows(IllegalArgumentException.class,
                () -> createGateway("http://gateway.example.org", KEY, Duration.ofSeconds(1)));
    }

    @Test
    void missingKeyDoesNotAttemptRemoteAccess() {
        try (var disabled = createGateway(ns.baseUrl(), "", Duration.ofSeconds(1))) {
            assertEquals(Reason.ACCESS_DENIED,
                    assertThrows(TravelException.class, () -> disabled.get("/nsapp-stations/v3")).reason());
            assertTrue(ns.getAllServeEvents().isEmpty());
        }
    }

    @Test
    void timesOutSlowResponses() {
        ns.stubFor(get(anyUrl()).willReturn(okJson("{\"payload\":[]}").withFixedDelay(900)));
        try (var impatient = createGateway(ns.baseUrl(), KEY, Duration.ofMillis(150))) {
            assertEquals(Reason.TIMEOUT,
                    assertThrows(TravelException.class, () -> impatient.get("/nsapp-stations/v3")).reason());
        }
    }

    @Test
    void mapsConnectionFailures() {
        ns.stubFor(get(anyUrl()).willReturn(aResponse()
                .withFault(com.github.tomakehurst.wiremock.http.Fault.EMPTY_RESPONSE)));
        assertEquals(Reason.UNAVAILABLE,
                assertThrows(TravelException.class, () -> client.search("Amsterdam")).reason());
    }
}
