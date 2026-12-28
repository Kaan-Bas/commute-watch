package com.commutewatch.planning;

import java.time.OffsetDateTime;
import java.util.List;

import com.commutewatch.planning.ns.NsClient;
import com.commutewatch.shared.TravelException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.commutewatch.shared.TravelException.Reason.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlanningServiceTest {

    private final NsClient client = mock(NsClient.class);
    private final PlanningService service = new PlanningService(client);

    @Test
    void excludesImpossibleTransfersWithoutHidingReportedCancellations() {
        var time = OffsetDateTime.parse("2026-03-29T01:55:00+01:00");
        var broken = mock(Trip.class);
        var cancelled = mock(Trip.class);
        when(broken.service()).thenReturn(Trip.Service.IMPOSSIBLE_TRANSFER);
        when(cancelled.service()).thenReturn(Trip.Service.CANCELLED);
        when(client.trips("ASD", "UT", time)).thenReturn(List.of(broken, cancelled));
        assertEquals(List.of(cancelled), service.trips("ASD", "UT", time.toString()));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-03-29T00:55:00Z, 2026-03-29T01:55:00+01:00",
            "2026-03-29T01:05:00Z, 2026-03-29T03:05:00+02:00",
            "2026-10-25T02:15:00+02:00, 2026-10-25T02:15:00+02:00",
            "2026-10-25T02:15:00+01:00, 2026-10-25T02:15:00+01:00"
    })
    void normalizesCodesAndPreservesInstantsAcrossDst(String input, String expected) {
        var time = OffsetDateTime.parse(expected);
        var options = List.of(mock(Trip.class));
        when(client.trips("ASD", "UT", time)).thenReturn(options);

        assertEquals(options, service.trips(" asd ", "ut", input));
        verify(client, never()).dutchStations();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "x", "a\nb"})
    void rejectsInvalidSearchesLocally(String query) {
        assertEquals(INVALID_QUERY, assertThrows(TravelException.class, () -> service.search(query)).reason());
        verifyNoInteractions(client);
    }

    @Test
    void distinguishesInvalidStationFromOtherProviderRejections() {
        when(client.trips(anyString(), anyString(), any())).thenThrow(new TravelException(REQUEST_REJECTED));
        when(client.dutchStations()).thenReturn(List.of(
                new Station("ASD", "Amsterdam Centraal", null, null, null),
                new Station("UT", "Utrecht Centraal", null, null, null)));

        assertEquals(UNKNOWN_STATION, assertThrows(TravelException.class,
                () -> service.trips("ASD", "ZZZ", "2026-12-28T07:00Z")).reason());
        assertEquals(REQUEST_REJECTED, assertThrows(TravelException.class,
                () -> service.trips("ASD", "UT", "2026-12-28T07:00Z")).reason());
    }
}
