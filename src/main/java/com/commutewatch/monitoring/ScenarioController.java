package com.commutewatch.monitoring;

import java.security.Principal;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("demo")
class ScenarioController {
    private final ScenarioSimulator simulator;

    ScenarioController(ScenarioSimulator simulator) {
        this.simulator = simulator;
    }

    @PostMapping("/api/v1/demo/scenarios/{scenario}")
    ScenarioSimulator.Result run(Principal user, @PathVariable ScenarioSimulator.Scenario scenario) {
        return simulator.run(UUID.fromString(user.getName()), scenario);
    }
}
