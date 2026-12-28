package com.commutewatch.alerts;

import java.security.Principal;
import java.time.Instant;
import java.util.UUID;

import com.commutewatch.monitoring.Assessment;
import com.commutewatch.shared.web.ResultsPage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/alerts")
class AlertController {
    record Alert(UUID id, UUID commuteId, String type, String severity, String status, String title,
                 String description, String externalReference, Instant firstDetectedAt,
                 Instant lastObservedAt, Instant resolvedAt) {}

    private final JdbcTemplate db;

    AlertController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping
    ResultsPage<Alert> list(Principal user, @RequestParam(required = false) UUID commuteId,
                            @RequestParam(required = false) Boolean active,
                            @RequestParam(required = false) Assessment.Type type,
                            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        long offset = ResultsPage.offset(page, size);
        String filter = """
                 FROM commutewatch.alerts a JOIN commutewatch.commutes c ON a.commute_id=c.id
                 WHERE c.owner_id=? AND (?::uuid IS NULL OR c.id=?)
                 AND (?::boolean IS NULL OR (a.resolved_at IS NULL)=?)
                 AND (?::text IS NULL OR a.type=?)
                """;
        UUID owner = UUID.fromString(user.getName());
        String category = type == null ? null : type.name();
        Long count = db.queryForObject("SELECT count(*) " + filter, Long.class,
                owner, commuteId, commuteId, active, active, category, category);
        var items = db.query("SELECT a.* " + filter + " ORDER BY a.first_detected_at DESC,a.id LIMIT ? OFFSET ?",
                (rs, i) -> new Alert(rs.getObject("id", UUID.class), rs.getObject("commute_id", UUID.class),
                        rs.getString("type"), rs.getString("severity"), rs.getString("status"), rs.getString("title"),
                        rs.getString("description"), rs.getString("external_reference"),
                        rs.getTimestamp("first_detected_at").toInstant(), rs.getTimestamp("last_observed_at").toInstant(),
                        rs.getTimestamp("resolved_at") == null ? null : rs.getTimestamp("resolved_at").toInstant()),
                owner, commuteId, commuteId, active, active, category, category, size, offset);
        return new ResultsPage<>(items, page, size, count);
    }
}
