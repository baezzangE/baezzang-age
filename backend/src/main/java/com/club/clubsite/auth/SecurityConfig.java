package com.club.clubsite.auth;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

@Configuration
class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityContextRepository securityContexts() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository contexts) throws Exception {
        var defaultDenied = new AccessDeniedHandlerImpl();
        return http
                .securityContext(context -> context.securityContextRepository(contexts))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/api/activities",
                                "/api/activities/years", "/api/activity-photos/{id}", "/activity-photos/{id}",
                                "/api/admin/session", "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/activity-photos/{id}", "/activity-photos/{id}").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/email/request", "/api/auth/email/verify", "/api/admin/session").permitAll()
                        .requestMatchers(HttpMethod.DELETE, "/api/admin/session").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/activities", "/api/admin/activities", "/api/admin/activities/import").hasRole("PUBLISHER")
                        .requestMatchers(HttpMethod.PUT, "/api/activities/{id}", "/api/admin/activities/{id}").hasRole("PUBLISHER")
                        .requestMatchers(HttpMethod.DELETE, "/api/activities/{id}", "/api/admin/activities/{id}").hasRole("PUBLISHER")
                        .requestMatchers("/api/admin/archive/**").hasRole("PUBLISHER")
                        .requestMatchers(HttpMethod.GET, "/api/auth/session").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/archive", "/api/archive/download", "/api/archive/files/{id}").hasRole("MEMBER")
                        .requestMatchers(HttpMethod.HEAD, "/api/archive/files/{id}").hasRole("MEMBER")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, cause) -> {
                            if (isActivityApi(request)) writeError(response, 401, "관리자 로그인이 필요해요.");
                            else response.setStatus(401);
                        })
                        .accessDeniedHandler((request, response, cause) -> {
                            if (isActivityApi(request)) writeError(response, 403, "권한 또는 CSRF 토큰을 확인해 주세요.");
                            else defaultDenied.handle(request, response, cause);
                        }))
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
                .build();
    }

    private static boolean isActivityApi(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/api/activities") || path.startsWith("/api/activities/") || path.startsWith("/api/admin/");
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
