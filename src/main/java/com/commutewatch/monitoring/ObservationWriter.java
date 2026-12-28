package com.commutewatch.monitoring;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.commutewatch.alerts.AlertLifecycle;
import com.commutewatch.commutes.MonitoringCandidates.Candidate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class ObservationWriter {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final AlertLifecycle alerts;

    ObservationWriter(JdbcTemplate db, ObjectMapper json, AlertLifecycle alerts) {
        this.db = db;
        this.json = json;
        this.alerts = alerts;
    }

    @Transactional
    public void record(UUID run, Candidate candidate, Assessment result) {
        var id = candidate.commute().id();
        // Fence expired workers and discard responses for edits made while requests were in flight.
        if (db.queryForList("""
                SELECT c.id FROM commutewatch.commutes c JOIN commutewatch.users u ON c.owner_id=u.id
                CROSS JOIN commutewatch.monitor_lease l
                WHERE c.id=? AND c.version=? AND c.active AND c.schedule_enabled AND u.status='ACTIVE'
                AND l.token=? AND l.locked_until>clock_timestamp() FOR UPDATE OF c,l
                """, UUID.class, id, candidate.version(), run).isEmpty()) return;
        var j = result.journey();
        UUID observation = UUID.randomUUID();
        int inserted = db.update("""
                INSERT INTO commutewatch.observations(id, commute_id, commute_version, run_id, observed_at,
                    target_time, journey_key, planned_departure, planned_arrival, estimated_departure,
                    estimated_arrival, delay_minutes, cancelled, condition, details)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb) ON CONFLICT (commute_id, run_id) DO NOTHING
                """, observation, id, candidate.version(), run, ts(result.observedAt()), ts(result.targetTime()),
                j == null ? null : j.key(), j == null ? null : ts(j.plannedDeparture()),
                j == null ? null : ts(j.plannedArrival()), j == null ? null : ts(j.estimatedDeparture()),
                j == null ? null : ts(j.estimatedArrival()), j == null ? null : j.delayMinutes(),
                j == null ? null : j.cancelled(), result.condition().name(), json.writeValueAsString(result.details()));
        if (inserted == 0) return;
        var resolutions = alerts.reconcile(id, result, candidate.preferences());
        if (!resolutions.isEmpty()) {
            db.update("""
                    UPDATE commutewatch.observations SET details=jsonb_set(details,'{recommendations}',
                        (details->'recommendations') || ?::jsonb) WHERE id=?
                    """, json.writeValueAsString(resolutions), observation);
        }
    }

    private Timestamp ts(Instant time) {
        return time == null ? null : Timestamp.from(time);
    }
}
