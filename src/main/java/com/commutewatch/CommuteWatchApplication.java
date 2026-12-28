package com.commutewatch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CommuteWatchApplication {

    public static void main(String[] args) {
        var app = SpringApplication.run(CommuteWatchApplication.class, args);
        if (app.getEnvironment().containsProperty("archive.file")) app.close();
    }
}
