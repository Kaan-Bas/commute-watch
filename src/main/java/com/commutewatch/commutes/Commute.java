package com.commutewatch.commutes;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

import com.commutewatch.planning.PlanningService.Route;
import com.commutewatch.planning.Station;
import com.commutewatch.users.Account;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.EmbeddedColumnNaming;
import org.hibernate.annotations.UpdateTimestamp;

import static com.commutewatch.commutes.CommuteDto.*;

@Entity
@Table(name = "commutes")
class Commute {

    @Embeddable
    record Place(String code, String name, Double latitude, Double longitude, String uic) {
        Place(Station s) {
            this(s.code(), s.name(), s.latitude(), s.longitude(), s.uicCode());
        }

        Station station() {
            return new Station(code, name, latitude, longitude, uic);
        }
    }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", updatable = false)
    private Account owner;
    @Version
    private long version;
    @CreationTimestamp
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;

    private String name;
    private boolean active;
    @Embedded @EmbeddedColumnNaming("origin_%s")
    private Place origin;
    @Embedded @EmbeddedColumnNaming("destination_%s")
    private Place destination;

    private LocalTime preferredTime;
    @Enumerated(EnumType.STRING)
    private Schedule.Basis basis;
    private int travelDays;
    private int minutesBefore;
    private int minutesAfter;
    private boolean scheduleEnabled;
    private int delayThresholdMinutes;
    private boolean delays;
    private boolean cancellations;
    private boolean disruptions;
    private boolean weather;
    private boolean inApp;
    private boolean email;

    protected Commute() {}

    long version() {
        return version;
    }

    Commute(Account owner, Write input, Route route) {
        this.owner = owner;
        replace(input, route);
    }

    void replace(Write input, Route route) {
        name = input.name().strip();
        active = input.active();
        origin = new Place(route.origin());
        destination = new Place(route.destination());
        delayThresholdMinutes = input.delayThresholdMinutes();
        var schedule = input.schedule();
        preferredTime = schedule.preferredTime();
        basis = schedule.basis();
        travelDays = schedule.dayMask();
        minutesBefore = schedule.minutesBefore();
        minutesAfter = schedule.minutesAfter();
        scheduleEnabled = schedule.enabled();
    }

    void setActive(boolean active) {
        this.active = active;
    }

    void configure(Preferences input) {
        delays = input.delays();
        cancellations = input.cancellations();
        disruptions = input.disruptions();
        weather = input.weather();
        inApp = input.inApp();
        email = input.email();
        delayThresholdMinutes = input.delayThresholdMinutes();
    }

    Preferences preferences() {
        return new Preferences(delays, cancellations, disruptions, weather, inApp, email, delayThresholdMinutes);
    }

    View view() {
        var schedule = new Schedule(preferredTime, basis, Schedule.daysFrom(travelDays),
                minutesBefore, minutesAfter, scheduleEnabled);
        return new View(id, name, origin.station(), destination.station(), active, schedule,
                delayThresholdMinutes, createdAt, updatedAt);
    }
}
