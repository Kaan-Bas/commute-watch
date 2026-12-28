package com.commutewatch.analytics;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics/archive")
class ArchiveController {
    record Station(String code, String name) {}
    record Coverage(LocalDate from, LocalDate to, int days, long stops, List<Station> stations) {}

    private final AnalyticsService analytics;
    private final JdbcTemplate db;

    ArchiveController(AnalyticsService analytics, JdbcTemplate db) {
        this.analytics = analytics;
        this.db = db;
    }

    @GetMapping("/coverage")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Coverage coverage() {
        var stations = db.query("""
                SELECT station_code, min(station_name) AS name FROM commutewatch.archive_stops
                GROUP BY station_code ORDER BY name
                """, (rs, i) -> new Station(rs.getString(1), rs.getString(2)));
        return db.queryForObject("""
                SELECT min(service_date), max(service_date), count(*), coalesce(sum(stops), 0)
                FROM (
                    SELECT service_date, count(*) AS stops
                    FROM commutewatch.archive_stops
                    GROUP BY service_date
                ) AS days
                """, (rs, i) -> new Coverage(rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class),
                rs.getInt(3), rs.getLong(4), stations));
    }

    @GetMapping
    AnalyticsService.Report route(@RequestParam String origin, @RequestParam String destination,
                                  @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return analytics.archive(origin, destination, from, to);
    }
}
