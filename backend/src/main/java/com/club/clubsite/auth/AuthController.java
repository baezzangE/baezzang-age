package com.club.clubsite.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
    private final AdminLoginService admin;

    AuthController(AuthService auth, SecurityContextRepository contexts, AdminLoginService admin,
                   @Value("${club.archive.url:}") String notionUrl) {
        this.auth = auth;
        this.contexts = contexts;
        this.notionUrl = notionUrl;
        this.admin = admin;
    }

    @GetMapping("/auth/csrf")
    ResponseEntity<Map<String, String>> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("headerName", token.getHeaderName(), "token", token.getToken()));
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
        login(email, false, request, response);
    }

    @GetMapping("/auth/session")
    Map<String, Boolean> session(HttpServletRequest request) {
        return Map.of("publisher", request.isUserInRole("PUBLISHER"));
    }

    @GetMapping("/admin/session")
    Map<String, Boolean> adminSession(HttpServletRequest request) {
        return Map.of("loggedIn", request.isUserInRole("PUBLISHER"));
    }

    @PostMapping("/admin/session")
    Map<String, Boolean> adminLogin(@Valid @RequestBody AdminInput input, HttpServletRequest request,
                                    HttpServletResponse response) {
        String email = normalize(input.email().strip());
        switch (admin.authenticate(email, input.password())) {
            case INVALID -> throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호를 확인해 주세요.");
            case BLOCKED -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 로그인해 주세요.");
            case SUCCESS -> login(email, true, request, response);
        }
        return Map.of("loggedIn", true);
    }

    @DeleteMapping("/admin/session")
    Map<String, Boolean> adminLogout(HttpServletRequest request, HttpServletResponse response) {
        var handler = new org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler();
        handler.setSecurityContextRepository(contexts);
        handler.logout(request, response, SecurityContextHolder.getContext().getAuthentication());
        return Map.of("loggedIn", false);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handleError(ResponseStatusException error) {
        String message = error.getReason() == null ? "인증 정보를 확인해 주세요." : error.getReason();
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", message));
    }

    @GetMapping("/archive")
    Map<String, String> archive() {
        if (notionUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Archive URL is not configured");
        }
        return Map.of("url", notionUrl);
    }

    private void login(String email, boolean publisher, HttpServletRequest request, HttpServletResponse response) {
        request.getSession();
        request.changeSessionId();
        new HttpSessionCsrfTokenRepository().saveToken(null, request, response);
        var authorities = new ArrayList<SimpleGrantedAuthority>();
        authorities.add(new SimpleGrantedAuthority("ROLE_MEMBER"));
        if (publisher) {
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

    record AdminInput(@NotBlank @Email @Size(max = 254) String email,
                      @NotBlank @Size(max = 72) String password) {
        AdminInput {
            if (email != null) email = email.strip();
        }
    }
    record EmailInput(@NotBlank @Email @Size(max = 254) String email) {}
    record CodeInput(@NotBlank @Email @Size(max = 254) String email, @NotNull @Pattern(regexp = "[0-9]{6}") String code) {}
}
