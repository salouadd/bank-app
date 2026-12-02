package com.banking.corebanking.security;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountRepository;
import com.banking.corebanking.exception.ResourceNotFoundException;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Contrôle de propriété (CONTRAT.md §4.2) : un client ({@code ROLE_USER}) ne voit et n'utilise que SES comptes,
 * c'est-à-dire ceux dont {@code customerId} est égal au claim {@code userId} de son JWT.
 * {@code ROLE_ADMIN} et {@code ROLE_OPERATOR} (back-office) ne sont pas limités.
 *
 * <p>Un compte qui existe mais appartient à quelqu'un d'autre donne exactement la même réponse qu'un compte
 * inexistant (404, même message) : on ne révèle jamais qu'une ressource existe.
 */
@Component
public class AccessGuard {

    private final AccountRepository accountRepository;

    public AccessGuard(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    /** ADMIN (JWT ou Basic) ou OPERATOR (Basic) : accès à tous les comptes. */
    public boolean isPrivileged() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        for (GrantedAuthority authority : auth.getAuthorities()) {
            String name = authority.getAuthority();
            if ("ROLE_ADMIN".equals(name) || "ROLE_OPERATOR".equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Compte de service de Payments (HTTP Basic) : n'a droit qu'au remboursement depuis le compte SEPA sortant. */
    public boolean isPaymentService() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_PAYMENT_SERVICE".equals(a.getAuthority()));
    }

    /** Claim "userId" du JWT de l'appelant (seul identifiant d'utilisateur commun, CONTRAT.md §2), si présent. */
    public Optional<UUID> currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            String userId = jwtAuth.getToken().getClaimAsString("userId");
            if (userId != null && !userId.isBlank()) {
                try {
                    return Optional.of(UUID.fromString(userId));
                } catch (IllegalArgumentException ignored) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    /** userId de l'appelant ; 400 s'il n'y en a pas (ex. compte Basic de back-office sur une route « mes comptes »). */
    public UUID requireCurrentUserId() {
        return currentUserId().orElseThrow(() ->
                new IllegalArgumentException("This route requires a user JWT with a userId claim"));
    }

    /** Le compte doit appartenir à l'appelant (sauf back-office), sinon 404. */
    public void checkAccount(UUID accountId) {
        if (isPrivileged()) {
            return;
        }
        UUID userId = currentUserId().orElse(null);
        boolean owned = userId != null && accountRepository.findById(accountId)
                .map(Account::getCustomerId)
                .filter(userId::equals)
                .isPresent();
        if (!owned) {
            throw new ResourceNotFoundException("Account not found: " + accountId);
        }
    }

    /** L'appelant est-il ce client (ou du back-office) ? */
    public boolean canAccessCustomer(UUID customerId) {
        return isPrivileged() || currentUserId().map(id -> id.equals(customerId)).orElse(false);
    }

    /** Liste de comptes d'un client : seulement les siens (sauf back-office), sinon 404. */
    public void checkCustomer(UUID customerId) {
        if (!canAccessCustomer(customerId)) {
            throw new ResourceNotFoundException("Customer not found: " + customerId);
        }
    }

    /**
     * Ressource liée à plusieurs comptes (virement, transaction ledger) : visible si AU MOINS un des comptes
     * appartient à l'appelant (sauf back-office), sinon 404 avec le message fourni.
     */
    public void checkAnyAccount(Collection<UUID> accountIds, String notFoundMessage) {
        if (isPrivileged()) {
            return;
        }
        UUID userId = currentUserId().orElse(null);
        boolean owned = userId != null && accountIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .map(accountRepository::findById)
                .flatMap(Optional::stream)
                .anyMatch(account -> userId.equals(account.getCustomerId()));
        if (!owned) {
            throw new ResourceNotFoundException(notFoundMessage);
        }
    }
}
