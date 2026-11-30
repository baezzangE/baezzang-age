package com.club.clubsite.auth;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class AuthService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final JavaMailSender mail;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    AuthService(AccountRepository accounts, PasswordEncoder passwords, JavaMailSender mail,
                @Value("${club.mail.from}") String from) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.mail = mail;
        this.from = from;
    }

    @Transactional
    public void requestCode(String email) {
        ClubAccount account = accounts.findForUpdate(email).orElse(null);
        Instant now = Instant.now();
        if (account == null || (account.lastCodeSentAt != null
                && account.lastCodeSentAt.plusSeconds(60).isAfter(now))) {
            return;
        }

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        account.codeHash = passwords.encode(code);
        account.lastCodeSentAt = now;
        account.codeExpiresAt = now.plusSeconds(300);
        account.codeAttempts = 0;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("동아리 사이트 이메일 인증번호");
        message.setText("인증번호는 " + code + "입니다. 5분 이내에 입력해 주세요.");
        try {
            mail.send(message);
        } catch (MailException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email delivery unavailable");
        }
    }

    @Transactional
    public boolean verifyCode(String email, String code) {
        ClubAccount account = accounts.findForUpdate(email).orElse(null);
        if (account == null || account.codeHash == null || !account.codeExpiresAt.isAfter(Instant.now())) {
            return false;
        }

        boolean matched = passwords.matches(code, account.codeHash);
        account.codeAttempts++;
        if (matched || account.codeAttempts >= 5) {
            account.clearCode();
        }
        return matched;
    }
}
