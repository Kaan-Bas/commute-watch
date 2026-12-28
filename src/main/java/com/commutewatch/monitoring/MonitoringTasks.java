package com.commutewatch.monitoring;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "monitor.enabled", havingValue = "true")
class MonitoringTasks {
    private final MonitoringEngine engine;

    MonitoringTasks(MonitoringEngine engine) {
        this.engine = engine;
    }

    @Scheduled(fixedDelayString = "${monitor.interval}")
    void monitor() {
        engine.run();
    }
}
