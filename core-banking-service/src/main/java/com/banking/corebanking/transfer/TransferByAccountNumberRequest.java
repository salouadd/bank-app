package com.banking.corebanking.transfer;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Virement désigné par numéros de compte (IBAN), utilisé par Payments (CONTRAT.md §5) : Payments ne connaît
 * que des IBAN et ne peut pas lire le compte destinataire d'un autre client pour en obtenir l'identifiant.
 */
public record TransferByAccountNumberRequest(
        @NotBlank(message = "sourceAccountNumber is required")
        @Size(max = 42)
        String sourceAccountNumber,

        @NotBlank(message = "destinationAccountNumber is required")
        @Size(max = 42)
        String destinationAccountNumber,

        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be strictly positive")
        @Digits(integer = 17, fraction = 2, message = "amount cannot have more than two decimal places")
        BigDecimal amount,

        @NotBlank(message = "description is required")
        @Size(max = 255)
        String description
) {
}
