package com.commutewatch.monitoring;

import java.security.Principal;
import java.util.UUID;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/commutes")
class ManualCheckController {
    private final ManualChecks checks;

    ManualCheckController(ManualChecks checks) {
        this.checks = checks;
    }

    @PostMapping("/{id}/check")
    MonitoringEngine.Preview check(Principal principal, @PathVariable UUID id) {
        return checks.check(UUID.fromString(principal.getName()), id);
    }
}
