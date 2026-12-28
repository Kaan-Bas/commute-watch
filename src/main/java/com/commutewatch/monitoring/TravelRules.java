package com.commutewatch.monitoring;

import java.time.Instant;
import java.time.ZoneId;
import java.util.*;

import com.commutewatch.commutes.CommuteDto.View;
import com.commutewatch.commutes.Schedule;
import com.commutewatch.disruptions.Disruption;
import com.commutewatch.planning.Trip;
import com.commutewatch.weather.Forecast;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.commutewatch.monitoring.Assessment.*;
import static com.commutewatch.monitoring.Assessment.Condition.*;

@Component
class TravelRules {
    private final double rain, wind, gust;

    TravelRules(@Value("${monitor.rain-mm}") double rain, @Value("${monitor.wind-kmh}") double wind,
                @Value("${monitor.gust-kmh}") double gust) {
        if (!(rain > 0 && wind > 0 && gust > 0)) throw new IllegalArgumentException("Invalid weather thresholds");
        this.rain = rain;
        this.wind = wind;
        this.gust = gust;
    }

    Assessment assess(View commute, Instant target, Instant now, ConnectionSelector.Selection selected,
                      Instant tripsAt, List<Disruption> disruptions, Instant railAt, Weather weather) {
        var warnings = new ArrayList<Warning>();
        var advice = new ArrayList<String>();
        var limits = new ArrayList<String>();
        var reliable = EnumSet.noneOf(Source.class);
        var j = selected.journey();
        if (j != null || selected.noOptions()) reliable.add(Source.OPTIONS);
        if (selected.noOptions()) {
            warnings.add(new Warning("options", Source.OPTIONS, Type.NO_OPTIONS, SEVERE,
                    "No matching connection", "No option within one hour on the requested side of the target.", null));
            advice.add("Check a wider time range in the journey planner.");
        } else if (j == null) {
            limits.add("Travel advice unavailable or incomplete.");
        } else {
            if (j.cancelled() != null) reliable.add(Source.CANCELLATION);
            else limits.add("Cancellation status unavailable.");
            if (Boolean.TRUE.equals(j.cancelled())) {
                warnings.add(new Warning(j.key() + ":cancel", Source.CANCELLATION, Type.CANCELLATION, SEVERE,
                        "Connection cancelled", "All or part of the selected connection is cancelled.", j.key()));
                advice.add(selected.alternative() == null ? "Check NS for replacement services."
                        : "Check the alternative departing at " + selected.alternative().atZone(ZoneId.of("Europe/Amsterdam")) + ".");
            } else {
                if (j.estimatedDeparture() != null && j.estimatedArrival() != null) reliable.add(Source.DELAY);
                else limits.add("Real-time estimates incomplete. Planned times may change.");
                if (j.delayMinutes() != null && j.delayMinutes() > commute.delayThresholdMinutes()) {
                    warnings.add(new Warning(j.key() + ":delay", Source.DELAY, Type.DELAY, WARNING,
                            "Delay exceeds your threshold", "Estimated delay " + j.delayMinutes()
                            + " min exceeds " + commute.delayThresholdMinutes() + " min.", j.key()));
                    if (commute.schedule().basis() == Schedule.Basis.DEPARTURE) {
                        advice.add("Allow extra time. The estimated delay exceeds your selected threshold.");
                    }
                }
                if (commute.schedule().basis() == Schedule.Basis.ARRIVAL && j.estimatedArrival() != null
                        && j.estimatedArrival().isAfter(target)) {
                    advice.add("Estimated arrival is later than your target. Consider departing earlier.");
                }
            }
        }
        if (disruptions == null) limits.add("Disruption feed unavailable.");
        else {
            if (j != null && selected.trip().service() != Trip.Service.UNCERTAIN) reliable.add(Source.RAIL);
            for (var disruption : disruptions) {
                if (!relevant(disruption, commute, selected, target)) continue;
                Type type = disruption.type() == Disruption.Type.MAINTENANCE ? Type.MAINTENANCE : Type.DISRUPTION;
                warnings.add(new Warning(type + ":" + disruption.id(), Source.RAIL, type,
                        disruption.impact() != null && disruption.impact() >= 4 ? SEVERE : WARNING,
                        disruption.title(), Objects.requireNonNullElse(disruption.description(),
                        "A published section intersects your route."), disruption.id()));
            }
        }
        if (j != null) {
            Type issue = switch (selected.trip().service()) {
                case DISRUPTED -> Type.DISRUPTION;
                case MAINTENANCE -> Type.MAINTENANCE;
                default -> null;
            };
            if (issue != null && warnings.stream().noneMatch(w -> w.type() == issue)) {
                warnings.add(new Warning(j.key() + ":" + issue, Source.RAIL, issue, WARNING,
                        issue == Type.MAINTENANCE ? "Planned engineering works" : "Disrupted connection",
                        "NS flagged the selected connection. Check the planner before travel.", j.key()));
            }
        }
        if (warnings.stream().anyMatch(w -> w.source() == Source.RAIL)) {
            advice.add("Check the affected section before departure and allow time for changes.");
        }
        weather(weather.origin(), true, reliable, warnings, advice, limits);
        weather(weather.destination(), false, reliable, warnings, advice, limits);
        Condition state = warnings.stream().anyMatch(w -> w.severity() == SEVERE) ? SEVERE
                : !warnings.isEmpty() ? WARNING : limits.isEmpty() ? NORMAL : UNKNOWN;
        return new Assessment(now, target, j, state, new Details(commute.origin().code(), commute.destination().code(),
                tripsAt, railAt, weather, warnings, advice, limits, reliable));
    }

