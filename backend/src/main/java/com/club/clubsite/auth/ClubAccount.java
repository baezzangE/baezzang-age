package com.club.clubsite.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
class ClubAccount {
    @Id
    @Column(length = 254)
    String email;

    @Column(length = 60)
    String codeHash;

    Instant codeExpiresAt;
    Instant lastCodeSentAt;
    int codeAttempts;

    protected ClubAccount() {}

    void clearCode() {
        codeHash = null;
        codeExpiresAt = null;
        codeAttempts = 0;
    }
}
