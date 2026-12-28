package com.commutewatch.planning;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

import com.commutewatch.planning.ns.NsClient;
import com.commutewatch.shared.TravelException;
import org.springframework.stereotype.Service;

import static com.commutewatch.shared.TravelException.Reason.*;

@Service
public class PlanningService {

    private final NsClient client;

    PlanningService(NsClient client) {
        this.client = client;
    }

    List<Station> search(String query) {
        String term = query.strip();
        if (term.length() < 2 || term.length() > 100 || term.chars().anyMatch(Character::isISOControl)) {
            throw new TravelException(INVALID_QUERY);
        }
        return client.search(term);
    }

    List<Trip> trips(String from, String to, String departureTime) {
        String origin = stationCode(from);
        String destination = stationCode(to);
        if (origin.equals(destination)) {
            throw new TravelException(INVALID_STATIONS);
        }
        OffsetDateTime departure;
        try {
            // A literal '+' in a form-encoded query is decoded as a space.
            String timestamp = departureTime.replaceFirst(" (?=\\d{2}:\\d{2}$)", "+");
            departure = OffsetDateTime.parse(timestamp)
                    .atZoneSameInstant(ZoneId.of("Europe/Amsterdam")).toOffsetDateTime();
        } catch (DateTimeParseException exception) {
            throw new TravelException(INVALID_TIME);
        }

        try {
            var trips = client.trips(origin, destination, departure).stream()
                    .filter(trip -> trip.service() != Trip.Service.IMPOSSIBLE_TRANSFER)
                    .toList();
            if (!trips.isEmpty()) {
                return trips;
            }
        } catch (TravelException failure) {
            if (failure.reason() != REQUEST_REJECTED) {
                throw failure;
            }
            resolveStations(origin, destination);
            throw failure;
        }
        resolveStations(origin, destination);
        throw new TravelException(NO_TRIPS);
    }

    private String stationCode(String value) {
        String code = value.strip();
        if (!code.matches("[A-Za-z]{1,6}")) {
            throw new TravelException(INVALID_STATIONS);
        }
        return code.toUpperCase(Locale.ROOT);
    }

    // NS does not distinguish an invalid station from other invalid parameters in its 400 contract.
    public record Route(Station origin, Station destination) {}

    public Route resolveStations(String from, String to) {
        String origin = stationCode(from);
        String destination = stationCode(to);
        if (origin.equals(destination)) {
            throw new TravelException(INVALID_STATIONS);
        }
        var stations = client.dutchStations();
        return new Route(resolve(stations, origin), resolve(stations, destination));
    }

    private Station resolve(List<Station> stations, String code) {
        return stations.stream().filter(s -> code.equals(s.code())).findFirst()
                .orElseThrow(() -> new TravelException(UNKNOWN_STATION));
    }
}
