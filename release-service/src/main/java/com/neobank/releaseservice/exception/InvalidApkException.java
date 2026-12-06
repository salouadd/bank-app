package com.neobank.releaseservice.exception;

/** APK refusé à l'envoi (format, package, signature...). Le message est sûr à renvoyer au client. */
public class InvalidApkException extends RuntimeException {

    public InvalidApkException(String message) {
        super(message);
    }
}
