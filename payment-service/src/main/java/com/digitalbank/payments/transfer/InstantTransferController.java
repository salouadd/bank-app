package com.digitalbank.payments.transfer;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import com.digitalbank.payments.security.Caller;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

/** Identité de l'appelant = claim userId du JWT vérifié (CONTRAT.md §2), jamais l'en-tête X-User-Id. */
@RestController
@RequestMapping("/payments/transfers/instant")
public class InstantTransferController {
    private final InstantTransferService service;

    public InstantTransferController(InstantTransferService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferDtos.Response send(@AuthenticationPrincipal Jwt jwt,
                                      @RequestHeader("Idempotency-Key") String idempotencyKey,
                                      @Valid @RequestBody SepaRequest req) {
        return service.send(Caller.verified(jwt), idempotencyKey, req);
    }
}