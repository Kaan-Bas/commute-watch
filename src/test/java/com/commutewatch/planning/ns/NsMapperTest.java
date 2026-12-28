package com.commutewatch.planning.ns;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;

import com.commutewatch.shared.TravelException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class NsMapperTest {

    private final NsMapper mapper = new NsMapper(JsonMapper.builder().build());

    @Test
    void doesNotInferLiveDataFromTimetableValuesOrUnrecognizedStatuses() throws IOException {
        var response = new String(fixture("trips"), StandardCharsets.UTF_8)
                .replace("\"realtime\": true", "\"realtime\": false").replace("NORMAL", "UNKNOWN");
        var trip = mapper.trips(response.getBytes(StandardCharsets.UTF_8)).getFirst();
        assertNull(trip.cancelled());
        assertNull(trip.updatedDurationMinutes());
        var departure = trip.legs().getFirst().departure();
        assertNotNull(departure.plannedTime());
        assertNull(departure.updatedTime());
        assertNull(departure.updatedPlatform());
        assertNull(departure.delaySeconds());
    }

    @Test
    void distinguishesAnImpossibleTransferFromCancellation() throws IOException {
        var response = new String(fixture("trips"), StandardCharsets.UTF_8).replace("NORMAL", "CHANGE_NOT_POSSIBLE");
        var trip = mapper.trips(response.getBytes(StandardCharsets.UTF_8)).getFirst();
        assertFalse(trip.cancelled());
        assertEquals(com.commutewatch.planning.Trip.Service.IMPOSSIBLE_TRANSFER, trip.service());
    }

    @Test
    void projectsOnlyDutchStationsAndPreservesMissingFields() throws IOException {
        var stations = mapper.stations(fixture("stations"));
        assertEquals("8400058", stations.getFirst().uicCode());
        assertEquals(52.378887, stations.getFirst().latitude());
        assertNull(stations.getLast().longitude());
        assertNull(stations.getLast().uicCode());
        assertTrue(mapper.stations("""
                {"payload":[{"country":"BE","id":{"code":"ANT"},"names":{"long":"Antwerpen"}}]}
                """.getBytes(StandardCharsets.UTF_8)).isEmpty());
    }

    @Test
    void mapsChangesTransfersAndCancellationsWithoutFillingInMissingUpdates() throws IOException {
        var options = mapper.trips(fixture("trips"));
        var direct = options.getFirst();
        assertEquals(27, direct.plannedDurationMinutes());
        assertEquals(28, direct.updatedDurationMinutes());
        assertFalse(direct.cancelled());
        var leg = direct.legs().getFirst();
        assertEquals("IC", leg.trainType());
        assertEquals("5a", leg.departure().plannedPlatform());
        assertEquals("7", leg.departure().updatedPlatform());
        assertEquals(120, leg.departure().delaySeconds());
        assertEquals(180, leg.arrival().delaySeconds());
        assertNull(leg.arrival().updatedPlatform());

        var transfer = options.getLast();
        assertTrue(transfer.cancelled());
        assertEquals(1, transfer.transfers());
        assertEquals(2, transfer.legs().size());
        assertTrue(transfer.legs().getFirst().cancelled());
        assertTrue(transfer.legs().getFirst().partiallyCancelled());
        assertEquals("9", transfer.legs().getFirst().departure().plannedPlatform());
        assertNull(transfer.legs().getFirst().departure().updatedPlatform());
        assertFalse(transfer.legs().getLast().cancelled());
        assertNull(transfer.updatedDurationMinutes());
        assertNull(transfer.legs().getFirst().departure().updatedTime());
        assertNull(transfer.legs().getLast().arrival().delaySeconds());
    }

    @Test
    void mapsArrayEnvelopeAndMeasuresElapsedTimeOverClockChange() {
        var trip = mapper.trips("""
                [{"trips":[{"legs":[{
                  "origin":{"stationCode":"ASD","plannedDateTime":"2026-10-25T02:58:00+02:00",
                            "actualDateTime":"2026-10-25T01:03:00Z"},
                  "destination":{"stationCode":"UT"},
                  "product":{"type":"BUS","categoryCode":"BUS"}
                }]}]}]
                """.getBytes(StandardCharsets.UTF_8)).getFirst();
        var leg = trip.legs().getFirst();
        assertEquals(300, leg.departure().delaySeconds());
        assertEquals(ZoneOffset.ofHours(1), leg.departure().updatedTime().getOffset());
        assertNull(leg.trainType());
        assertNull(trip.cancelled());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", " ", "{\"trips\":[null]}", "{\"trips\":[{\"legs\":[]}]}",
            "{\"trips\":[{\"legs\":[{\"origin\":{\"name\":\"A\",\"plannedDateTime\":\"bad\"}}]}]}"})
    void rejectsBrokenAdvice(String body) {
        var failure = assertThrows(TravelException.class,
                () -> mapper.trips(body.getBytes(StandardCharsets.UTF_8)));
        assertEquals(TravelException.Reason.INVALID_RESPONSE, failure.reason());
    }

    private byte[] fixture(String name) throws IOException {
        try (var stream = getClass().getResourceAsStream("/__files/ns/" + name + ".json")) {
            assertNotNull(stream);
            return stream.readAllBytes();
        }
    }
}
