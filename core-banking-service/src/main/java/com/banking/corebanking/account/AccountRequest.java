package com.banking.corebanking.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record AccountRequest(
        @NotBlank @Size(max = 34) String accountNumber,
        @NotNull UUID customerId,
        @NotNull AccountType accountType,
        @NotNull CurrencyCode currency
) {
}
