-- ============================================================
-- Migration V2 : virements, idempotence, index de pagination
-- Compatible avec une base V1 existante (aucune donnée perdue)
-- ============================================================

-- 1. Étendre transaction_type pour le ledger (TRANSFER n'était pas dans le CHECK V1)
ALTER TABLE ledger_transaction
    DROP CONSTRAINT IF EXISTS ledger_transaction_transaction_type_check;
ALTER TABLE ledger_transaction
    ADD CONSTRAINT ledger_transaction_transaction_type_check
        CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER'));

-- 2. Étendre transaction_type pour les transactions bancaires
ALTER TABLE bank_transaction
    DROP CONSTRAINT IF EXISTS bank_transaction_transaction_type_check;
ALTER TABLE bank_transaction
    ADD CONSTRAINT bank_transaction_transaction_type_check
        CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER_DEBIT', 'TRANSFER_CREDIT'));

-- 3. Colonne optionnelle transfer_reference sur bank_transaction (NULL pour DEPOSIT/WITHDRAWAL)
ALTER TABLE bank_transaction
    ADD COLUMN IF NOT EXISTS transfer_reference VARCHAR(64);

-- Index supplémentaires pour la pagination et les filtres V2
CREATE INDEX IF NOT EXISTS idx_bank_transaction_type
    ON bank_transaction(transaction_type);

CREATE INDEX IF NOT EXISTS idx_bank_transaction_created
    ON bank_transaction(created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ledger_entry_account
    ON ledger_entry(account_id);

CREATE INDEX IF NOT EXISTS idx_ledger_entry_created
    ON ledger_entry(created_at DESC);

-- 4. Table des virements
CREATE TABLE transfer (
    id              UUID PRIMARY KEY,
    idempotency_key VARCHAR(255) NOT NULL,
    source_account_id      UUID NOT NULL REFERENCES bank_account(id),
    destination_account_id UUID NOT NULL REFERENCES bank_account(id),
    amount          NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    currency        VARCHAR(3)     NOT NULL,
    description     VARCHAR(255)   NOT NULL,
    status          VARCHAR(20)    NOT NULL CHECK (status IN ('COMPLETED', 'FAILED')),
    created_at      TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uk_transfer_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_transfer_source
    ON transfer(source_account_id);
CREATE INDEX IF NOT EXISTS idx_transfer_destination
    ON transfer(destination_account_id);

-- 5. Table d'idempotence pour dépôts, retraits et virements
CREATE TABLE idempotency_record (
    id              UUID PRIMARY KEY,
    idempotency_key VARCHAR(255) NOT NULL,
    operation       VARCHAR(50)  NOT NULL,  -- 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER'
    request_hash    VARCHAR(64)  NOT NULL,  -- SHA-256 hex du corps de la requête
    result_id       UUID         NOT NULL,  -- id du résultat (transaction ou transfer)
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_idempotency_key_operation UNIQUE (idempotency_key, operation)
);
