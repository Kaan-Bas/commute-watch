package com.commutewatch.monitoring;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import com.commutewatch.weather.Forecast;

public record Assessment(Instant observedAt, Instant targetTime, Journey journey, Condition condition, Details details) {
    boolean staleAt(Instant now, Duration lifetime) {
        Instant cutoff = now.minus(lifetime);
        return !observedAt.isAfter(cutoff)
                || expired(details.tripsRetrievedAt(), cutoff)
                || expired(details.disruptionsRetrievedAt(), cutoff)
                || expired(details.weather().origin().retrievedAt(), cutoff)
                || expired(details.weather().destination().retrievedAt(), cutoff);
    }

    private static boolean expired(Instant retrievedAt, Instant cutoff) {
        return retrievedAt != null && !retrievedAt.isAfter(cutoff);
    }

    public enum Condition { NORMAL, WARNING, SEVERE, UNKNOWN }
    public enum Source { OPTIONS, DELAY, CANCELLATION, RAIL, ORIGIN_RAIN, ORIGIN_WIND, DESTINATION_RAIN, DESTINATION_WIND }
    public enum Type { DELAY, CANCELLATION, DISRUPTION, MAINTENANCE, RAIN, WIND, NO_OPTIONS }

    public record Journey(String key, Instant plannedDeparture, Instant plannedArrival,
                          Instant estimatedDeparture, Instant estimatedArrival,
                          Double delayMinutes, Boolean cancelled) {}

    public record Warning(String key, Source source, Type type, Condition severity,
                          String title, String description, String externalReference) {}

    public record Weather(Forecast origin, Forecast destination) {}

    public record Details(String origin, String destination, Instant tripsRetrievedAt, Instant disruptionsRetrievedAt,
                          Weather weather, List<Warning> warnings, List<String> recommendations,
                          List<String> limitations, Set<Source> reliableSources) {}
}
