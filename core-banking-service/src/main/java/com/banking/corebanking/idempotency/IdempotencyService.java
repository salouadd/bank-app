package com.banking.corebanking.idempotency;

import com.banking.corebanking.exception.IdempotencyConflictException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Service d'idempotence générique.
 * <p>
 * Comportement :
 * <ul>
 *   <li>Même clé + même requête → renvoie le resultId initial sans rejouer.</li>
 *   <li>Même clé + requête différente → {@link IdempotencyConflictException} 409.</li>
 *   <li>Clé absente → exécute l'opération et enregistre le résultat.</li>
 *   <li>Échec de l'opération → ne persiste pas la clé (rollback de la transaction englobante).</li>
 * </ul>
 */
@Service
public class IdempotencyService {

    private final IdempotencyRepository idempotencyRepository;

    public IdempotencyService(IdempotencyRepository idempotencyRepository) {
        this.idempotencyRepository = idempotencyRepository;
    }

    /**
     * Exécute {@code operation} de façon idempotente.
     *
     * @param idempotencyKey clé fournie par le client (peut être null → aucune idempotence)
     * @param operationName  nom de l'opération, ex. "DEPOSIT"
     * @param requestBody    corps de la requête sérialisé (pour calcul du hash)
     * @param operation      fournisseur qui exécute l'opération et retourne le resultId
     * @return le resultId (nouveau ou déjà enregistré)
     */
    public UUID executeIdempotent(String idempotencyKey, String operationName,
                                  String requestBody, Supplier<UUID> operation) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            // Pas de clé → on exécute sans idempotence (compatibilité V1)
            return operation.get();
        }

        String hash = sha256(requestBody);
        Optional<IdempotencyRecord> existing =
                idempotencyRepository.findByIdempotencyKeyAndOperation(idempotencyKey, operationName);

        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(hash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key '" + idempotencyKey + "' was already used with a different request body");
            }
            // Même requête → retourner le résultat existant sans rejouer
            return record.getResultId();
        }

        // Première fois → exécuter puis persister
        UUID resultId = operation.get();
        idempotencyRepository.save(new IdempotencyRecord(idempotencyKey, operationName, hash, resultId));
        return resultId;
    }

    // -------------------------------------------------------------------------

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
