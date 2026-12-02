package com.banking.corebanking.account;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountBalanceResponse(UUID accountId, BigDecimal balance, CurrencyCode currency) {
    public static AccountBalanceResponse from(Account account) {
        return new AccountBalanceResponse(account.getId(), account.getBalance(), account.getCurrency());
    }
}
