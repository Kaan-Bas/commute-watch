package com.commutewatch.alerts;

import java.sql.Timestamp;
import java.util.*;

import com.commutewatch.commutes.CommuteDto.Preferences;
import com.commutewatch.monitoring.Assessment;
import com.commutewatch.monitoring.Assessment.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertLifecycle {

    private record Open(UUID id, int revision, Warning warning) {}

    private final JdbcTemplate db;
    private final ApplicationEventPublisher events;

    AlertLifecycle(JdbcTemplate db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> reconcile(UUID commute, Assessment result, Preferences preferences) {
        var open = new HashMap<String, Open>();
        db.query("""
                SELECT * FROM commutewatch.alerts WHERE commute_id=? AND resolved_at IS NULL FOR UPDATE
                """, rs -> {
            var warning = new Warning(rs.getString("event_key"), Source.valueOf(rs.getString("source")),
                    Type.valueOf(rs.getString("type")), Condition.valueOf(rs.getString("severity")),
                    rs.getString("title"), rs.getString("description"), rs.getString("external_reference"));
            open.put(warning.key(), new Open(rs.getObject("id", UUID.class), rs.getInt("revision"), warning));
        }, commute);

        var time = Timestamp.from(result.observedAt());
        for (var warning : result.details().warnings()) {
            var old = open.remove(warning.key());
            if (old == null) {
                UUID id = UUID.randomUUID();
                db.update("""
                        INSERT INTO commutewatch.alerts(id, commute_id, event_key, source, type, severity, title,
                            description, external_reference, status, first_detected_at, last_observed_at)
                        VALUES (?,?,?,?,?,?,?,?,?,'NEW',?,?)
                        """, id, commute, warning.key(), warning.source().name(), warning.type().name(),
                        warning.severity().name(), warning.title(), warning.description(), warning.externalReference(),
                        time, time);
                events.publishEvent(new AlertChanged(id, 1, "NEW", warning.type(), warning.title(),
                        warning.description(), result.observedAt(), preferences));
            } else if (old.warning().equals(warning)) {
                db.update("UPDATE commutewatch.alerts SET last_observed_at=?, status='ONGOING' WHERE id=?",
                        time, old.id());
            } else {
                db.update("""
                        UPDATE commutewatch.alerts SET last_observed_at=?, status='UPDATED', severity=?,
                            title=?, description=?, revision=revision+1 WHERE id=?
                        """, time, warning.severity().name(), warning.title(), warning.description(), old.id());
                events.publishEvent(new AlertChanged(old.id(), old.revision()+1, "UPDATED", warning.type(),
                        warning.title(), warning.description(), result.observedAt(), preferences));
            }
        }
        var resolutions = new ArrayList<String>();
        for (var previous : open.values()) {
            var warning = previous.warning();
            if (!result.details().reliableSources().contains(warning.source())) continue;
            db.update("""
                    UPDATE commutewatch.alerts SET status='RESOLVED', resolved_at=?, revision=revision+1 WHERE id=?
                    """, time, previous.id());
            String message = "No longer reported for this commute: " + warning.title();
            resolutions.add(message);
            events.publishEvent(new AlertChanged(previous.id(), previous.revision()+1, "RESOLVED", warning.type(),
                    warning.title(), message, result.observedAt(), preferences));
        }
        return resolutions;
    }
}
