package com.commutewatch.analytics;

import java.security.Principal;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class AnalyticsController {
    private final AnalyticsService analytics;

    AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping({"/analytics/overview", "/commutes/{id}/analytics"})
    AnalyticsService.Report overview(Principal user, @PathVariable(required = false) UUID id,
                                     @RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to) {
        return analytics.report(UUID.fromString(user.getName()), id, from, to);
    }

    @GetMapping("/commutes/{id}/analytics/trends")
    AnalyticsService.Trends trends(Principal user, @PathVariable UUID id, @RequestParam(required = false) LocalDate from,
                                   @RequestParam(required = false) LocalDate to) {
        return analytics.report(UUID.fromString(user.getName()), id, from, to).trends();
    }
}
