package com.commutewatch.commutes;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;

@Service
public class MonitoringPolicy {

    private static final ZoneId AMSTERDAM = ZoneId.of("Europe/Amsterdam");

    public boolean shouldMonitor(boolean active, Schedule schedule, Instant now) {
        return active && target(schedule, now) != null;
    }

    public Instant target(Schedule schedule, Instant now) {
        if (!schedule.enabled()) return null;
        var today = now.atZone(AMSTERDAM).toLocalDate();
        // Windows extend at most twelve hours in either direction across midnight.
        for (int offset = -1; offset <= 1; offset++) {
            var day = today.plusDays(offset);
            if (!schedule.days().contains(day.getDayOfWeek())) continue;

            // Shift through a spring gap and choose the first occurrence in an autumn overlap.
            var target = day.atTime(schedule.preferredTime()).atZone(AMSTERDAM).toInstant();
            var start = target.minus(schedule.minutesBefore(), ChronoUnit.MINUTES);
            var end = target.plus(schedule.minutesAfter(), ChronoUnit.MINUTES);
            if (!now.isBefore(start) && now.isBefore(end)) return target;
        }
        return null;
    }
}
