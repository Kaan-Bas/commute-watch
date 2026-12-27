package com.commutewatch.planning;

import java.time.OffsetDateTime;
import java.util.List;

public record Trip(Long plannedDurationMinutes, Long updatedDurationMinutes, Integer transfers,
                   Boolean cancelled, List<Leg> legs) {

    public record Leg(Stop departure, Stop arrival, String trainType, Boolean cancelled,
                      Boolean partiallyCancelled) {
    }

    public record Stop(String stationCode, String stationName, OffsetDateTime plannedTime,
                       OffsetDateTime updatedTime, Long delaySeconds, String plannedPlatform,
                       String updatedPlatform) {
    }
}