    private boolean relevant(Disruption d, View commute, ConnectionSelector.Selection selected, Instant target) {
        if (!d.active() && (d.type() != Disruption.Type.MAINTENANCE || d.startTime() == null)) return false;
        var j = selected.journey();
        Instant from = j == null ? target : Objects.requireNonNullElse(j.estimatedDeparture(), j.plannedDeparture());
        Instant to = j == null ? target : Objects.requireNonNullElse(j.estimatedArrival(), j.plannedArrival());
        if (d.startTime() != null && d.startTime().toInstant().isAfter(to)
                || d.expectedEndTime() != null && !d.expectedEndTime().toInstant().isAfter(from)) return false;
        if (!d.periods().isEmpty() && d.periods().stream().noneMatch(p ->
                (p.startTime() == null || !p.startTime().toInstant().isAfter(to))
                && (p.endTime() == null || p.endTime().toInstant().isAfter(from)))) return false;
        var codes = new HashSet<>(List.of(commute.origin().code(), commute.destination().code()));
        var uics = new HashSet<String>();
        if (selected.trip() != null) selected.trip().legs().forEach(l -> {
            codes.add(l.departure().stationCode());
            codes.add(l.arrival().stationCode());
            uics.addAll(l.stopUics());
        });
        codes.remove(null);
        for (var section : d.sections()) {
            var stops = section.affectedStations().isEmpty() ? section.stations() : section.affectedStations();
            // A single shared hub does not establish that the same line is affected.
            long matches = stops.stream().filter(s -> codes.contains(s.code()) || uics.contains(s.uicCode()))
                    .distinct().count();
            if (matches >= 2 || stops.size() == 1 && matches == 1) return true;
        }
        return false;
    }

    private void weather(Forecast f, boolean origin, Set<Source> reliable, List<Warning> warnings,
                         List<String> advice, List<String> limits) {
        String place = origin ? "departure" : "destination";
        if (f.state() != Forecast.State.AVAILABLE) limits.add("Weather at " + place + ": " + f.state());
        Source wet = origin ? Source.ORIGIN_RAIN : Source.DESTINATION_RAIN;
        Source windy = origin ? Source.ORIGIN_WIND : Source.DESTINATION_WIND;
        if (f.precipitationMm() != null) {
            reliable.add(wet);
            if (f.precipitationMm() >= rain) {
                warnings.add(new Warning(wet.name(), wet, Type.RAIN, WARNING, "Heavy precipitation at " + place,
                        "Forecast precipitation " + f.precipitationMm() + " mm in one hour.", null));
                advice.add("Allow extra time near your " + place + " station due to forecast precipitation.");
            }
        }
        if (f.windKmh() != null && f.gustsKmh() != null) reliable.add(windy);
        if (f.windKmh() != null && f.windKmh() >= wind || f.gustsKmh() != null && f.gustsKmh() >= gust) {
            warnings.add(new Warning(windy.name(), windy, Type.WIND, WARNING, "Strong winds at " + place,
                    "Forecast wind or gusts exceed the configured warning level.", null));
            advice.add("Check local conditions before travelling near the " + place + " station.");
        }
    }
}
