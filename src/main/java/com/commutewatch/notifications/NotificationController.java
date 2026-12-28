package com.commutewatch.notifications;

import java.security.Principal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.commutewatch.shared.web.ResultsPage;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {
    record Notification(UUID id, UUID commuteId, UUID alertId, String type, String severity, String transition, String title, String message,
                        Instant createdAt, Instant readAt, String emailStatus, int attempts, Instant sentAt) {}
    record Count(long count) {}

    private static final String OWNED = """
             FROM commutewatch.notifications n JOIN commutewatch.alerts a ON a.id=n.alert_id
             JOIN commutewatch.commutes c ON a.commute_id=c.id WHERE n.in_app AND c.owner_id=?
            """;
    private final JdbcTemplate db;
    private final Clock clock;

    NotificationController(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @GetMapping
    ResultsPage<Notification> list(Principal user, @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "20") int size) {
        UUID owner = UUID.fromString(user.getName());
        long offset = ResultsPage.offset(page, size);
        var items = db.query("SELECT n.*,a.commute_id,a.type,a.severity " + OWNED + " ORDER BY n.created_at DESC,n.id LIMIT ? OFFSET ?",
                (rs, i) -> new Notification(rs.getObject("id", UUID.class), rs.getObject("commute_id", UUID.class),
                        rs.getObject("alert_id", UUID.class), rs.getString("type"), rs.getString("severity"), rs.getString("transition"), rs.getString("title"),
                        rs.getString("message"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant(),
                        rs.getString("email_status"), rs.getInt("attempts"),
                        rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant()),
                owner, size, offset);
        return new ResultsPage<>(items, page, size, db.queryForObject("SELECT count(*) " + OWNED, Long.class, owner));
    }

    @GetMapping("/unread-count")
    Count count(Principal user) {
        return new Count(db.queryForObject("SELECT count(*) " + OWNED + " AND n.read_at IS NULL",
                Long.class, UUID.fromString(user.getName())));
    }

    @PatchMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(Principal user, @PathVariable UUID id) {
        if (mark(user, id) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found.");
    }

    @PatchMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(Principal user) {
        mark(user, null);
    }

    private int mark(Principal user, UUID id) {
        return db.update("""
                UPDATE commutewatch.notifications n SET read_at=coalesce(n.read_at,?)
                FROM commutewatch.alerts a JOIN commutewatch.commutes c ON a.commute_id=c.id
                WHERE n.in_app AND n.alert_id=a.id AND c.owner_id=? AND
                      ((?::uuid IS NULL AND n.read_at IS NULL) OR n.id=?)
                """, Timestamp.from(clock.instant()), UUID.fromString(user.getName()), id, id);
    }
}
