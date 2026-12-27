package com.commutewatch.disruptions.ns;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.commutewatch.disruptions.Disruption;
import com.commutewatch.shared.TravelException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class DisruptionMapperTest {

    private static final Instant RETRIEVED = Instant.parse("2026-12-27T19:00:00Z");
    private final DisruptionMapper mapper = new DisruptionMapper(JsonMapper.builder().build());

    @Test
    void separatesPublishedAndAffectedStationsAndPreservesDuration() throws IOException {
        var items = fixture();
        assertTrue(items.stream().allMatch(item -> RETRIEVED.equals(item.retrievedAt())));
        var disruption = items.getFirst();
        assertTrue(disruption.active());
        assertEquals("Impact bekend", disruption.phase());
        assertEquals(2, disruption.impact());
        assertEquals("Tot 22:00 uur.", disruption.expectedDuration());
        assertEquals(Instant.parse("2026-12-27T21:00:00Z"), disruption.expectedEndTime().toInstant());
        assertEquals("Er rijden minder Intercity's.", disruption.description());
        var section = disruption.sections().getFirst();
        assertEquals(3, section.stations().size());
        assertEquals(2, section.affectedStations().size());
        assertEquals("DVNK", section.affectedStations().getFirst().code());
        assertEquals("LESS_TRAINS", section.severity());
    }

    @Test
    void preservesAlternativeTransportAndOffsetsAcrossClockChange() throws IOException {
        var item = fixture().get(1);
        assertFalse(item.active());
        assertEquals(ZoneOffset.ofHours(1), item.startTime().getOffset());
        assertEquals(ZoneOffset.ofHours(2), item.expectedEndTime().getOffset());
        assertEquals("Stopbussen", item.periods().getFirst().alternativeTransport());
        var transport = item.alternativeTransport().getFirst();
        assertEquals("Er rijden stopbussen.", transport.description());
        assertEquals("BDG", transport.boardingPoints().getFirst().station().code());
        assertEquals("Vanaf het Stationsplein", transport.boardingPoints().getFirst().description());
    }

    @Test
    void doesNotInferAnEndTimeOrStationForNetworkWideNotices() throws IOException {
        var item = fixture().getLast();
        assertEquals(Disruption.Type.CALAMITY, item.type());
        assertEquals("Controleer de reisplanner.", item.description());
        assertNull(item.startTime());
        assertNull(item.expectedEndTime());
        assertNull(item.impact());
        assertTrue(item.sections().isEmpty());
        assertTrue(item.alternativeTransport().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "[null]", "[{}]", "broken",
            "[{\"id\":\"1\",\"type\":\"DISRUPTION\",\"title\":\"test\"}]",
            "[{\"id\":\"1\",\"type\":\"INVALID\",\"title\":\"test\",\"isActive\":true}]",
            "[{\"id\":\"1\",\"type\":\"DISRUPTION\",\"title\":\"test\",\"isActive\":true,\"start\":\"bad\"}]"})
    void rejectsMalformedFeeds(String body) {
        var failure = assertThrows(TravelException.class,
                () -> mapper.list(body.getBytes(StandardCharsets.UTF_8), RETRIEVED));
        assertEquals(TravelException.Reason.INVALID_RESPONSE, failure.reason());
    }

    private List<Disruption> fixture() throws IOException {
        try (var stream = getClass().getResourceAsStream("/__files/ns/disruptions.json")) {
            assertNotNull(stream);
            return mapper.list(stream.readAllBytes(), RETRIEVED);
        }
    }
}
