package com.neobank.releaseservice.exception;

public class ReleaseNotFoundException extends RuntimeException {

    public ReleaseNotFoundException(String message) {
        super(message);
    }
}
