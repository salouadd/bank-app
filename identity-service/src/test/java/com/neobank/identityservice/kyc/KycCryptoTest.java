package com.neobank.identityservice.kyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class KycCryptoTest {

    private static String key(int fill) {
        byte[] k = new byte[32];
        java.util.Arrays.fill(k, (byte) fill);
        return Base64.getEncoder().encodeToString(k);
    }

    private static KycCrypto crypto(String key, String hmac) {
        KycEncryptionProperties p = new KycEncryptionProperties();
        p.setKey(key);
        p.setHmacKey(hmac);
        return new KycCrypto(p);
    }

    private final KycCrypto crypto = crypto(key(1), key(2));

    @Test
    void fichier_chiffreDechiffre_etNeContientPlusLeClair() {
        byte[] plain = "%PDF-1.7 passeport de test".getBytes(StandardCharsets.UTF_8);
        byte[] sealed = crypto.encryptFile(plain);
        assertThat(crypto.isEncryptedFile(sealed)).isTrue();
        assertThat(crypto.isEncryptedFile(plain)).isFalse();
        assertThat(new String(sealed, StandardCharsets.ISO_8859_1)).doesNotContain("passeport");
        assertThat(crypto.decryptFile(sealed)).isEqualTo(plain);
        assertThat(crypto.encryptFile(plain)).isNotEqualTo(sealed);   // IV aléatoire : jamais deux fois le même chiffré
    }

    @Test
    void fichierModifie_estRefuse() {
        byte[] sealed = crypto.encryptFile("%PDF-1.7".getBytes(StandardCharsets.UTF_8));
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> crypto.decryptFile(sealed)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void mauvaiseCle_nePeutPasDechiffrer() {
        byte[] sealed = crypto.encryptFile("%PDF-1.7".getBytes(StandardCharsets.UTF_8));
        String field = crypto.encryptField("AB123456");
        KycCrypto other = crypto(key(3), key(2));
        assertThatThrownBy(() -> other.decryptFile(sealed)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> other.decryptField(field)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void numero_chiffreDechiffre() {
        String sealed = crypto.encryptField("AB123456");
        assertThat(sealed).startsWith("v1:").doesNotContain("AB123456");
        assertThat(crypto.decryptField(sealed)).isEqualTo("AB123456");
        assertThat(sealed.length()).isLessThan(255);
        assertThat(crypto.encryptField("X".repeat(100)).length()).isLessThanOrEqualTo(255);   // taille max du numéro
    }

    @Test
    void empreinte_stableEtNormalisee_maisDependanteDuTypeEtDeLaCle() {
        String a = crypto.documentFingerprint("PASSPORT", "ab 12-34");
        assertThat(a).hasSize(64).isEqualTo(crypto.documentFingerprint("PASSPORT", "AB1234"));
        assertThat(a).isNotEqualTo(crypto.documentFingerprint("NATIONAL_ID", "AB1234"));
        assertThat(a).isNotEqualTo(crypto(key(1), key(4)).documentFingerprint("PASSPORT", "AB1234"));
    }

    @Test
    void clesObligatoires_valides_etDifferentes() {
        assertThatThrownBy(() -> crypto(null, null)).hasMessageContaining("obligatoires");
        assertThatThrownBy(() -> crypto("pas-du-base64!", key(2))).hasMessageContaining("Base64");
        assertThatThrownBy(() -> crypto(Base64.getEncoder().encodeToString(new byte[16]), key(2))).hasMessageContaining("32 octets");
        assertThatThrownBy(() -> crypto(key(5), key(5))).hasMessageContaining("différentes");
    }
}
