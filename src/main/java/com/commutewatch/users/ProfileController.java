package com.commutewatch.users;

import java.security.Principal;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users/me")
class ProfileController {

    private final AccountService accounts;

    ProfileController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    AccountService.Profile profile(Principal principal) {
        return accounts.profile(UUID.fromString(principal.getName()));
    }

    @PatchMapping
    AccountService.Profile update(Principal principal, @Valid @RequestBody AccountService.Update input) {
        return accounts.update(UUID.fromString(principal.getName()), input);
    }
}
