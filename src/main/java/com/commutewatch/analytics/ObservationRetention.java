package com.commutewatch.analytics;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ObservationRetention {
    private final JdbcTemplate db;
    private final Clock clock;
    private final boolean enabled;
    private final int days;
    private final int batch;

    public ObservationRetention(JdbcTemplate db, Clock clock, @Value("${retention.enabled}") boolean enabled,
                                @Value("${retention.days}") int days, @Value("${retention.batch}") int batch) {
        if (days < 1 || days > 36500 || batch < 1 || batch > 10000) {
            throw new IllegalArgumentException("Invalid retention period or batch size");
        }
        this.db = db;
        this.clock = clock;
        this.enabled = enabled;
        this.days = days;
        this.batch = batch;
    }

    @Scheduled(fixedDelayString = "1h", initialDelayString = "1h")
    public void expire() {
        if (!enabled) return;
        db.update("""
                DELETE FROM commutewatch.observations WHERE id IN (
                    SELECT id FROM commutewatch.observations WHERE observed_at < ?
                    ORDER BY observed_at,id LIMIT ? FOR UPDATE SKIP LOCKED
                )
                """, Timestamp.from(clock.instant().minus(days, ChronoUnit.DAYS)), batch);
    }
}
