package com.neobank.releaseservice.exception;

/** Transition de statut impossible, ou versionCode déjà utilisé / inférieur à la dernière version. */
public class ReleaseConflictException extends RuntimeException {

    public ReleaseConflictException(String message) {
        super(message);
    }
}
