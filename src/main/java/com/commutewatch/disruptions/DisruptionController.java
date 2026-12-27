package com.commutewatch.disruptions;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/disruptions")
class DisruptionController {

    private final DisruptionService service;

    DisruptionController(DisruptionService service) {
        this.service = service;
    }

    @GetMapping
    List<Disruption> list(@RequestParam(required = false) String type,
                          @RequestParam(required = false) String active,
                          @RequestParam(required = false) String station) {
        return service.list(type, active, station);
    }

    @GetMapping("/{id}")
    Disruption detail(@PathVariable String id, @RequestParam(required = false) String type) {
        return service.detail(id, type);
    }
}
