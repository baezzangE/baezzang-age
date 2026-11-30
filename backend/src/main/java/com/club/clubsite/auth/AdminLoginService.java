package com.club.clubsite.auth;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AdminLoginService implements ApplicationRunner {
    enum Result { SUCCESS, INVALID, BLOCKED }

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final String bootstrapEmail;
    private final String bootstrapPassword;

    AdminLoginService(AccountRepository accounts, PasswordEncoder passwords,
                      @Value("${club.admin.email}") String email,
                      @Value("${club.admin.password}") String password) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.bootstrapEmail = email.trim().toLowerCase(Locale.ROOT);
        this.bootstrapPassword = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if ((bootstrapEmail.isBlank() && bootstrapPassword.isBlank()) || accounts.existsByAdminPasswordHashIsNotNull()) return;
        if (bootstrapEmail.length() > 254 || !bootstrapEmail.matches("[^@\\s]+@[^@\\s]+")
                || bootstrapPassword.isBlank() || bootstrapPassword.length() < 12 || !fitsBcrypt(bootstrapPassword)) {
            throw new IllegalArgumentException("Set ADMIN_EMAIL and ADMIN_PASSWORD (at least 12 characters, at most 72 UTF-8 bytes)");
        }

        ClubAccount account = accounts.findForUpdate(bootstrapEmail).orElseGet(() -> new ClubAccount(bootstrapEmail));
        if (account.adminPasswordHash == null) {
            account.adminPasswordHash = passwords.encode(bootstrapPassword);
            accounts.save(account);
        }
    }

    @Transactional
    public Result authenticate(String email, String password) {
        if (!fitsBcrypt(password)) return Result.INVALID;
        ClubAccount account = accounts.findForUpdate(email).orElse(null);
        if (account == null || account.adminPasswordHash == null) return Result.INVALID;

        Instant now = Instant.now();
        if (account.adminLoginBlockedUntil != null && account.adminLoginBlockedUntil.isAfter(now)) {
            return Result.BLOCKED;
        }
        boolean correct = passwords.matches(password, account.adminPasswordHash);
        if (account.adminLoginBlockedUntil != null || correct) {
            account.adminLoginFailures = 0;
            account.adminLoginBlockedUntil = null;
        }
        if (correct) return Result.SUCCESS;
        account.adminLoginFailures = account.adminLoginFailures == null ? 1 : account.adminLoginFailures + 1;
        if (account.adminLoginFailures >= 5) account.adminLoginBlockedUntil = now.plusSeconds(60);
        return Result.INVALID;
    }

    private static boolean fitsBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
