package com.commutewatch.disruptions;

import java.time.Instant;
import java.util.List;

import com.commutewatch.disruptions.ns.DisruptionClient;
import com.commutewatch.shared.TravelException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisruptionServiceTest {

    private final DisruptionClient client = mock(DisruptionClient.class);
    private final DisruptionService service = new DisruptionService(client);

    @Test
    void combinesAllFiltersAndHandlesStationsWithoutCodes() {
        var route = new Disruption.Section(List.of(new Disruption.Station(null, "Stop")),
                null, List.of(new Disruption.Station("UT", "Utrecht Centraal")), null, null);
        var item = new Disruption("123", Disruption.Type.MAINTENANCE, "Works", null, false, null,
                null, null, null, null, null, List.of(route), List.of(), List.of(), Instant.EPOCH);
        when(client.list()).thenReturn(List.of(item));

        assertEquals(List.of(item), service.list("maintenance", "false", "ut"));
        assertTrue(service.list("disruption", "false", "UT").isEmpty());
        assertTrue(service.list(null, "true", null).isEmpty());
        assertTrue(service.list(null, null, "ASD").isEmpty());
    }

    @Test
    void avoidsGuessingTypesForUnknownIds() {
        when(client.list()).thenReturn(List.of());
        var failure = assertThrows(TravelException.class, () -> service.detail("123", null));
        assertEquals(TravelException.Reason.DISRUPTION_NOT_FOUND, failure.reason());
        verify(client).list();
        verifyNoMoreInteractions(client);
    }
}
