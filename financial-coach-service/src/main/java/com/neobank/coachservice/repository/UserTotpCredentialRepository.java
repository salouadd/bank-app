package com.neobank.coachservice.repository;

import com.neobank.coachservice.model.UserTotpCredential;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserTotpCredentialRepository extends JpaRepository<UserTotpCredential, UUID> {

    /** Verrou de ligne : deux vérifications simultanées ne peuvent pas accepter le même code (anti-rejeu). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from UserTotpCredential c where c.userId = :userId")
    Optional<UserTotpCredential> findByUserIdForUpdate(@Param("userId") UUID userId);

    @Modifying
    @Query("delete from UserTotpCredential c where c.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
