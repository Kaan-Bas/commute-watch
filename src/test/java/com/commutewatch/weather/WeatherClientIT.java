package com.commutewatch.weather;

import java.time.*;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;

class WeatherClientIT {
    private final WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());
    private final Instant hour = Instant.parse("2026-10-25T01:00:00Z");
    private WeatherClient client;

    @BeforeEach void start() {
        server.start();
        client = new WeatherClient(server.baseUrl(), Duration.ofSeconds(1), Duration.ofMillis(500),
                Clock.fixed(hour, ZoneOffset.UTC), JsonMapper.builder().build());
    }

    @AfterEach void stop() {
        client.close();
        server.stop();
    }

    @Test void selectsExactUtcHourAcrossClockChange() {
        server.stubFor(get(urlPathEqualTo("/v1/forecast")).withQueryParam("timeformat", equalTo("unixtime"))
                .withQueryParam("latitude", equalTo("52.3")).withQueryParam("start_date", equalTo("2026-10-25"))
                .willReturn(okJson("""
                        {"hourly":{"time":[%d,%d],"temperature_2m":[11,12],"precipitation":[0,6],
                        "precipitation_probability":[0,80],"wind_speed_10m":[5,50],"wind_gusts_10m":[8,85]}}
                        """.formatted(hour.minusSeconds(3600).getEpochSecond(), hour.getEpochSecond()))));
        assertEquals(new Forecast(Forecast.State.AVAILABLE, hour, hour, 12d, 6d, 80d, 50d, 85d),
                client.forecast(52.3, 4.9, hour));
    }

    @Test void handlesMissingAndInvalidValues() {
        assertEquals(Forecast.State.NO_COORDINATES, client.forecast(null, 4d, hour).state());
        assertTrue(server.getAllServeEvents().isEmpty());
        server.stubFor(get(anyUrl()).willReturn(okJson("{\"hourly\":{\"time\":[" + hour.getEpochSecond()
                + "],\"temperature_2m\":[2]}}")));
        var partial = client.forecast(52d, 4d, hour);
        assertEquals(Forecast.State.PARTIAL, partial.state());
        assertNull(partial.precipitationMm());
        server.stubFor(get(anyUrl()).willReturn(okJson("broken")));
        assertEquals(Forecast.State.INVALID, client.forecast(52d, 4d, hour).state());
    }

    @Test void timeoutAndRateLimitDoNotInventWeather() {
        server.stubFor(get(anyUrl()).willReturn(okJson("{}").withFixedDelay(900)));
        assertEquals(Forecast.State.TIMEOUT, client.forecast(52d, 4d, hour).state());
        server.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(429).withHeader("Retry-After","30")));
        assertEquals(Forecast.State.RATE_LIMITED, client.forecast(52d, 4d, hour).state());
        assertEquals(Forecast.State.RATE_LIMITED, client.forecast(53d, 4d, hour).state());
        server.verify(2, getRequestedFor(anyUrl()));
    }
}
