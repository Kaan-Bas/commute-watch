package com.commutewatch.disruptions;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public record Disruption(
        String id, Type type, String title, String description, boolean active, String phase,
        OffsetDateTime startTime, OffsetDateTime expectedEndTime, String expectedDuration,
        Integer impact, String additionalTravelTime, List<Section> sections, List<Period> periods,
        List<Transport> alternativeTransport, Instant retrievedAt) {

    public enum Type {
        DISRUPTION, MAINTENANCE, CALAMITY
    }

    public record Station(String code, String name, @com.fasterxml.jackson.annotation.JsonIgnore String uicCode) {
        public Station(String code, String name) {
            this(code, name, null);
        }
    }

    public record Section(List<Station> stations, String direction, List<Station> affectedStations,
                          String consequence, String severity) {}

    public record Period(OffsetDateTime startTime, OffsetDateTime endTime, String situation,
                         String additionalTravelTime, String alternativeTransport) {}

    public record Transport(OffsetDateTime startTime, OffsetDateTime endTime, String description,
                            List<BoardingPoint> boardingPoints) {}

    public record BoardingPoint(Station station, String description) {}
}
