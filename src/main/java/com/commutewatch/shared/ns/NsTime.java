package com.commutewatch.shared.ns;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.commutewatch.shared.TravelException;

public final class NsTime {

    private static final ZoneId AMSTERDAM = ZoneId.of("Europe/Amsterdam");

    private NsTime() {
    }

    public static OffsetDateTime parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            // Live NS responses use compact offsets such as +0100.
            String iso = value.replaceFirst("([+-]\\d{2})(\\d{2})$", "$1:$2");
            return OffsetDateTime.parse(iso).atZoneSameInstant(AMSTERDAM).toOffsetDateTime();
        } catch (DateTimeException invalid) {
            throw new TravelException(TravelException.Reason.INVALID_RESPONSE);
        }
    }
}
