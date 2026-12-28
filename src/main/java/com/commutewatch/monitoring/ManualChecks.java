package com.commutewatch.monitoring;

import java.sql.Timestamp;
import java.time.*;
import java.util.UUID;

import com.commutewatch.commutes.CommuteService;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class ManualChecks {
    private final CommuteService commutes;
    private final MonitoringEngine engine;
    private final JdbcTemplate db;
    private final TransactionTemplate transactions;
    private final Clock clock;

    ManualChecks(CommuteService commutes, MonitoringEngine engine, JdbcTemplate db,
                 TransactionTemplate transactions, Clock clock) {
        this.commutes = commutes;
        this.engine = engine;
        this.db = db;
        this.transactions = transactions;
        this.clock = clock;
    }

    MonitoringEngine.Preview check(UUID owner, UUID id) {
        UUID token = UUID.randomUUID();
        var commute = transactions.execute(tx -> {
            var view = commutes.get(owner, id);
            var now = clock.instant();
            claim(owner, null, now, 20, token);
            claim(owner, id, now, 60, token);
            return view;
        });
        try {
            return engine.preview(commute);
        } finally {
            db.update("UPDATE commutewatch.manual_checks SET token=NULL WHERE owner_id=? AND token=?", owner, token);
        }
    }

    private void claim(UUID owner, UUID commute, Instant now, int seconds, UUID token) {
        int claimed = db.update("""
                INSERT INTO commutewatch.manual_checks AS m(owner_id,commute_id,next_check,token,expires_at)
                VALUES (?,?,?,?,clock_timestamp()+interval '2 minutes')
                ON CONFLICT (owner_id,commute_id) DO UPDATE SET next_check=excluded.next_check,
                    token=excluded.token,expires_at=excluded.expires_at
                WHERE m.next_check<=? AND (m.token IS NULL OR m.expires_at<=clock_timestamp())
                """, owner, commute, Timestamp.from(now.plusSeconds(seconds)), token, Timestamp.from(now));
        if (claimed == 0) {
            var next = db.queryForObject("""
                    SELECT next_check FROM commutewatch.manual_checks
                    WHERE owner_id=? AND commute_id IS NOT DISTINCT FROM ?::uuid
                    """, Timestamp.class, owner, commute);
            long wait = Math.max(1, Duration.between(now, next.toInstant()).toSeconds() + 1);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "A check is in progress or cooling down. Try again in " + wait + " seconds.") {
                @Override public HttpHeaders getHeaders() {
                    var headers = new HttpHeaders();
                    headers.set(HttpHeaders.RETRY_AFTER, Long.toString(wait));
                    return headers;
                }
            };
        }
    }
}
