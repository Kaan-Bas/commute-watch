package com.commutewatch.monitoring;

import java.time.*;
import java.util.*;

import com.commutewatch.alerts.AlertLifecycle;
import com.commutewatch.commutes.MonitoringCandidates.Candidate;
import com.commutewatch.commutes.ScenarioCommute;
import com.commutewatch.disruptions.Disruption;
import com.commutewatch.planning.Trip;
import com.commutewatch.weather.Forecast;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("demo")
class ScenarioSimulator {
    enum Scenario { NORMAL, DELAY, CANCELLATION, DISRUPTION, RAIN, OUTAGE, RESOLUTION }
    record Alert(String title, String severity, String status) {}
    record Message(String transition, String message) {}
    record Result(String source, Scenario scenario, Assessment assessment, List<String> resolutions,
                  List<Alert> alerts, List<Message> notifications) {}

    private static final Instant TARGET = Instant.parse("2026-11-02T07:00:00Z");
    private final MonitoringEngine engine;
    private final AlertLifecycle lifecycle;
    private final ScenarioCommute commutes;
    private final JdbcTemplate db;
    private final TransactionTemplate transactions;

    ScenarioSimulator(MonitoringEngine engine, AlertLifecycle lifecycle, ScenarioCommute commutes,
                      JdbcTemplate db, TransactionTemplate transactions) {
        this.engine = engine;
        this.lifecycle = lifecycle;
        this.commutes = commutes;
        this.db = db;
        this.transactions = transactions;
    }

    Result run(UUID owner, Scenario scenario) {
        return transactions.execute(tx -> {
            // Exercise the real repositories, constraints and synchronous listeners in a private transaction.
            tx.setRollbackOnly();
            var candidate = commutes.create(owner);
            var id = candidate.commute().id();
            if (scenario == Scenario.RESOLUTION) {
                var before = assess(candidate, Scenario.DISRUPTION, TARGET.minusSeconds(900));
                lifecycle.reconcile(id, before, candidate.preferences());
            }
            var assessment = assess(candidate, scenario, TARGET.minusSeconds(600));
            var resolutions = lifecycle.reconcile(id, assessment, candidate.preferences());
            var alerts = db.query("""
                    SELECT title,severity,status FROM commutewatch.alerts WHERE commute_id=? ORDER BY event_key
                    """, (rs, i) -> new Alert(rs.getString(1), rs.getString(2), rs.getString(3)), id);
            var messages = db.query("""
                    SELECT n.transition,n.message FROM commutewatch.notifications n
                    JOIN commutewatch.alerts a ON a.id=n.alert_id WHERE a.commute_id=? AND n.in_app
                    ORDER BY n.created_at,a.event_key
                    """, (rs, i) -> new Message(rs.getString(1), rs.getString(2)), id);
            return new Result("SIMULATED", scenario, assessment, resolutions, alerts, messages);
        });
    }

    private Assessment assess(Candidate candidate, Scenario scenario, Instant now) {
        boolean outage = scenario == Scenario.OUTAGE;
        var trips = List.of(train(TARGET, scenario == Scenario.DELAY ? 18 : 0, scenario == Scenario.CANCELLATION),
                train(TARGET.plusSeconds(900), 0, false));
        List<Disruption> feed = scenario == Scenario.DISRUPTION ? List.of(incident(now)) : List.of();
        return engine.evaluate(candidate.commute(), TARGET, now, outage ? null : trips, outage ? null : now,
                outage ? null : feed, outage ? null : now, (station, time) -> {
                    if (outage) return Forecast.missing(Forecast.State.UNAVAILABLE, time);
                    boolean wet = scenario == Scenario.RAIN && station.code().equals("ASD");
                    return new Forecast(Forecast.State.AVAILABLE, time.equals(TARGET) ? TARGET : TARGET.plusSeconds(3600),
                            now, 12d, wet ? 18d : 0d, wet ? 95d : 0d, 0d, 0d);
                });
    }

    private Trip train(Instant departure, int minutes, boolean cancelled) {
        var start = departure.atOffset(ZoneOffset.ofHours(1));
        var end = start.plusMinutes(28);
        Long delay = cancelled ? null : minutes * 60L;
        var leg = new Trip.Leg(
                new Trip.Stop("ASD", "Amsterdam Centraal", start, cancelled ? null : start.plusMinutes(minutes),
                        delay, null, null),
                new Trip.Stop("UT", "Utrecht Centraal", end, cancelled ? null : end.plusMinutes(minutes),
                        delay, null, null), "IC", cancelled, false, List.of());
        return new Trip(28L, cancelled ? null : 28L, 0, cancelled, List.of(leg), true,
                cancelled ? Trip.Service.CANCELLED : Trip.Service.AVAILABLE);
    }

    private Disruption incident(Instant now) {
        var section = new Disruption.Section(List.of(new Disruption.Station("ASD", "Amsterdam Centraal"),
                new Disruption.Station("UT", "Utrecht Centraal")), null, List.of(), null, null);
        return new Disruption("demo-signal", Disruption.Type.DISRUPTION, "Signal failure", "Reduced rail capacity.",
                true, null, now.atOffset(ZoneOffset.UTC), null, null, 4, null,
                List.of(section), List.of(), List.of(), now);
    }
}
