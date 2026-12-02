package com.banking.corebanking.internal;

import com.banking.corebanking.security.AccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Routes appelées par les autres services sur le réseau interne. {@code /api/v1/internal/**} est bloqué au
 * gateway pour tout le monde (CONTRAT.md §4.7).
 */
@RestController
@RequestMapping("/api/v1/internal")
@Tag(name = "Internal", description = "Appels de service à service (bloqués au gateway)")
public class InternalController {

    private final InflowService inflowService;
    private final AccessGuard accessGuard;

    public InternalController(InflowService inflowService, AccessGuard accessGuard) {
        this.inflowService = inflowService;
        this.accessGuard = accessGuard;
    }

    /**
     * Entrées d'argent d'un utilisateur, pour financial-coach-service (détection du salaire, CONTRAT.md §5).
     * Le Coach retransmet le JWT de l'utilisateur : {@code userId} du chemin doit être le sien (sinon 404).
     */
    @GetMapping("/users/{userId}/inflows")
    @Operation(summary = "Entrées d'argent (dépôts, virements reçus) d'un utilisateur depuis une date — pour le Coach")
    public List<InflowItem> inflows(@PathVariable UUID userId,
                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate since) {
        accessGuard.checkCustomer(userId);
        return inflowService.inflows(userId, since);
    }
}
