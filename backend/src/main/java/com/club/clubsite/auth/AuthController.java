package com.club.clubsite.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class AuthController {
    private final AuthService auth;
    private final SecurityContextRepository contexts;
    private final String notionUrl;
    private final Set<String> publisherEmails;

    AuthController(AuthService auth, SecurityContextRepository contexts,
                   @Value("${club.archive.url:}") String notionUrl,
                   @Value("${club.activities.publisher-emails:}") String publisherEmails) {
        this.auth = auth;
        this.contexts = contexts;
        this.notionUrl = notionUrl;
        this.publisherEmails = Arrays.stream(publisherEmails.split(","))
                .map(String::strip)
                .filter(email -> !email.isEmpty())
                .map(AuthController::normalize)
                .collect(Collectors.toUnmodifiableSet());
    }

    @GetMapping("/auth/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @PostMapping("/auth/email/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestCode(@Valid @RequestBody EmailInput input) {
        auth.requestCode(normalize(input.email()));
    }

    @PostMapping("/auth/email/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verifyCode(@Valid @RequestBody CodeInput input, HttpServletRequest request, HttpServletResponse response) {
        String email = normalize(input.email());
        if (!auth.verifyCode(email, input.code())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        login(email, request, response);
    }

    @GetMapping("/auth/session")
    Map<String, Boolean> session(HttpServletRequest request) {
        return Map.of("publisher", request.isUserInRole("PUBLISHER"));
    }

    @GetMapping("/archive")
    Map<String, String> archive() {
        if (notionUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Archive URL is not configured");
        }
        return Map.of("url", notionUrl);
    }

    private void login(String email, HttpServletRequest request, HttpServletResponse response) {
        request.getSession();
        request.changeSessionId();
        new HttpSessionCsrfTokenRepository().saveToken(null, request, response);
        var authorities = new ArrayList<SimpleGrantedAuthority>();
        authorities.add(new SimpleGrantedAuthority("ROLE_MEMBER"));
        if (publisherEmails.contains(email)) {
            authorities.add(new SimpleGrantedAuthority("ROLE_PUBLISHER"));
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                email, null, authorities));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    private static String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    record EmailInput(@NotBlank @Email @Size(max = 254) String email) {}
    record CodeInput(@NotBlank @Email @Size(max = 254) String email, @NotNull @Pattern(regexp = "[0-9]{6}") String code) {}
}
