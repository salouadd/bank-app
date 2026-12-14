package com.neobank.coachservice.sca.totp;

import com.neobank.coachservice.dto.ScaDTOs.TotpEnrollmentResponse;
import com.neobank.coachservice.exception.ScaEnrollmentRequiredException;
import com.neobank.coachservice.exception.ScaVerificationFailedException;
import com.neobank.coachservice.exception.TotpLockedException;
import com.neobank.coachservice.model.UserTotpCredential;
import com.neobank.coachservice.repository.UserTotpCredentialRepository;
import com.neobank.coachservice.sca.ScaProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TotpServiceTest {

    /** Horloge réglable : les codes dépendent de l'heure. */
    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-08T10:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final UUID userId = UUID.randomUUID();
    private final Map<UUID, UserTotpCredential> table = new HashMap<>();
    private final MutableClock clock = new MutableClock();
    private UserTotpCredentialRepository repository;
    private TotpService service;
    private byte[] secret;

    @BeforeEach
    void setUp() {
        repository = mock(UserTotpCredentialRepository.class);
        when(repository.findById(any())).thenAnswer(i -> Optional.ofNullable(table.get(i.<UUID>getArgument(0))));
        when(repository.findByUserIdForUpdate(any())).thenAnswer(i -> Optional.ofNullable(table.get(i.<UUID>getArgument(0))));
        when(repository.save(any())).thenAnswer(i -> {
            UserTotpCredential c = i.getArgument(0);
            table.put(c.getUserId(), c);
            return c;
        });
        doAnswer(i -> table.remove(i.<UserTotpCredential>getArgument(0).getUserId())).when(repository).delete(any());

        String key = Base64.getEncoder().encodeToString(new byte[32]);
        service = new TotpService(repository, new TotpSecretCipher(key, new SecureRandom()), new SecureRandom(), clock, "Tadbir");
    }

    /** Démarre l'enrôlement et récupère le secret comme le ferait l'application d'authentification. */
    private TotpEnrollmentResponse enroll() {
        TotpEnrollmentResponse response = service.startEnrollment(userId, "client@example.com");
        secret = decodeBase32(response.secret());
        return response;
    }

    private String currentCode() {
        return Totp.code(secret, Totp.step(clock.now.getEpochSecond()), 6);
    }

    private void enrollAndConfirm() {
        enroll();
        service.confirmEnrollment(userId, currentCode());
        clock.now = clock.now.plusSeconds(30);   // pas suivant : nouveau code
    }

    @Test
    void enrollmentGivesAStandardOtpauthUriAndStaysInactiveUntilConfirmed() {
        TotpEnrollmentResponse response = enroll();

        assertThat(response.otpauthUri())
                .startsWith("otpauth://totp/Tadbir:client%40example.com?secret=" + response.secret())
                .contains("issuer=Tadbir", "digits=6", "period=30");
        assertThat(service.isEnabled(userId)).isFalse();
        assertThat(service.status(userId).pending()).isTrue();
        assertThat(table.get(userId).getSecretCiphertext()).doesNotContain(response.secret());
    }

    @Test
    void wrongCodeDoesNotConfirmEnrollment() {
        enroll();
        String wrong = currentCode().equals("000000") ? "111111" : "000000";

        assertThatThrownBy(() -> service.confirmEnrollment(userId, wrong)).isInstanceOf(ScaVerificationFailedException.class);
        assertThat(service.isEnabled(userId)).isFalse();
    }

    @Test
    void validCodeIsAcceptedOnceOnly() {
        enrollAndConfirm();
        String code = currentCode();

        assertThat(service.verify(userId, code)).isTrue();
        assertThat(service.verify(userId, code)).as("rejeu du même code").isFalse();
    }

    @Test
    void tooManyWrongCodesLockVerificationForFifteenMinutes() {
        enrollAndConfirm();
        String wrong = currentCode().equals("000000") ? "111111" : "000000";
        for (int i = 0; i < TotpService.MAX_FAILURES; i++) {
            assertThat(service.verify(userId, wrong)).isFalse();
        }

        String good = currentCode();
        assertThatThrownBy(() -> service.verify(userId, good)).isInstanceOf(TotpLockedException.class);

        clock.now = clock.now.plus(TotpService.LOCK_DURATION).plusSeconds(1);
        assertThat(service.verify(userId, currentCode())).isTrue();
    }

    @Test
    void reEnrollingAnActiveAccountIsRefused() {
        enrollAndConfirm();
        assertThatThrownBy(() -> service.startEnrollment(userId, "x")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void disablingRequiresAValidCode() {
        enrollAndConfirm();
        String wrong = currentCode().equals("000000") ? "111111" : "000000";

        assertThatThrownBy(() -> service.disable(userId, wrong)).isInstanceOf(ScaVerificationFailedException.class);
        assertThat(service.isEnabled(userId)).isTrue();

        service.disable(userId, currentCode());
        assertThat(service.isEnabled(userId)).isFalse();
        assertThat(table).doesNotContainKey(userId);
    }

    @Test
    void providerRequiresEnrollmentAndBindsTheChallengeToTheIntent() {
        TotpScaProvider provider = new TotpScaProvider(service);
        UUID intentId = UUID.randomUUID();
        UUID vaultId = UUID.randomUUID();
        BigDecimal amount = new BigDecimal("100.00");
        ScaProvider.ChallengeRequest challenge =
                new ScaProvider.ChallengeRequest(userId, intentId, vaultId, amount, clock.now.plusSeconds(300));

        assertThatThrownBy(() -> provider.issueChallenge(challenge)).isInstanceOf(ScaEnrollmentRequiredException.class);

        enrollAndConfirm();
        String challengeId = provider.issueChallenge(challenge);
        String code = currentCode();

        assertThat(provider.verifyChallenge(new ScaProvider.VerificationRequest(
                "totp:" + UUID.randomUUID(), userId, intentId, vaultId, amount, code)))
                .as("défi d'une autre intention").isFalse();
        assertThat(provider.verifyChallenge(new ScaProvider.VerificationRequest(
                challengeId, userId, intentId, vaultId, amount, code))).isTrue();
    }

    private static byte[] decodeBase32(String value) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        byte[] out = new byte[value.length() * 5 / 8];
        int buffer = 0, bits = 0, index = 0;
        for (char c : value.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                out[index++] = (byte) (buffer >> (bits - 8));
                bits -= 8;
            }
        }
        return out;
    }
}
