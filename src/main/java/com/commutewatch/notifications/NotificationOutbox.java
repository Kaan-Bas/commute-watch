package com.commutewatch.notifications;

import java.sql.Timestamp;
import java.util.UUID;

import com.commutewatch.alerts.AlertChanged;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class NotificationOutbox {
    private final JdbcTemplate db;
    private final EmailSender sender;

    NotificationOutbox(JdbcTemplate db, EmailSender sender) {
        this.db = db;
        this.sender = sender;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(AlertChanged event) {
        var p = event.preferences();
        boolean subscribed = switch (event.type()) {
            case DELAY -> p.delays();
            case CANCELLATION -> p.cancellations();
            case DISRUPTION, MAINTENANCE, NO_OPTIONS -> p.disruptions();
            case RAIN, WIND -> p.weather();
        };
        if (!subscribed || !p.inApp() && !p.email()) return;
        String status = !p.email() ? "NOT_REQUESTED" : sender.enabled() ? "PENDING" : "DISABLED";
        var time = Timestamp.from(event.time());
        db.update("""
                INSERT INTO commutewatch.notifications
                    (id,alert_id,revision,transition,title,message,created_at,in_app,email_status,next_attempt)
                VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT (alert_id,revision) DO NOTHING
                """, UUID.randomUUID(), event.id(), event.revision(), event.transition(), event.title(),
                event.message(), time, p.inApp(), status, status.equals("PENDING") ? time : null);
    }
}
