package com.commutewatch.commutes;

import java.util.UUID;

import com.commutewatch.planning.PlanningService;
import com.commutewatch.users.Account;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import static com.commutewatch.commutes.CommuteDto.*;

@Service
public class CommuteService {

    private final CommuteRepository commutes;
    private final PlanningService planning;
    private final EntityManager entities;
    private final TransactionTemplate transactions;

    CommuteService(CommuteRepository commutes, PlanningService planning, EntityManager entities,
                   TransactionTemplate transactions) {
        this.commutes = commutes;
        this.planning = planning;
        this.entities = entities;
        this.transactions = transactions;
    }

    View create(UUID owner, Write input) {
        var route = planning.resolveStations(input.originCode(), input.destinationCode());
        return transactions.execute(tx -> {
            var commute = new Commute(entities.getReference(Account.class, owner), input, route);
            return commutes.saveAndFlush(commute).view();
        });
    }

    View replace(UUID owner, UUID id, Write input) {
        // Check ownership before calling NS and recheck inside the write transaction.
        owned(owner, id);
        var route = planning.resolveStations(input.originCode(), input.destinationCode());
        return transactions.execute(tx -> {
            var commute = owned(owner, id);
            commute.replace(input, route);
            commutes.flush();
            return commute.view();
        });
    }

    @Transactional(readOnly = true)
    Page list(UUID owner, int page, int size, Boolean active) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a nonnegative page and size of 1 to 100.");
        }
        var sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
        var request = PageRequest.of(page, size, sort);
        var result = active == null ? commutes.findByOwner_Id(owner, request)
                : commutes.findByOwner_IdAndActive(owner, active, request);
        return new Page(result.map(Commute::view).getContent(), page, size,
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public View get(UUID owner, UUID id) {
        return owned(owner, id).view();
    }

    @Transactional
    View status(UUID owner, UUID id, Status status) {
        var commute = owned(owner, id);
        commute.setActive(status.active());
        commutes.flush();
        return commute.view();
    }

    @Transactional
    void delete(UUID owner, UUID id) {
        commutes.delete(owned(owner, id));
    }

    @Transactional(readOnly = true)
    Preferences preferences(UUID owner, UUID id) {
        return owned(owner, id).preferences();
    }

    @Transactional
    Preferences configure(UUID owner, UUID id, Preferences input) {
        var commute = owned(owner, id);
        commute.configure(input);
        return commute.preferences();
    }

    private Commute owned(UUID owner, UUID id) {
        return commutes.findByIdAndOwner_Id(id, owner)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Commute not found."));
    }
}
