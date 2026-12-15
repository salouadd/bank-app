package com.digitalbank.payments.beneficiary;

import com.digitalbank.payments.beneficiary.BeneficiaryDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import com.digitalbank.payments.security.Caller;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** Identité de l'appelant = claim userId du JWT vérifié (CONTRAT.md §2), jamais l'en-tête X-User-Id. */
@RestController
@RequestMapping("/payments/beneficiaries")
public class BeneficiaryController {
    private final BeneficiaryService service;

    public BeneficiaryController(BeneficiaryService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Response add(@AuthenticationPrincipal Jwt jwt,
                        @Valid @RequestBody CreateRequest req) {
        return service.add(Caller.verified(jwt).userId(), req);
    }

    @GetMapping
    public List<Response> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(Caller.from(jwt).userId());
    }
}