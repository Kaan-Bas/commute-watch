package com.commutewatch.monitoring;

import java.security.Principal;
import java.sql.*;
import java.time.*;
import java.util.UUID;

import com.commutewatch.shared.web.ResultsPage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/commutes/{id}")
class MonitoringController {
    enum Freshness { CURRENT, STALE, UNAVAILABLE }
    record Result(UUID id, Freshness freshness, Assessment assessment) {}
    record Status(Freshness freshness, Assessment.Condition condition, Result latest) {}
    record Conditions(Freshness freshness, Instant observedAt, Assessment.Weather weather) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Clock clock;
    private final Duration staleAfter;

    MonitoringController(JdbcTemplate db, ObjectMapper json, Clock clock,
                         @Value("${monitor.stale-after}") Duration staleAfter) {
        this.db = db;
        this.json = json;
        this.clock = clock;
        this.staleAfter = staleAfter;
    }

    @GetMapping("/status")
    Status status(Principal user, @PathVariable UUID id) {
        var rows = db.query("""
                SELECT o.*, c.version FROM commutewatch.commutes c
                LEFT JOIN commutewatch.observations o ON o.commute_id=c.id
                WHERE c.id=? AND c.owner_id=? ORDER BY o.observed_at DESC, o.id LIMIT 1
                """, (rs, i) -> rs.getObject("id") == null ? null : result(rs, i), id, UUID.fromString(user.getName()));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Commute not found.");
        var latest = rows.getFirst();
        if (latest == null) return new Status(Freshness.UNAVAILABLE, Assessment.Condition.UNKNOWN, null);
        return new Status(latest.freshness(), latest.freshness() == Freshness.CURRENT
                ? latest.assessment().condition() : Assessment.Condition.UNKNOWN, latest);
    }

    @GetMapping("/weather")
    Conditions weather(Principal user, @PathVariable UUID id) {
        var status = status(user, id);
        if (status.latest() == null) return new Conditions(status.freshness(), null, null);
        var result = status.latest().assessment();
        var weather = result.details().weather();
        boolean absent = weather.origin().retrievedAt() == null && weather.destination().retrievedAt() == null;
        return new Conditions(absent ? Freshness.UNAVAILABLE : status.freshness(), result.observedAt(), weather);
    }

    @GetMapping("/monitoring-results")
    ResultsPage<Result> results(Principal user, @PathVariable UUID id,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size) {
        long offset = ResultsPage.offset(page, size);
        UUID owner = UUID.fromString(user.getName());
        var counts = db.queryForList("""
                SELECT count(o.id) FROM commutewatch.commutes c LEFT JOIN commutewatch.observations o ON o.commute_id=c.id
                WHERE c.id=? AND c.owner_id=? GROUP BY c.id
                """, Long.class, id, owner);
        if (counts.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Commute not found.");
        var items = db.query("""
                SELECT o.*, c.version FROM commutewatch.observations o JOIN commutewatch.commutes c ON o.commute_id=c.id
                WHERE c.id=? AND c.owner_id=? ORDER BY o.observed_at DESC, o.id LIMIT ? OFFSET ?
                """, this::result, id, owner, size, offset);
        return new ResultsPage<>(items, page, size, counts.getFirst());
    }

    private Result result(ResultSet rs, int index) throws SQLException {
        var observed = instant(rs, "observed_at");
        var key = rs.getString("journey_key");
        var journey = key == null ? null : new Assessment.Journey(key, instant(rs, "planned_departure"),
                instant(rs, "planned_arrival"), instant(rs, "estimated_departure"), instant(rs, "estimated_arrival"),
                rs.getObject("delay_minutes", Double.class), rs.getObject("cancelled", Boolean.class));
        var details = json.readValue(rs.getString("details"), Assessment.Details.class);
        var assessment = new Assessment(observed, instant(rs, "target_time"), journey,
                Assessment.Condition.valueOf(rs.getString("condition")), details);
        boolean stale = rs.getLong("commute_version") != rs.getLong("version")
                || assessment.staleAt(clock.instant(), staleAfter);
        return new Result(rs.getObject("id", UUID.class), stale ? Freshness.STALE : Freshness.CURRENT, assessment);
    }

    private Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp time = rs.getTimestamp(column);
        return time == null ? null : time.toInstant();
    }
}
