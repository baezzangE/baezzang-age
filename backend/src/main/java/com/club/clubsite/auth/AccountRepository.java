package com.club.clubsite.auth;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface AccountRepository extends JpaRepository<ClubAccount, String> {
    boolean existsByAdminPasswordHashIsNotNull();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from ClubAccount a where a.email = :email")
    Optional<ClubAccount> findForUpdate(String email);
}
