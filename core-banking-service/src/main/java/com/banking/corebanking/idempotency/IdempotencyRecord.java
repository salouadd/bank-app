package com.banking.corebanking.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

/**
 * Enregistrement d'idempotence pour les opérations financières (dépôt, retrait, virement).
 * <p>
 * La contrainte unique sur (idempotency_key, operation) garantit qu'une même clé ne peut
 * être utilisée que pour le même type d'opération, même en cas d'appels concurrents.
 */
@Entity
@Table(
        name = "idempotency_record",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_idempotency_key_operation",
                columnNames = {"idempotency_key", "operation"}
        )
)
public class IdempotencyRecord {

    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, length = 255)
    private String idempotencyKey;

    @Column(nullable = false, length = 50)
    private String operation;

    /** SHA-256 hex du corps de la requête, pour détecter les requêtes différentes. */
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    /** Identifiant du résultat produit (transaction ou virement). */
    @Column(name = "result_id", nullable = false)
    private UUID resultId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyRecord() {
    }

    public IdempotencyRecord(String idempotencyKey, String operation, String requestHash, UUID resultId) {
        this.id = UUID.randomUUID();
        this.idempotencyKey = idempotencyKey;
        this.operation = operation;
        this.requestHash = requestHash;
        this.resultId = resultId;
    }

    @PrePersist
    void initializeCreatedAt() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getOperation() { return operation; }
    public String getRequestHash() { return requestHash; }
    public UUID getResultId() { return resultId; }
    public Instant getCreatedAt() { return createdAt; }
}
