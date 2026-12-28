package com.commutewatch.archive;

import java.nio.file.Path;
import java.time.LocalDate;

import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty("archive.file")
class ArchiveCommand implements ApplicationRunner {
    private final ArchiveImporter importer;
    private final Environment config;

    ArchiveCommand(ArchiveImporter importer, Environment config) {
        this.importer = importer;
        this.config = config;
    }

    @Override public void run(ApplicationArguments args) {
        var result = importer.load(Path.of(config.getRequiredProperty("archive.file")),
                config.getProperty("archive.from", LocalDate.class), config.getProperty("archive.to", LocalDate.class));
        LoggerFactory.getLogger(ArchiveCommand.class).info("Train archive import {}", result);
    }
}
