package com.commutewatch.weather;

import java.time.Instant;

public record Forecast(State state, Instant hourEnding, Instant retrievedAt, Double temperatureC,
                       Double precipitationMm, Double precipitationProbabilityPercent,
                       Double windKmh, Double gustsKmh) {
    public enum State { AVAILABLE, PARTIAL, NO_COORDINATES, NO_TIME, UNAVAILABLE, RATE_LIMITED, TIMEOUT, INVALID }

    public static Forecast missing(State state, Instant hour) {
        return new Forecast(state, hour, null, null, null, null, null, null);
    }
}
