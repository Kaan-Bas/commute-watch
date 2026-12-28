package com.commutewatch.commutes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.commutewatch.planning.Station;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public final class CommuteDto {

    private CommuteDto() {}

    record Write(@NotBlank @Size(max = 100) String name,
                 @NotNull @Pattern(regexp = "[A-Za-z]{1,6}") String originCode,
                 @NotNull @Pattern(regexp = "[A-Za-z]{1,6}") String destinationCode,
                 @NotNull Boolean active, @NotNull @Valid Schedule schedule,
                 @NotNull @PositiveOrZero Integer delayThresholdMinutes) {}

    record Status(@NotNull Boolean active) {}

    public record Preferences(@NotNull Boolean delays, @NotNull Boolean cancellations, @NotNull Boolean disruptions,
                       @NotNull Boolean weather, @NotNull Boolean inApp, @NotNull Boolean email,
                       @NotNull @PositiveOrZero Integer delayThresholdMinutes) {}

    public record View(UUID id, String name, Station origin, Station destination, boolean active,
                Schedule schedule, int delayThresholdMinutes, Instant createdAt, Instant updatedAt) {}

    record Page(List<View> items, int page, int size, long totalElements, int totalPages) {}
}
