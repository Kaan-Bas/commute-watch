package com.commutewatch.analytics;

import java.sql.Timestamp;
import java.time.*;
import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class AnalyticsService {
    private static final ZoneId ZONE = ZoneId.of("Europe/Amsterdam");

    record Metrics(long journeys, long delaySamples, Double averageDelay, Double maximumDelay, Double onTimePercent,
                   long cancellationSamples, long cancellations, Double cancellationPercent,
                   long railSamples, long disruptions, Double disruptionPercent,
                   long reliabilitySamples, Double reliabilityPercent) {}
    record Point(String label, long journeys, long samples, Double averageDelay, long onTime, long late, long overFive) {}
    record Trends(List<Point> daily, List<Point> weekdays) {}
    record Report(LocalDate from, LocalDate to, String evidence, Instant latestObservation, Metrics metrics,
                  Trends trends, List<Point> weather) {}
    private record Row(String group, Point point, Metrics metrics, Instant latest) {}

    private final JdbcTemplate db;
    private final Clock clock;

    AnalyticsService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    // One snapshot per route/departure even when several saved commutes cover the same connection.
    private static final String QUERY = """
            WITH latest AS (
                SELECT DISTINCT ON (o.journey_key) o.planned_departure, o.observed_at, o.cancelled,
                    o.delay_minutes, o.details
                FROM commutewatch.observations o JOIN commutewatch.commutes c ON o.commute_id=c.id
                WHERE c.owner_id=? AND (?::uuid IS NULL OR c.id=?) AND o.journey_key IS NOT NULL
                  AND o.planned_departure >= ? AND o.planned_departure < ? AND o.planned_departure <= ?
                ORDER BY o.journey_key, o.observed_at DESC, o.id DESC
            ), samples AS (
                SELECT (planned_departure AT TIME ZONE 'Europe/Amsterdam')::date AS day,
                    extract(isodow FROM planned_departure AT TIME ZONE 'Europe/Amsterdam')::int AS weekday,
                    observed_at, cancelled,
                    CASE WHEN cancelled IS FALSE AND delay_minutes IS NOT NULL
                         THEN greatest(0,delay_minutes) END AS delay,
                    CASE WHEN details->'warnings' @> '[{"type":"DISRUPTION"}]'::jsonb
                           OR details->'warnings' @> '[{"type":"MAINTENANCE"}]'::jsonb THEN true
                         WHEN details->'reliableSources' @> '["RAIL"]'::jsonb THEN false END AS disrupted,
                    CASE WHEN (details #>> '{weather,origin,precipitationMm}')::numeric > 0 THEN 'Wet'
                         WHEN (details #>> '{weather,origin,precipitationMm}')::numeric = 0 THEN 'Dry' END AS weather
                FROM latest
            )
            SELECT CASE WHEN grouping(day)=0 THEN 'day' WHEN grouping(weekday)=0 THEN 'weekday'
                        WHEN grouping(weather)=0 THEN 'weather' ELSE 'all' END AS category,
                coalesce(day::text,weekday::text,weather) AS label, max(observed_at) AS latest,
                count(*) AS journeys, count(delay) AS delays, avg(delay) AS mean, max(delay) AS peak,
                count(*) FILTER (WHERE delay=0) AS on_time,
                count(*) FILTER (WHERE delay>0 AND delay<=5) AS late,
                count(*) FILTER (WHERE delay>5) AS over_five,
                count(cancelled) AS known, count(*) FILTER (WHERE cancelled) AS cancelled,
                count(disrupted) AS rail, count(*) FILTER (WHERE disrupted) AS affected
            FROM samples GROUP BY GROUPING SETS ((),(day),(weekday),(weather)) ORDER BY category,label
            """;

    @Transactional(readOnly = true)
    public Report report(UUID owner, UUID commute, LocalDate from, LocalDate to) {
        if (to == null) to = clock.instant().atZone(ZONE).toLocalDate();
        if (from == null) from = to.minusDays(29);
        if (from.isAfter(to) || to.toEpochDay() - from.toEpochDay() >= 366 || from.getYear() < 1 || to.getYear() > 9999) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a date range of 1 to 366 days.");
        }
        if (commute != null && !Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM commutewatch.commutes WHERE id=? AND owner_id=?)
                """, Boolean.class, commute, owner))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Commute not found.");
        }
        var rows = db.query(QUERY, (rs, i) -> {
            long known = rs.getLong("known"), cancelled = rs.getLong("cancelled");
            long affected = rs.getLong("affected"), rail = rs.getLong("rail");
            long onTime = rs.getLong("on_time"), late = rs.getLong("late"), overFive = rs.getLong("over_five");
            long journeys = rs.getLong("journeys"), delays = rs.getLong("delays");
            var mean = rs.getObject("mean", Double.class);
            var metrics = new Metrics(journeys, delays, mean, rs.getObject("peak", Double.class), percent(onTime, delays),
                    known, cancelled, percent(cancelled, known), rail, affected, percent(affected, rail),
                    delays + cancelled, percent(onTime + late, delays + cancelled));
            var stamp = rs.getTimestamp("latest");
            var point = new Point(rs.getString("label"), journeys, delays, mean, onTime, late, overFive);
            return new Row(rs.getString("category"), point, metrics, stamp == null ? null : stamp.toInstant());
        }, owner, commute, commute, Timestamp.from(from.atStartOfDay(ZONE).toInstant()),
                Timestamp.from(to.plusDays(1).atStartOfDay(ZONE).toInstant()), Timestamp.from(clock.instant()));
        var summary = rows.stream().filter(r -> r.group.equals("all")).findFirst().orElseThrow();
        var weather = points(rows, "weather").stream().filter(p -> p.label != null && p.samples >= 5).toList();
        return new Report(from, to, "ESTIMATES", summary.latest, summary.metrics,
                new Trends(points(rows, "day"), points(rows, "weekday")), weather.size() == 2 ? weather : List.of());
    }

    private static List<Point> points(List<Row> rows, String group) {
        return rows.stream().filter(r -> r.group.equals(group)).map(Row::point).toList();
    }

    private static Double percent(long count, long total) {
        return total == 0 ? null : 100.0 * count / total;
    }
}
