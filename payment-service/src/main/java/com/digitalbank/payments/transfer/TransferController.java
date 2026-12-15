package com.digitalbank.payments.transfer;

import com.digitalbank.payments.transfer.TransferDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import com.digitalbank.payments.security.Caller;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** Identité de l'appelant = claim userId du JWT vérifié (CONTRAT.md §2), jamais l'en-tête X-User-Id. */
@RestController
@RequestMapping("/payments/transfers")
public class TransferController {
    private final TransferService service;
    private final TransferQueryService queries;

    public TransferController(TransferService service, TransferQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @PostMapping("/internal")
    @ResponseStatus(HttpStatus.CREATED)
    public Response internal(@AuthenticationPrincipal Jwt jwt,
                             @RequestHeader("Idempotency-Key") String idempotencyKey,
                             @Valid @RequestBody Request req) {
        return service.transfer(Caller.verified(jwt), idempotencyKey, req);
    }

    @GetMapping("/{id}")
    public Response get(@AuthenticationPrincipal Jwt jwt,
                        @PathVariable UUID id) {
        return queries.get(Caller.from(jwt).userId(), id);
    }

    @GetMapping
    public List<Response> list(@AuthenticationPrincipal Jwt jwt) {
        return queries.list(Caller.from(jwt).userId());
    }
}