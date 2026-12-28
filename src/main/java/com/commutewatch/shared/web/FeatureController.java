package com.commutewatch.shared.web;

import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FeatureController {
    record Features(boolean simulator, boolean scheduling) {}

    private final Environment environment;

    FeatureController(Environment environment) {
        this.environment = environment;
    }

    @GetMapping("/api/v1/features")
    Features features() {
        return new Features(environment.matchesProfiles("demo"),
                environment.getProperty("monitor.enabled", Boolean.class, true));
    }
}
