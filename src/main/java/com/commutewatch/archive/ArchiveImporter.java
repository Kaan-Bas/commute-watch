package com.commutewatch.archive;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ArchiveImporter {
    public record Result(UUID id, long read, long selected, long inserted, long duplicates) {}

    private final JdbcTemplate db;
    private final TransactionTemplate transactions;

    ArchiveImporter(JdbcTemplate db, TransactionTemplate transactions) {
        this.db = db;
        this.transactions = transactions;
    }

    public Result load(Path file, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("Invalid import dates");
        var id = UUID.randomUUID();
        db.update("""
                INSERT INTO commutewatch.archive_imports(id, filename, from_date, to_date, status)
                VALUES (?,?,?,?,'RUNNING')
                """, id, file.getFileName().toString(), from, to);
        try {
            return transactions.execute(tx -> {
                var counts = ArchiveCsv.read(file, from, to, batch -> db.batchUpdate("""
                        INSERT INTO commutewatch.archive_stops(stop_id,service_id,service_date,station_code,station_name,
                            arrival,departure,arrival_delay,arrival_cancelled,departure_cancelled,service_cancelled,import_id)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (stop_id) DO NOTHING
                        """, batch.stream().map(s -> new Object[]{s.id(), s.service(), s.date(), s.code(), s.name(),
                        s.arrival(), s.departure(), s.delay(), s.arrivalCancelled(), s.departureCancelled(),
                        s.cancelled(), id}).toList()));
                long inserted = db.queryForObject("SELECT count(*) FROM commutewatch.archive_stops WHERE import_id=?",
                        Long.class, id);
                db.update("""
                        UPDATE commutewatch.archive_imports SET status='COMPLETE',completed_at=clock_timestamp(),
                        rows_read=?,selected=?,inserted=? WHERE id=?
                        """, counts.read(), counts.selected(), inserted, id);
                return new Result(id, counts.read(), counts.selected(), inserted, counts.selected() - inserted);
            });
        } catch (RuntimeException failure) {
            db.update("""
                    UPDATE commutewatch.archive_imports SET status='FAILED',completed_at=clock_timestamp() WHERE id=?
                    """, id);
            throw failure;
        }
    }
}
