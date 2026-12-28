package com.commutewatch.monitoring;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
class MonitoringConfiguration {
    @Configuration
    @ConditionalOnExpression("!@environment.containsProperty('archive.file')")
    @EnableScheduling
    static class ScheduledTasks {}

    @Bean Clock clock() {
        return Clock.systemUTC();
    }
}
