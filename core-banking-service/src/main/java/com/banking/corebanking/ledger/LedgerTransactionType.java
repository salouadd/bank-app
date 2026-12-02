package com.banking.corebanking.ledger;

/**
 * Type de transaction ledger — superset de TransactionType.
 * <p>
 * DEPOSIT et WITHDRAWAL correspondent aux opérations V1.
 * TRANSFER correspond aux virements V2 (deux écritures par virement).
 */
public enum LedgerTransactionType {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER
}
