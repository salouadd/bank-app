package com.neobank.coachservice.sca.totp;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TotpTest {

    /** Secret des vecteurs de test officiels (RFC 6238, annexe B, HMAC-SHA1). */
    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void matchesRfc6238TestVectors() {
        assertThat(Totp.code(RFC_SECRET, Totp.step(59L), 8)).isEqualTo("94287082");
        assertThat(Totp.code(RFC_SECRET, Totp.step(1111111109L), 8)).isEqualTo("07081804");
        assertThat(Totp.code(RFC_SECRET, Totp.step(1111111111L), 8)).isEqualTo("14050471");
        assertThat(Totp.code(RFC_SECRET, Totp.step(1234567890L), 8)).isEqualTo("89005924");
        assertThat(Totp.code(RFC_SECRET, Totp.step(2000000000L), 8)).isEqualTo("69279037");
        assertThat(Totp.code(RFC_SECRET, Totp.step(20000000000L), 8)).isEqualTo("65353130");
    }

    @Test
    void sixDigitCodeIsTheLastSixDigits() {
        assertThat(Totp.code(RFC_SECRET, Totp.step(59L), 6)).isEqualTo("287082");
    }

    @Test
    void base32MatchesRfc4648() {
        assertThat(Totp.base32(RFC_SECRET)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(Totp.base32("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
    }

    @Test
    void acceptsOneStepOfClockDriftOnly() {
        long now = Totp.step(1_800_000_000L);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, now - 1, 6), now)).isEqualTo(now - 1);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, now + 1, 6), now)).isEqualTo(now + 1);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, now - 2, 6), now)).isEqualTo(-1);
        assertThat(Totp.matchingStep(RFC_SECRET, "12a456", now)).isEqualTo(-1);
        assertThat(Totp.matchingStep(RFC_SECRET, null, now)).isEqualTo(-1);
    }

    @Test
    void cipherRoundTripsAndIsBoundToTheUser() {
        String key = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        TotpSecretCipher cipher = new TotpSecretCipher(key, new SecureRandom());
        UUID alice = UUID.randomUUID();
        String stored = cipher.encrypt(alice, RFC_SECRET);

        assertThat(stored).startsWith("v1:").doesNotContain("12345678901234567890");
        assertThat(cipher.decrypt(alice, stored)).isEqualTo(RFC_SECRET);
        assertThatThrownBy(() -> cipher.decrypt(UUID.randomUUID(), stored)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cipherRejectsWeakOrMissingKey() {
        assertThatThrownBy(() -> new TotpSecretCipher("", new SecureRandom())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TotpSecretCipher("c2hvcnQ=", new SecureRandom())).isInstanceOf(IllegalStateException.class);
    }
}
