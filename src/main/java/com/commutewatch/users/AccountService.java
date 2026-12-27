package com.commutewatch.users;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import jakarta.validation.constraints.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class AccountService implements UserDetailsService {

    public record Registration(@NotBlank @Size(max = 80) String firstName,
                               @NotBlank @Size(max = 80) String lastName,
                               @NotBlank @Email @Size(max = 254) String email,
                               @NotBlank @Size(min = 15, max = 128) String password) {
        public Registration {
            email = normalize(email);
        }

        @Override public String toString() { return "Registration[redacted]"; }
    }

    record Update(@Size(max = 80) @Pattern(regexp = ".*\\S.*") String firstName,
                  @Size(max = 80) @Pattern(regexp = ".*\\S.*") String lastName,
                  @Email @Size(min = 1, max = 254) String email) {
        Update {
            email = normalize(email);
        }
    }

    public record Profile(UUID id, String firstName, String lastName, String email,
                          String role, String status, Instant createdAt, Instant updatedAt) {
        static Profile of(Account user) {
            return new Profile(user.id, user.firstName, user.lastName, user.email,
                    user.role.name(), user.status.name(), user.createdAt, user.updatedAt);
        }
    }

    private final AccountRepository accounts;
    private final PasswordEncoder encoder;

    AccountService(AccountRepository accounts, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.encoder = encoder;
    }

    public static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public Profile register(Registration input) {
        var user = new Account(input.firstName().strip(), input.lastName().strip(), input.email(),
                encoder.encode(input.password()));
        return save(user);
    }

    Profile profile(UUID id) {
        return Profile.of(current(id));
    }

    public boolean isActive(UUID id) {
        return accounts.existsByIdAndStatus(id, Account.Status.ACTIVE);
    }

    @Transactional
    public Profile update(UUID id, Update input) {
        var user = current(id);
        if (input.firstName() == null && input.lastName() == null && input.email() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide at least one profile field.");
        }
        if (input.firstName() != null) user.firstName = input.firstName().strip();
        if (input.lastName() != null) user.lastName = input.lastName().strip();
        if (input.email() != null) user.email = input.email();
        return save(user);
    }

    private Account current(UUID id) {
        return accounts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private Profile save(Account user) {
        try {
            return Profile.of(accounts.saveAndFlush(user));
        } catch (DataIntegrityViolationException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account details are unavailable.");
        }
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        var user = accounts.findByEmail(normalize(email))
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials."));
        return User.withUsername(user.id.toString()).password(user.passwordHash)
                .roles(user.role.name()).disabled(user.status != Account.Status.ACTIVE).build();
    }
}
