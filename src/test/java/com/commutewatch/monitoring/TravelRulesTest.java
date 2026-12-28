package com.commutewatch.monitoring;

import java.time.*;
import java.util.*;

import com.commutewatch.commutes.CommuteDto.View;
import com.commutewatch.commutes.Schedule;
import com.commutewatch.disruptions.Disruption;
import com.commutewatch.planning.Station;
import com.commutewatch.planning.Trip;
import com.commutewatch.weather.Forecast;
import org.junit.jupiter.api.Test;

import static com.commutewatch.monitoring.Assessment.*;
import static org.junit.jupiter.api.Assertions.*;

class TravelRulesTest {
    private final Instant target = Instant.parse("2026-12-28T07:00:00Z");
    private final Instant now = target.minusSeconds(900);
    private final TravelRules rules = new TravelRules(5, 50, 75);
    private final Forecast calm = new Forecast(Forecast.State.AVAILABLE, target, now, 12d, 0d, 10d, 9d, 14d);

    private View commute(Schedule.Basis basis) {
        return new View(UUID.randomUUID(), "Office", new Station("ASD", "Amsterdam", null, null, null),
                new Station("UT", "Utrecht", null, null, null), true,
                new Schedule(LocalTime.of(8, 0), basis, Set.of(DayOfWeek.MONDAY), 30, 15, true), 5, now, now);
    }

    private Trip trip(int offset, long delay, boolean cancelled) {
        return trip(offset, delay, cancelled ? Trip.Service.CANCELLED : Trip.Service.AVAILABLE);
    }

    private Trip trip(int offset, long delay, Trip.Service service) {
        boolean cancelled = service == Trip.Service.CANCELLED;
        var time = target.plusSeconds(offset * 60L).atOffset(ZoneOffset.UTC);
        var end = time.plusMinutes(30);
        return new Trip(30L, 30L, 0, cancelled, List.of(new Trip.Leg(
                new Trip.Stop("ASD", "A", time, time.plusSeconds(delay), delay, null, null),
                new Trip.Stop("UT", "U", end, end.plusSeconds(delay), delay, null, null),
                "IC", cancelled, false, List.of("123","456"))), true, service);
    }

    private Assessment check(List<Trip> trips, List<Disruption> rail, Forecast origin) {
        var view = commute(Schedule.Basis.DEPARTURE);
        return rules.assess(view, target, now, ConnectionSelector.select(view, target, now, trips),
                trips == null ? null : now, rail, rail == null ? null : now, new Weather(origin, calm));
    }

    @Test void onlyEvaluatesTheSelectedTrainAndUsesStrictThreshold() {
        var normal = check(List.of(trip(15, 900, true), trip(-3, 900, false), trip(4, 300, false)), List.of(), calm);
        assertEquals(Condition.NORMAL, normal.condition());
        assertEquals(5d, normal.journey().delayMinutes());
        var delay = check(List.of(trip(4, 301, false)), List.of(), calm);
        assertEquals(Type.DELAY, delay.details().warnings().getFirst().type());
    }

    @Test void respectsArrivalBasisAndRecommendsEarlierDeparture() {
        var view = commute(Schedule.Basis.ARRIVAL);
        var selection = ConnectionSelector.select(view, target, now,
                List.of(trip(-29, 0, false), trip(-32, 360, false)));
        var result = rules.assess(view, target, now, selection, now, List.of(), now, new Weather(calm, calm));
        assertEquals(target.minusSeconds(120), result.journey().plannedArrival());
        assertTrue(result.details().recommendations().getFirst().contains("earlier"));
    }

    @Test void onlySuggestsAlternativesActuallyPresentAndRunning() {
        var cancelled = trip(0, 0, true);
        var none = check(List.of(cancelled, trip(5, 0, true)), List.of(), calm);
        assertEquals(Condition.SEVERE, none.condition());
        assertFalse(none.details().recommendations().getFirst().contains("alternative departing"));
        var with = check(List.of(cancelled, trip(10, 0, false)), List.of(), calm);
        assertTrue(with.details().recommendations().getFirst().contains("08:10"));
    }

    @Test void neverSuggestsBrokenOrUncertainTransfers() {
        var broken = trip(3, 0, Trip.Service.IMPOSSIBLE_TRANSFER);
        var uncertain = trip(6, 0, Trip.Service.UNCERTAIN);
        var report = check(List.of(trip(0, 0, true), broken, uncertain), List.of(), calm);
        assertFalse(report.details().recommendations().getFirst().contains("alternative departing"));
        assertEquals(Type.NO_OPTIONS, check(List.of(broken), List.of(), calm).details().warnings().getFirst().type());
        assertEquals(Condition.UNKNOWN, check(List.of(uncertain), List.of(), calm).condition());
    }

    @Test void usesExplicitTripWarningsWhenTheFeedHasNoMatchingSection() {
        var report = check(List.of(trip(0, 0, Trip.Service.DISRUPTED)), List.of(), calm);
        assertEquals(Type.DISRUPTION, report.details().warnings().getFirst().type());
        assertEquals(Condition.WARNING, report.condition());
    }

    @Test void distinguishesEmptyAdviceFromAnOutage() {
        assertEquals(Type.NO_OPTIONS, check(List.of(), List.of(), calm).details().warnings().getFirst().type());
        var failed = check(null, null, Forecast.missing(Forecast.State.TIMEOUT, target));
        assertEquals(Condition.UNKNOWN, failed.condition());
        assertFalse(failed.details().reliableSources().contains(Source.RAIL));
        assertFalse(failed.details().reliableSources().contains(Source.ORIGIN_RAIN));
    }

    @Test void freshnessIncludesReusedProviderResponses() {
        var earlier = new Forecast(Forecast.State.AVAILABLE, target, now.minusSeconds(600), 9d, 0d, 5d, 9d, 10d);
        var result = check(List.of(trip(0, 0, false)), List.of(), earlier);
        assertFalse(result.staleAt(now.plusSeconds(299), Duration.ofMinutes(15)));
        assertTrue(result.staleAt(now.plusSeconds(300), Duration.ofMinutes(15)));
    }

    @Test void evaluatesWeatherWithoutAttributingDelays() {
        Forecast storm = new Forecast(Forecast.State.AVAILABLE, target, now, 10d, 6d, 90d, 20d, 85d);
        var report = check(List.of(trip(0, 0, false)), List.of(), storm);
        assertEquals(List.of(Type.RAIN, Type.WIND), report.details().warnings().stream().map(Warning::type).toList());
        assertTrue(report.details().recommendations().getFirst().contains("extra time"));
    }

    @Test void filtersBySectionAndTimeIncludingUpcomingWorksAndIntermediateStops() {
        var result = check(List.of(trip(0, 0, false)), List.of(
                disruption("a", true, 0, "456"), disruption("b", false, 10, "456"),
                disruption("c", false, 45, "456"), disruption("d", true, 0, "999")), calm);
        assertEquals(List.of("a", "b"), result.details().warnings().stream().map(Warning::externalReference).toList());
        assertEquals(Type.MAINTENANCE, result.details().warnings().getLast().type());
    }

    private Disruption disruption(String id, boolean active, int start, String second) {
        var section = new Disruption.Section(List.of(new Disruption.Station("ASD","A"),
                new Disruption.Station("X","X",second)), null, List.of(), null, null);
        return new Disruption(id, active ? Disruption.Type.DISRUPTION : Disruption.Type.MAINTENANCE,
                "Route", "Affected", active, null, target.atOffset(ZoneOffset.UTC).plusMinutes(start),
                null, null, 2, null, List.of(section), List.of(), List.of(), now);
    }
}
