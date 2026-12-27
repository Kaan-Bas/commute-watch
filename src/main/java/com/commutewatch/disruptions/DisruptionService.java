package com.commutewatch.disruptions;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import com.commutewatch.disruptions.ns.DisruptionClient;
import com.commutewatch.shared.TravelException;
import org.springframework.stereotype.Service;

import static com.commutewatch.shared.TravelException.Reason.*;

@Service
class DisruptionService {

    private final DisruptionClient client;

    DisruptionService(DisruptionClient client) {
        this.client = client;
    }

    List<Disruption> list(String type, String active, String station) {
        var category = parseType(type);
        if (active != null && !active.equalsIgnoreCase("true") && !active.equalsIgnoreCase("false")) {
            throw new TravelException(INVALID_FILTER);
        }
        if (station != null && !station.matches("[a-zA-Z]{1,6}")) {
            throw new TravelException(INVALID_FILTER);
        }
        return client.list().stream()
                .filter(item -> category == null || category == item.type())
                .filter(item -> active == null || Boolean.parseBoolean(active) == item.active())
                .filter(item -> station == null || includesStation(item, station))
                .toList();
    }

    Disruption detail(String id, String type) {
        if (!id.matches("[A-Za-z0-9][A-Za-z0-9-]{0,99}")) {
            throw new TravelException(INVALID_DISRUPTION_ID);
        }
        if (type != null) {
            return client.detail(parseType(type), id);
        }
        // NS requires a type for direct lookup. The live feed already contains full records.
        return client.list().stream()
                .filter(item -> id.equals(item.id()))
                .findFirst()
                .orElseThrow(() -> new TravelException(DISRUPTION_NOT_FOUND));
    }

    private boolean includesStation(Disruption item, String code) {
        return item.sections().stream()
                .flatMap(section -> Stream.concat(section.stations().stream(), section.affectedStations().stream()))
                .anyMatch(station -> code.equalsIgnoreCase(station.code()));
    }

    private Disruption.Type parseType(String type) {
        if (type == null) {
            return null;
        }
        try {
            return Disruption.Type.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new TravelException(INVALID_FILTER);
        }
    }
}
