package com.commutewatch.planning;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class PlanningController {

    private final PlanningService service;

    PlanningController(PlanningService service) {
        this.service = service;
    }

    @GetMapping("/stations")
    List<Station> stations(@RequestParam String query) {
        return service.search(query);
    }

    @GetMapping("/trips")
    List<Trip> trips(@RequestParam String from, @RequestParam String to, @RequestParam String departureTime) {
        return service.trips(from, to, departureTime);
    }
}
