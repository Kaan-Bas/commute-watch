package com.commutewatch.commutes;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;

public record Schedule(@NotNull LocalTime preferredTime, @NotNull Basis basis,
                       @NotEmpty Set<@NotNull DayOfWeek> days,
                       @NotNull @Min(0) @Max(720) Integer minutesBefore,
                       @NotNull @Min(0) @Max(720) Integer minutesAfter,
                       @NotNull Boolean enabled) {

    public enum Basis { DEPARTURE, ARRIVAL }

    @JsonIgnore
    @AssertTrue(message = "The monitoring window must have a positive duration.")
    public boolean isWindowValid() {
        return minutesBefore != null && minutesAfter != null && (minutesBefore > 0 || minutesAfter > 0);
    }

    @JsonIgnore
    @AssertTrue(message = "Use minute precision.")
    public boolean isTimeValid() {
        return preferredTime == null || preferredTime.getSecond() == 0 && preferredTime.getNano() == 0;
    }

    int dayMask() {
        return days.stream().mapToInt(day -> 1 << day.ordinal()).sum();
    }

    static Set<DayOfWeek> daysFrom(int mask) {
        var days = EnumSet.allOf(DayOfWeek.class);
        days.removeIf(day -> (mask & (1 << day.ordinal())) == 0);
        return days;
    }
}
