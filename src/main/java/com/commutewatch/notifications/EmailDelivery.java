package com.commutewatch.notifications;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class EmailDelivery {
    private record Job(UUID id, int attempt, String recipient, String body, boolean allowed) {}

    private final JdbcTemplate db;
    private final EmailSender sender;
    private final Clock clock;

    EmailDelivery(JdbcTemplate db, EmailSender sender, Clock clock) {
        this.db = db;
        this.sender = sender;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 30000)
    public void deliver() {
        if (!sender.enabled()) return;
        var now = Timestamp.from(clock.instant());
        db.update("""
                UPDATE commutewatch.notifications SET email_status='FAILED', last_error='DELIVERY_UNCONFIRMED',
                    next_attempt=NULL WHERE email_status='SENDING' AND attempts=3 AND next_attempt<=?
                """, now);
        for (int i = 0; i < 10; i++) {
            Job job = claim();
            if (job == null) return;
            if (!job.allowed()) {
                finish(job, "CANCELLED", null, null);
                continue;
            }
            try {
                sender.send(job.recipient(), job.body());
            } catch (RuntimeException failure) {
                boolean retry = job.attempt() < 3;
                finish(job, retry ? "RETRY" : "FAILED", "SMTP_FAILURE", retry
                        ? Timestamp.from(clock.instant().plusSeconds(job.attempt() == 1 ? 60 : 300)) : null);
                continue;
            }
            finish(job, "SENT", null, null);
        }
    }

    // One atomic claim. The JDBC connection is returned before the SMTP call.
    private Job claim() {
        var now = clock.instant();
        var rows = db.query("""
                WITH pending AS (
                    SELECT id FROM commutewatch.notifications
                    WHERE email_status IN ('PENDING','RETRY','SENDING') AND attempts<3 AND next_attempt<=?
                    ORDER BY next_attempt, id LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE commutewatch.notifications n SET attempts=n.attempts+1, email_status='SENDING',next_attempt=?
                FROM pending p, commutewatch.alerts a, commutewatch.commutes c, commutewatch.users u
                WHERE n.id=p.id AND n.alert_id=a.id AND a.commute_id=c.id AND c.owner_id=u.id
                RETURNING n.id,n.attempts,u.email,n.transition,n.title,n.message,c.name,
                    (c.email AND c.active AND c.schedule_enabled AND u.status='ACTIVE' AND a.revision=n.revision
                    AND CASE WHEN a.type='DELAY' THEN c.delays WHEN a.type='CANCELLATION' THEN c.cancellations
                        WHEN a.type IN ('RAIN','WIND') THEN c.weather ELSE c.disruptions END) AS allowed
                """, (rs, row) -> new Job(rs.getObject("id", UUID.class), rs.getInt("attempts"),
                rs.getString("email"), rs.getString("name") + " — " + rs.getString("transition") + "\n"
                + rs.getString("title") + "\n" + rs.getString("message"), rs.getBoolean("allowed")),
                Timestamp.from(now), Timestamp.from(now.plusSeconds(180)));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void finish(Job job, String state, String error, Timestamp next) {
        db.update("""
                UPDATE commutewatch.notifications SET email_status=?, last_error=?, next_attempt=?, sent_at=?
                WHERE id=? AND attempts=? AND email_status='SENDING'
                """, state, error, next, state.equals("SENT") ? Timestamp.from(clock.instant()) : null,
                job.id(), job.attempt());
    }
}
