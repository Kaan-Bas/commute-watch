package com.commutewatch.commutes;

import java.security.Principal;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import static com.commutewatch.commutes.CommuteDto.*;

@RestController
@RequestMapping("/api/v1/commutes")
class CommuteController {

    private final CommuteService service;

    CommuteController(CommuteService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    View create(Principal principal, @Valid @RequestBody Write input) {
        return service.create(owner(principal), input);
    }

    @GetMapping
    Page list(Principal principal, @RequestParam(defaultValue = "0") int page,
              @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) Boolean active) {
        return service.list(owner(principal), page, size, active);
    }

    @GetMapping("/{id}")
    View get(Principal principal, @PathVariable UUID id) {
        return service.get(owner(principal), id);
    }

    @PutMapping("/{id}")
    View replace(Principal principal, @PathVariable UUID id, @Valid @RequestBody Write input) {
        return service.replace(owner(principal), id, input);
    }

    @PatchMapping("/{id}/status")
    View status(Principal principal, @PathVariable UUID id, @Valid @RequestBody Status input) {
        return service.status(owner(principal), id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(Principal principal, @PathVariable UUID id) {
        service.delete(owner(principal), id);
    }

    @GetMapping("/{id}/preferences")
    Preferences preferences(Principal principal, @PathVariable UUID id) {
        return service.preferences(owner(principal), id);
    }

    @PutMapping("/{id}/preferences")
    Preferences configure(Principal principal, @PathVariable UUID id, @Valid @RequestBody Preferences input) {
        return service.configure(owner(principal), id, input);
    }

    private UUID owner(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
