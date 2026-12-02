package com.banking.corebanking.ledger;

import com.banking.corebanking.transaction.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_transaction")
public class LedgerTransaction {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String reference;

    /**
     * Type de transaction : DEPOSIT, WITHDRAWAL ou TRANSFER.
     * La colonne DB autorise les trois valeurs (migration V2).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 20)
    private LedgerTransactionType transactionType;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerTransaction() {
    }

    public LedgerTransaction(String reference, LedgerTransactionType transactionType, String description) {
        this.id = UUID.randomUUID();
        this.reference = reference;
        this.transactionType = transactionType;
        this.description = description;
    }

    @PrePersist
    void initializeCreatedAt() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public String getReference() { return reference; }
    public LedgerTransactionType getTransactionType() { return transactionType; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
