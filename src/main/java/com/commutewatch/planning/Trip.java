package com.commutewatch.planning;

import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record Trip(Long plannedDurationMinutes, Long updatedDurationMinutes, Integer transfers,
                   Boolean cancelled, List<Leg> legs, @JsonIgnore Boolean realtime, @JsonIgnore Service service) {

    public enum Service { AVAILABLE, CANCELLED, IMPOSSIBLE_TRANSFER, UNCERTAIN, DISRUPTED, MAINTENANCE }

    public record Leg(Stop departure, Stop arrival, String trainType, Boolean cancelled,
                      Boolean partiallyCancelled, @JsonIgnore List<String> stopUics) {
    }

    public record Stop(String stationCode, String stationName, OffsetDateTime plannedTime,
                       OffsetDateTime updatedTime, Long delaySeconds, String plannedPlatform,
                       String updatedPlatform) {
    }
}
