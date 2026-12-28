package com.commutewatch.commutes;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonitoringCandidates {
    public record Candidate(CommuteDto.View commute, CommuteDto.Preferences preferences, long version) {}

    private final CommuteRepository commutes;

    MonitoringCandidates(CommuteRepository commutes) {
        this.commutes = commutes;
    }

    @Transactional(readOnly = true)
    public List<Candidate> after(UUID cursor, int limit) {
        return commutes.candidates(cursor, PageRequest.of(0, limit)).stream()
                .map(c -> new Candidate(c.view(), c.preferences(), c.version())).toList();
    }
}
