package com.commutewatch.commutes;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

class MonitoringPolicyTest {

    private final MonitoringPolicy policy = new MonitoringPolicy();

    private Schedule schedule(DayOfWeek day, String time) {
        return new Schedule(LocalTime.parse(time), Schedule.Basis.DEPARTURE, Set.of(day), 15, 15, true);
    }

    @Test
    void includesStartExcludesEndAndHonorsBothSwitches() {
        var monday = schedule(MONDAY, "08:00");
        var start = Instant.parse("2026-12-28T06:45:00Z");
        assertFalse(policy.shouldMonitor(true, monday, start.minusSeconds(1)));
        assertTrue(policy.shouldMonitor(true, monday, start));
        assertFalse(policy.shouldMonitor(true, monday, start.plusSeconds(1800)));
        assertFalse(policy.shouldMonitor(true, monday, start.plusSeconds(86400)));
        assertFalse(policy.shouldMonitor(false, monday, start));
        var disabled = new Schedule(LocalTime.of(8, 0), Schedule.Basis.ARRIVAL, Set.of(MONDAY), 15, 15, false);
        assertFalse(policy.shouldMonitor(true, disabled, start));
    }

    @Test
    void examinesBothSidesOfMidnightAndWeekBoundary() {
        assertTrue(policy.shouldMonitor(true, schedule(MONDAY, "00:05"), Instant.parse("2026-12-27T22:55:00Z")));
        assertTrue(policy.shouldMonitor(true, schedule(SUNDAY, "23:55"), Instant.parse("2026-12-27T23:05:00Z")));
    }

    @Test
    void shiftsMissingSpringTimeForwardAndMeasuresElapsedMinutes() {
        assertTrue(policy.shouldMonitor(true, schedule(SUNDAY, "02:30"), Instant.parse("2026-03-29T01:30:00Z")));
        assertTrue(policy.shouldMonitor(true, schedule(SUNDAY, "03:05"), Instant.parse("2026-03-29T00:55:00Z")));
    }

    @Test
    void usesEarlierOffsetForRepeatedAutumnTime() {
        var repeated = schedule(SUNDAY, "02:30");
        assertTrue(policy.shouldMonitor(true, repeated, Instant.parse("2026-10-25T00:30:00Z")));
        assertFalse(policy.shouldMonitor(true, repeated, Instant.parse("2026-10-25T01:30:00Z")));
    }
}
