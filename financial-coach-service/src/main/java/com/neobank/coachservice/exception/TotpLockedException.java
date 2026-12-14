package com.neobank.coachservice.exception;

import java.time.Instant;

/** Trop de codes faux : vérifications bloquées jusqu'à {@link #getLockedUntil()}. */
public class TotpLockedException extends RuntimeException {

    private final Instant lockedUntil;

    public TotpLockedException(Instant lockedUntil) {
        super("Trop de codes erronés : la validation est bloquée pendant 15 minutes.");
        this.lockedUntil = lockedUntil;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }
}
