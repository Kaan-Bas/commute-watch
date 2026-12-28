package com.commutewatch.monitoring;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.commutewatch.commutes.CommuteDto.View;
import com.commutewatch.commutes.Schedule;
import com.commutewatch.planning.Trip;

import static com.commutewatch.monitoring.Assessment.Journey;

final class ConnectionSelector {

    record Selection(Trip trip, Journey journey, Instant alternative, boolean noOptions) {}

    static Selection select(View commute, Instant target, Instant now, List<Trip> trips) {
        if (trips == null || trips.isEmpty()) return new Selection(null, null, null, trips != null);
        boolean arrival = commute.schedule().basis() == Schedule.Basis.ARRIVAL;
        var valid = trips.stream().filter(t -> matches(commute, t)).toList();
        var chosen = valid.stream().filter(t -> {
            if (t.service() == Trip.Service.IMPOSSIBLE_TRANSFER) return false;
            Instant anchor = arrival ? end(t).plannedTime().toInstant() : start(t).plannedTime().toInstant();
            long seconds = Duration.between(target, anchor).getSeconds();
            return Math.abs(seconds) <= 3600 && (arrival ? seconds <= 0 : seconds >= 0);
        }).min(Comparator.comparingLong(t -> Math.abs(Duration.between(target,
                (arrival ? end(t) : start(t)).plannedTime().toInstant()).getSeconds()))).orElse(null);
        if (chosen == null) return new Selection(null, null, null, valid.size() == trips.size());

        var journey = journey(commute, chosen);
        Instant alternative = valid.stream().filter(t -> t != chosen && t.service() == Trip.Service.AVAILABLE
                        && Boolean.FALSE.equals(cancelled(t)))
                .map(t -> Objects.requireNonNullElse(start(t).updatedTime(), start(t).plannedTime()).toInstant())
                .filter(time -> time.isAfter(now) && time.isBefore(journey.plannedDeparture().plusSeconds(3600)))
                .min(Instant::compareTo).orElse(null);
        return new Selection(chosen, journey, alternative, false);
    }

    static List<Journey> upcoming(View commute, Instant target, List<Trip> trips) {
        if (trips == null) return List.of();
        return trips.stream().filter(t -> matches(commute, t) && t.service() != Trip.Service.IMPOSSIBLE_TRANSFER)
                .map(t -> journey(commute, t)).filter(j -> !j.plannedDeparture().isBefore(target))
                .sorted(Comparator.comparing(Journey::plannedDeparture)).limit(3).toList();
    }

    private static Journey journey(View commute, Trip chosen) {
        var dep = start(chosen);
        var dest = end(chosen);
        String key = commute.origin().code() + "-" + commute.destination().code() + "-" + dep.plannedTime().toInstant();
        var delay = java.util.stream.Stream.of(dep.delaySeconds(), dest.delaySeconds())
                .filter(Objects::nonNull).max(Long::compareTo).map(seconds -> seconds / 60.0).orElse(null);
        boolean timetableOnly = Boolean.FALSE.equals(chosen.realtime());
        return new Journey(key, dep.plannedTime().toInstant(), dest.plannedTime().toInstant(),
                timetableOnly ? null : instant(dep.updatedTime()), timetableOnly ? null : instant(dest.updatedTime()),
                timetableOnly ? null : delay, cancelled(chosen));
    }

    private static boolean matches(View c, Trip t) {
        return !t.legs().isEmpty() && c.origin().code().equals(start(t).stationCode())
                && c.destination().code().equals(end(t).stationCode())
                && start(t).plannedTime() != null && end(t).plannedTime() != null;
    }

    private static Boolean cancelled(Trip t) {
        if (Boolean.TRUE.equals(t.cancelled()) || t.legs().stream().anyMatch(l ->
                Boolean.TRUE.equals(l.cancelled()) || Boolean.TRUE.equals(l.partiallyCancelled()))) return true;
        return t.service() == Trip.Service.UNCERTAIN ? null : t.cancelled();
    }

    private static Trip.Stop start(Trip t) { return t.legs().getFirst().departure(); }
    private static Trip.Stop end(Trip t) { return t.legs().getLast().arrival(); }
    private static Instant instant(OffsetDateTime time) { return time == null ? null : time.toInstant(); }
}
