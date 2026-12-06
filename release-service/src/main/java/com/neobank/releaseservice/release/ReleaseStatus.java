package com.neobank.releaseservice.release;

/** DRAFT → PUBLISHED → REVOKED ; un brouillon peut aussi être révoqué directement. */
public enum ReleaseStatus {
    DRAFT,
    PUBLISHED,
    REVOKED
}
