package com.neobank.coachservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Secret TOTP d'un utilisateur (chiffré) et état de son enrôlement. */
@Entity
@Table(name = "user_totp_credentials")
public class UserTotpCredential {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "secret_ciphertext", nullable = false, length = 512)
    private String secretCiphertext;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "last_used_step")
    private Long lastUsedStep;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "enabled_at")
    private Instant enabledAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UserTotpCredential() {
    }

    public UserTotpCredential(UUID userId, String secretCiphertext) {
        this.userId = userId;
        this.secretCiphertext = secretCiphertext;
    }

    /** Nouvel enrôlement (secret régénéré) : tout l'état précédent est oublié. */
    public void restartEnrollment(String newSecretCiphertext) {
        this.secretCiphertext = newSecretCiphertext;
        this.enabled = false;
        this.enabledAt = null;
        this.lastUsedStep = null;
        this.failedAttempts = 0;
        this.lockedUntil = null;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void enable(long usedStep) {
        this.enabled = true;
        this.enabledAt = Instant.now();
        this.lastUsedStep = usedStep;
        this.failedAttempts = 0;
        this.updatedAt = Instant.now();
    }

    public void recordSuccess(long usedStep) {
        this.lastUsedStep = usedStep;
        this.failedAttempts = 0;
        this.lockedUntil = null;
        this.updatedAt = Instant.now();
    }

    /** @return vrai si ce nouvel échec déclenche le verrouillage temporaire. */
    public boolean recordFailure(int maxFailures, Instant lockUntil) {
        this.failedAttempts++;
        this.updatedAt = Instant.now();
        if (this.failedAttempts >= maxFailures) {
            this.failedAttempts = 0;
            this.lockedUntil = lockUntil;
            return true;
        }
        return false;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    public UUID getUserId() { return userId; }
    public String getSecretCiphertext() { return secretCiphertext; }
    public boolean isEnabled() { return enabled; }
    public Long getLastUsedStep() { return lastUsedStep; }
    public int getFailedAttempts() { return failedAttempts; }
    public Instant getLockedUntil() { return lockedUntil; }
    public Instant getEnabledAt() { return enabledAt; }
}
