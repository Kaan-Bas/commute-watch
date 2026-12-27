package com.commutewatch.planning.ns;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.commutewatch.planning.Station;
import com.commutewatch.planning.Trip;
import com.commutewatch.shared.TravelException;
import com.commutewatch.shared.ns.NsGateway;
import org.springframework.stereotype.Component;

@Component
public class NsClient {

    private static final String STATIONS = "/nsapp-stations/v3?countryCodes=nl";
    private static final String TRIPS = "/reisinformatie-api/api/v3/trips"
            + "?fromStation={from}&toStation={to}&dateTime={time}&searchForArrival=false";

    private final NsGateway gateway;
    private final NsMapper mapper;

    NsClient(NsGateway gateway, NsMapper mapper) {
        this.gateway = gateway;
        this.mapper = mapper;
    }

    public List<Station> search(String query) {
        return mapper.stations(gateway.get(STATIONS + "&q={query}", query));
    }

    public List<Station> dutchStations() {
        var stations = mapper.stations(gateway.get(STATIONS));
        if (stations.isEmpty()) {
            throw new TravelException(TravelException.Reason.INVALID_RESPONSE);
        }
        return stations;
    }

    public List<Trip> trips(String from, String to, OffsetDateTime departure) {
        return mapper.trips(gateway.get(TRIPS, from, to, DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(departure)));
    }
}
