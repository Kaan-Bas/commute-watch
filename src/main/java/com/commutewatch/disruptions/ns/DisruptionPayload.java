package com.commutewatch.disruptions.ns;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

record DisruptionPayload(
        String id, String type, String title, String description, @JsonProperty("isActive") Boolean active,
        Label phase, String start, String end, ExpectedDuration expectedDuration, Impact impact,
        Label summaryAdditionalTravelTime, List<Publication> publicationSections,
        List<TimeSpan> timespans, List<TransportSpan> alternativeTransportTimespans) {

    record Label(String label) {}
    record Impact(Integer value) {}
    record ExpectedDuration(String endTime, String description) {}
    record Publication(Route section, Consequence consequence) {}
    record Route(List<Station> stations, String direction) {}
    record Station(String stationCode, String name, String uicCode) {}
    record Consequence(Route section, String description, String level) {}
    record TimeSpan(String start, String end, Label situation, Label additionalTravelTime,
                    Label alternativeTransport) {}
    record TransportSpan(String start, String end, Transport alternativeTransport) {}
    record Transport(String label, List<Location> location) {}
    record Location(Station station, String description) {}
}
