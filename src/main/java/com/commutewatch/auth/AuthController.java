package com.commutewatch.auth;

import com.commutewatch.users.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    record Login(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    record Token(String headerName, String token) {}

    private final AccountService accounts;
    private final AuthenticationManager authentication;
    private final SecurityContextRepository contexts;

    AuthController(AccountService accounts, AuthenticationManager authentication, SecurityContextRepository contexts) {
        this.accounts = accounts;
        this.authentication = authentication;
        this.contexts = contexts;
    }

    @GetMapping("/csrf")
    Token csrf(CsrfToken csrf) {
        return new Token(csrf.getHeaderName(), csrf.getToken());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    AccountService.Profile register(@Valid @RequestBody AccountService.Registration input) {
        return accounts.register(input);
    }

    @PostMapping("/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(@Valid @RequestBody Login input, HttpServletRequest request, HttpServletResponse response) {
        var context = SecurityContextHolder.createEmptyContext();
        try {
            context.setAuthentication(authentication.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(input.email(), input.password())));
        } catch (AuthenticationException rejected) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        }
        // Discard both the pre-login session ID and its CSRF token.
        var previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
