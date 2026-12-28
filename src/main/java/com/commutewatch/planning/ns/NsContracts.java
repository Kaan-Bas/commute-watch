package com.commutewatch.planning.ns;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

// Only the fields consumed from the two NS v3 contracts.
final class NsContracts {

    private NsContracts() {
    }

    record Stations(List<Station> payload) {}
    record Station(Id id, Names names, Location location, String country) {}
    record Id(String code, String uicCode) {}
    record Names(@JsonProperty("long") String fullName) {}
    record Location(Double lat, Double lng) {}

    record Advice(List<Journey> trips) {}
    record Journey(Long plannedDurationInMinutes, Long actualDurationInMinutes, Integer transfers,
                   Boolean realtime, String status, List<Leg> legs) {}
    record Leg(Endpoint origin, Endpoint destination, Product product, Boolean cancelled,
               Boolean partCancelled, List<Stop> stops) {}
    record Stop(String uicCode) {}
    record Product(String type, String categoryCode) {}
    record Endpoint(String stationCode, String name, String plannedDateTime, String actualDateTime,
                    String plannedTrack, String actualTrack) {}
}
