package com.commutewatch.planning.ns;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.commutewatch.planning.Station;
import com.commutewatch.planning.Trip;
import com.commutewatch.shared.TravelException;
import com.commutewatch.shared.ns.NsTime;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static com.commutewatch.shared.TravelException.Reason.INVALID_RESPONSE;

@Component
class NsMapper {

    private final ObjectMapper json;

    NsMapper(ObjectMapper json) {
        this.json = json;
    }

    List<Station> stations(byte[] body) {
        try {
            var response = json.readValue(body, NsContracts.Stations.class);
            require(response != null && response.payload() != null);
            var results = new ArrayList<Station>();
            for (var entry : response.payload()) {
                require(entry != null);
                if (entry.country() != null && !"NL".equalsIgnoreCase(entry.country())) {
                    continue;
                }
                require(entry.id() != null && hasText(entry.id().code())
                        && entry.names() != null && hasText(entry.names().fullName()));
                var location = entry.location();
                Double latitude = location == null ? null : location.lat();
                Double longitude = location == null ? null : location.lng();
                require((latitude == null || Math.abs(latitude) <= 90)
                        && (longitude == null || Math.abs(longitude) <= 180));
                results.add(new Station(entry.id().code().toUpperCase(Locale.ROOT), entry.names().fullName(),
                        latitude, longitude, entry.id().uicCode()));
            }
            return List.copyOf(results);
        } catch (JacksonException invalid) {
            throw new TravelException(INVALID_RESPONSE);
        }
    }

    List<Trip> trips(byte[] body) {
        try {
            JsonNode root = json.readTree(body);
            var results = new ArrayList<Trip>();
            // The OpenAPI export wraps TravelAdvice in an array. Clients also receive a single object.
            if (root.isArray()) {
                for (var item : root) {
                    appendAdvice(item, results);
                }
            } else {
                appendAdvice(root, results);
            }
            return List.copyOf(results);
        } catch (JacksonException invalid) {
            throw new TravelException(INVALID_RESPONSE);
        }
    }

    private void appendAdvice(JsonNode item, List<Trip> results) {
        require(item.isObject());
        var advice = json.treeToValue(item, NsContracts.Advice.class);
        require(advice.trips() != null);
        for (var journey : advice.trips()) {
            require(journey != null && journey.legs() != null && !journey.legs().isEmpty());
            require(journey.transfers() == null || journey.transfers() >= 0);
            require(journey.plannedDurationInMinutes() == null || journey.plannedDurationInMinutes() >= 0);
            require(journey.actualDurationInMinutes() == null || journey.actualDurationInMinutes() >= 0);
            // Timetable-only responses can repeat planned values in the actual fields.
            boolean timetable = Boolean.FALSE.equals(journey.realtime());
            var legs = journey.legs().stream().map(leg -> leg(leg, timetable)).toList();
            var service = service(journey.status());
            Boolean cancelled = service == Trip.Service.UNCERTAIN ? null : service == Trip.Service.CANCELLED;
            Long updatedDuration = timetable ? null : journey.actualDurationInMinutes();
            results.add(new Trip(journey.plannedDurationInMinutes(), updatedDuration,
                    journey.transfers(), cancelled, legs, journey.realtime(), service));
        }
    }

    private Trip.Service service(String status) {
        return switch (status) {
            case "NORMAL", "REPLACEMENT", "ADDITIONAL", "SPECIAL", "ALTERNATIVE_TRANSPORT" -> Trip.Service.AVAILABLE;
            case "CANCELLED" -> Trip.Service.CANCELLED;
            case "CHANGE_NOT_POSSIBLE" -> Trip.Service.IMPOSSIBLE_TRANSFER;
            case "DISRUPTION" -> Trip.Service.DISRUPTED;
            case "MAINTENANCE" -> Trip.Service.MAINTENANCE;
            case null, default -> Trip.Service.UNCERTAIN;
        };
    }

    private Trip.Leg leg(NsContracts.Leg leg, boolean timetable) {
        require(leg != null);
        var product = leg.product();
        String trainType = product != null && "TRAIN".equals(product.type()) ? product.categoryCode() : null;
        var stops = leg.stops() == null ? List.<String>of() : leg.stops().stream()
                .filter(s -> s != null && hasText(s.uicCode())).map(NsContracts.Stop::uicCode).toList();
        return new Trip.Leg(stop(leg.origin(), timetable), stop(leg.destination(), timetable), trainType,
                leg.cancelled(), leg.partCancelled(), stops);
    }

    private Trip.Stop stop(NsContracts.Endpoint endpoint, boolean timetable) {
        require(endpoint != null && (hasText(endpoint.stationCode()) || hasText(endpoint.name())));
        var planned = NsTime.parse(endpoint.plannedDateTime());
        var updated = timetable ? null : NsTime.parse(endpoint.actualDateTime());
        Long delay = planned == null || updated == null ? null : Duration.between(planned, updated).getSeconds();
        String code = hasText(endpoint.stationCode()) ? endpoint.stationCode().toUpperCase(Locale.ROOT) : null;
        return new Trip.Stop(code, endpoint.name(), planned, updated, delay,
                endpoint.plannedTrack(), timetable ? null : endpoint.actualTrack());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new TravelException(INVALID_RESPONSE);
        }
    }
}
