package com.neobank.coachservice.exception;

/** Opération soumise à l'authentification forte alors que l'utilisateur n'a pas activé la double authentification. */
public class ScaEnrollmentRequiredException extends RuntimeException {
    public ScaEnrollmentRequiredException() {
        super("Activez la double authentification (application d'authentification) pour cette opération.");
    }
}
