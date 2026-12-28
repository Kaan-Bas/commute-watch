package com.commutewatch.commutes;

import java.time.*;
import java.util.*;

import com.commutewatch.planning.PlanningService.Route;
import com.commutewatch.planning.Station;
import com.commutewatch.users.Account;
import jakarta.persistence.EntityManager;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Profile("demo")
@Component
public class ScenarioCommute {
    private final EntityManager entities;

    ScenarioCommute(EntityManager entities) {
        this.entities = entities;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public MonitoringCandidates.Candidate create(UUID owner) {
        var route = new Route(new Station("ASD", "Amsterdam Centraal", null, null, null),
                new Station("UT", "Utrecht Centraal", null, null, null));
        var schedule = new Schedule(LocalTime.of(8, 0), Schedule.Basis.DEPARTURE, Set.of(DayOfWeek.MONDAY),
                30, 10, true);
        var commute = new Commute(entities.getReference(Account.class, owner),
                new CommuteDto.Write("Simulation", "ASD", "UT", true, schedule, 5), route);
        commute.configure(new CommuteDto.Preferences(true, true, true, true, true, false, 5));
        entities.persist(commute);
        entities.flush();
        return new MonitoringCandidates.Candidate(commute.view(), commute.preferences(), commute.version());
    }
}
