package com.commutewatch.monitoring;

import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.BiFunction;

import com.commutewatch.commutes.*;
import com.commutewatch.commutes.CommuteDto.View;
import com.commutewatch.disruptions.Disruption;
import com.commutewatch.disruptions.ns.DisruptionClient;
import com.commutewatch.planning.Station;
import com.commutewatch.planning.Trip;
import com.commutewatch.planning.ns.NsClient;
import com.commutewatch.shared.TravelException;
import com.commutewatch.weather.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class MonitoringEngine {

    private static final UUID FIRST = new UUID(0, 0);
    private final MonitoringCandidates candidates;
    private final MonitoringPolicy policy;
    private final JdbcTemplate db;
    private final ObservationWriter writer;
    private final NsClient ns;
    private final DisruptionClient rail;
    private final WeatherClient weather;
    private final TravelRules rules;
    private final Clock clock;
    private final Duration interval;
    private final Duration staleAfter;
    private final int batchSize;

    MonitoringEngine(MonitoringCandidates candidates, MonitoringPolicy policy, JdbcTemplate db,
                     ObservationWriter writer, NsClient ns, DisruptionClient rail, WeatherClient weather,
                     TravelRules rules, Clock clock, @Value("${monitor.interval}") Duration interval,
                     @Value("${monitor.stale-after}") Duration staleAfter,
                     @Value("${monitor.batch-size}") int batchSize) {
        this.candidates = candidates;
        this.policy = policy;
        this.db = db;
        this.writer = writer;
        this.ns = ns;
        this.rail = rail;
        this.weather = weather;
        this.rules = rules;
        this.clock = clock;
        this.interval = interval;
        this.staleAfter = staleAfter;
        if (!staleAfter.isPositive()) throw new IllegalArgumentException("Invalid monitoring freshness duration");
        this.batchSize = batchSize;
        if (batchSize < 1 || batchSize > 100 || interval.compareTo(Duration.ofSeconds(10)) < 0) {
            throw new IllegalArgumentException("Invalid monitoring batch or interval");
        }
    }

    public void run() {
        Instant now = clock.instant();
        UUID run = UUID.randomUUID();
        var cursor = db.query("""
                UPDATE commutewatch.monitor_lease SET token=?, locked_until=clock_timestamp()+interval '3 minutes',
                    next_run=? WHERE locked_until <= clock_timestamp() AND next_run <= ? RETURNING cursor_id
                """, (rs, i) -> rs.getObject(1, UUID.class), run, Timestamp.from(now.plus(interval)), Timestamp.from(now));
        if (cursor.isEmpty()) return;
        UUID last = cursor.getFirst();
        try {
            var batch = new Batch();
            int scanned = 0, processed = 0;
            int limit = batchSize * 20;
            var rows = candidates.after(last, limit);
            for (var candidate : rows) {
                if (processed >= batchSize || !clock.instant().isBefore(now.plus(staleAfter))) break;
                last = candidate.commute().id();
                scanned++;
                try {
                    var target = policy.target(candidate.commute().schedule(), clock.instant());
                    if (target == null) continue;
                    if (db.update("""
                            UPDATE commutewatch.monitor_lease SET locked_until=clock_timestamp()+interval '3 minutes'
                            WHERE token=? AND locked_until > clock_timestamp()
                            """, run) != 1) return;
                    processed++;
                    var result = batch.fetch(candidate.commute(), target).assessment();
                    if (!result.staleAt(clock.instant(), staleAfter)) writer.record(run, candidate, result);
                } catch (RuntimeException failure) {
                    LoggerFactory.getLogger(MonitoringEngine.class).warn("Commute check failed ({})",
                            failure.getClass().getSimpleName());
                }
            }
            if (scanned == rows.size() && scanned < limit) last = FIRST;
        } finally {
            db.update("""
                    UPDATE commutewatch.monitor_lease SET cursor_id=?, locked_until='-infinity', token=NULL
                    WHERE token=?
                    """, last, run);
        }
    }

    record Preview(String source, Assessment assessment, List<Assessment.Journey> connections) {}

    Preview preview(View saved) {
        var now = clock.instant();
        var s = saved.schedule();
        var schedule = new Schedule(s.preferredTime(), Schedule.Basis.DEPARTURE, s.days(),
                s.minutesBefore(), s.minutesAfter(), s.enabled());
        var commute = new View(saved.id(), saved.name(), saved.origin(), saved.destination(), saved.active(),
                schedule, saved.delayThresholdMinutes(), saved.createdAt(), saved.updatedAt());
        var result = new Batch().fetch(commute, now);
        return new Preview("MANUAL", result.assessment(), ConnectionSelector.upcoming(commute, now, result.trips()));
    }

    Assessment evaluate(View commute, Instant target, Instant now, List<Trip> trips, Instant tripsAt,
                        List<Disruption> disruptions, Instant railAt, BiFunction<Station, Instant, Forecast> forecast) {
        var choice = ConnectionSelector.select(commute, target, now, trips);
        boolean arrival = commute.schedule().basis() == Schedule.Basis.ARRIVAL;
        var j = choice.journey();
        Instant departure = j == null ? (arrival ? null : target)
                : Objects.requireNonNullElse(j.estimatedDeparture(), j.plannedDeparture());
        Instant destination = j == null ? (arrival ? target : null)
                : Objects.requireNonNullElse(j.estimatedArrival(), j.plannedArrival());
        var conditions = new Assessment.Weather(forecast.apply(commute.origin(), departure),
                forecast.apply(commute.destination(), destination));
        return rules.assess(commute, target, now, choice, tripsAt, disruptions, railAt, conditions);
    }

    private record Snapshot(Assessment assessment, List<Trip> trips) {}
    private record Search(String from, String to, Instant target, boolean arrival) {}
    private record Advice(List<Trip> trips, Instant retrieved) {}
    private record PlaceHour(Double latitude, Double longitude, Instant hour) {}

    private class Batch {
        private final Map<Search, Advice> trips = new HashMap<>();
        private final Map<PlaceHour, Forecast> forecasts = new HashMap<>();
        private boolean requestedFeed;
        private List<Disruption> feed;
        private Instant railAt;

        Snapshot fetch(View commute, Instant target) {
            boolean arrival = commute.schedule().basis() == Schedule.Basis.ARRIVAL;
            var key = new Search(commute.origin().code(), commute.destination().code(), target, arrival);
            var advice = trips.computeIfAbsent(key, this::request);
            if (!requestedFeed) {
                requestedFeed = true;
                try {
                    feed = rail.list();
                    railAt = clock.instant();
                } catch (TravelException unavailable) {
                    feed = null;
                }
            }
            return new Snapshot(evaluate(commute, target, clock.instant(), advice.trips(), advice.retrieved(),
                    feed, railAt, this::at), advice.trips());
        }

        private Advice request(Search key) {
            try {
                var time = key.target().atZone(ZoneId.of("Europe/Amsterdam")).toOffsetDateTime();
                return new Advice(ns.trips(key.from(), key.to(), time, key.arrival()), clock.instant());
            } catch (TravelException unavailable) {
                return new Advice(null, null);
            }
        }

        private Forecast at(Station station, Instant time) {
            Instant hour = time == null ? null : time.truncatedTo(ChronoUnit.HOURS);
            if (hour != null && hour.isBefore(time)) hour = hour.plusSeconds(3600);
            var key = new PlaceHour(station.latitude(), station.longitude(), hour);
            return forecasts.computeIfAbsent(key, k -> weather.forecast(k.latitude(), k.longitude(), k.hour()));
        }
    }
}
