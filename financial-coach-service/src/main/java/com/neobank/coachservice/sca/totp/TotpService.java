package com.neobank.coachservice.sca.totp;

import com.neobank.coachservice.dto.ScaDTOs.TotpEnrollmentResponse;
import com.neobank.coachservice.dto.ScaDTOs.TotpStatusResponse;
import com.neobank.coachservice.exception.ScaVerificationFailedException;
import com.neobank.coachservice.exception.TotpLockedException;
import com.neobank.coachservice.model.UserTotpCredential;
import com.neobank.coachservice.repository.UserTotpCredentialRepository;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

/**
 * Enrôlement et vérification des codes TOTP d'un utilisateur.
 * <ul>
 *   <li>Le secret est généré ici, montré une seule fois (QR code) puis stocké chiffré.</li>
 *   <li>L'enrôlement n'est actif qu'après un premier code valide (preuve que l'application est bien configurée).</li>
 *   <li>Un code ne sert qu'une fois : un pas de temps déjà accepté est refusé (anti-rejeu).</li>
 *   <li>Après {@link #MAX_FAILURES} codes faux, toute vérification est bloquée {@link #LOCK_DURATION}
 *       (sinon 5 essais par intention × intentions illimitées permettraient de deviner un code).</li>
 * </ul>
 */
public class TotpService {

    static final int MAX_FAILURES = 10;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserTotpCredentialRepository repository;
    private final TotpSecretCipher cipher;
    private final SecureRandom random;
    private final Clock clock;
    private final String issuer;

    public TotpService(UserTotpCredentialRepository repository, TotpSecretCipher cipher,
                       SecureRandom random, Clock clock, String issuer) {
        this.repository = repository;
        this.cipher = cipher;
        this.random = random;
        this.clock = clock;
        this.issuer = issuer;
    }

    @Transactional(readOnly = true)
    public TotpStatusResponse status(UUID userId) {
        return repository.findById(userId)
                .map(c -> new TotpStatusResponse(true, c.isEnabled(), !c.isEnabled()))
                .orElse(new TotpStatusResponse(true, false, false));
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(UUID userId) {
        return repository.findById(userId).map(UserTotpCredential::isEnabled).orElse(false);
    }

    /**
     * Génère un nouveau secret (non actif). Refusé si la double authentification est déjà active :
     * il faut d'abord la désactiver avec un code valide, sinon une session volée pourrait changer d'appareil.
     */
    @Transactional
    public TotpEnrollmentResponse startEnrollment(UUID userId, String accountLabel) {
        UserTotpCredential existing = repository.findByUserIdForUpdate(userId).orElse(null);
        if (existing != null && existing.isEnabled()) {
            throw new IllegalStateException("La double authentification est déjà active.");
        }
        byte[] secret = Totp.newSecret(random);
        try {
            String ciphertext = cipher.encrypt(userId, secret);
            if (existing == null) {
                repository.save(new UserTotpCredential(userId, ciphertext));
            } else {
                existing.restartEnrollment(ciphertext);
                repository.save(existing);
            }
            String base32 = Totp.base32(secret);
            return new TotpEnrollmentResponse(base32, otpauthUri(base32, accountLabel));
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    /** Active la double authentification si le code correspond au secret en attente. */
    @Transactional(noRollbackFor = ScaVerificationFailedException.class)
    public TotpStatusResponse confirmEnrollment(UUID userId, String code) {
        UserTotpCredential credential = repository.findByUserIdForUpdate(userId)
                .filter(c -> !c.isEnabled())
                .orElseThrow(() -> new IllegalStateException("Aucun enrôlement en attente."));
        long step = check(credential, code);
        if (step < 0) {
            throw new ScaVerificationFailedException();
        }
        credential.enable(step);
        repository.save(credential);
        return new TotpStatusResponse(true, true, false);
    }

    /** Désactive la double authentification ; exige un code valide de l'application actuelle. */
    @Transactional(noRollbackFor = ScaVerificationFailedException.class)
    public TotpStatusResponse disable(UUID userId, String code) {
        UserTotpCredential credential = repository.findByUserIdForUpdate(userId)
                .filter(UserTotpCredential::isEnabled)
                .orElseThrow(() -> new IllegalStateException("La double authentification n'est pas active."));
        if (check(credential, code) < 0) {
            throw new ScaVerificationFailedException();
        }
        repository.delete(credential);
        return new TotpStatusResponse(true, false, false);
    }

    /**
     * Vérification d'une opération sensible (verrouillage de coffre). Rejoint la transaction de l'appelant :
     * l'échec compté est enregistré avec elle.
     * @return vrai si le code est valide et n'a jamais servi.
     * @throws TotpLockedException si l'utilisateur est bloqué après trop de codes faux.
     */
    @Transactional
    public boolean verify(UUID userId, String code) {
        UserTotpCredential credential = repository.findByUserIdForUpdate(userId)
                .filter(UserTotpCredential::isEnabled)
                .orElse(null);
        return credential != null && check(credential, code) >= 0;
    }

    /** @return le pas accepté, ou -1 (l'échec est compté et peut déclencher le blocage). */
    private long check(UserTotpCredential credential, String code) {
        Instant now = clock.instant();
        if (credential.isLocked(now)) {
            throw new TotpLockedException(credential.getLockedUntil());
        }
        byte[] secret = cipher.decrypt(credential.getUserId(), credential.getSecretCiphertext());
        long step;
        try {
            step = Totp.matchingStep(secret, code, Totp.step(now.getEpochSecond()));
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
        Long lastUsed = credential.getLastUsedStep();
        if (step >= 0 && (lastUsed == null || step > lastUsed)) {
            credential.recordSuccess(step);
            repository.save(credential);
            return step;
        }
        credential.recordFailure(MAX_FAILURES, now.plus(LOCK_DURATION));
        repository.save(credential);
        return -1;
    }

    /** URI standard (Key Uri Format) lue par les applications d'authentification, affichée en QR code. */
    private String otpauthUri(String base32Secret, String accountLabel) {
        String account = (accountLabel == null || accountLabel.isBlank()) ? "compte" : accountLabel.trim();
        String label = encode(issuer) + ":" + encode(account);
        return "otpauth://totp/" + label
                + "?secret=" + base32Secret
                + "&issuer=" + encode(issuer)
                + "&algorithm=SHA1&digits=" + Totp.DIGITS + "&period=" + Totp.PERIOD_SECONDS;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
