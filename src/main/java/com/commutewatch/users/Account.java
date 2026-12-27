package com.commutewatch.users;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "users")
public class Account {

    enum Role { USER, ADMIN }
    enum Status { ACTIVE, DISABLED }

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;
    String firstName;
    String lastName;
    String email;
    String passwordHash;
    @Enumerated(EnumType.STRING)
    Role role = Role.USER;
    @Enumerated(EnumType.STRING)
    Status status = Status.ACTIVE;
    @CreationTimestamp
    Instant createdAt;
    @UpdateTimestamp
    Instant updatedAt;

    protected Account() {}

    Account(String firstName, String lastName, String email, String passwordHash) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.passwordHash = passwordHash;
    }
}
