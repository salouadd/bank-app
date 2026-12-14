package com.neobank.coachservice.sca.totp;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

/**
 * Chiffrement des secrets TOTP au repos : AES-256-GCM, clé fournie par SCA_TOTP_ENCRYPTION_KEY (32 octets en Base64).
 * L'identifiant de l'utilisateur sert de donnée authentifiée (AAD) : un secret copié sur la ligne d'un autre
 * utilisateur ne se déchiffre pas. Format stocké : "v1:" + Base64(IV de 12 octets || texte chiffré + tag).
 * Une fuite de la base seule ne permet donc pas de générer les codes.
 */
public class TotpSecretCipher {

    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random;

    public TotpSecretCipher(String base64Key, SecureRandom random) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key == null ? "" : base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("SCA_TOTP_ENCRYPTION_KEY doit être encodée en Base64.");
        }
        if (raw.length != 32) {
            throw new IllegalStateException("SCA_TOTP_ENCRYPTION_KEY doit contenir 32 octets (AES-256), encodés en Base64.");
        }
        this.key = new SecretKeySpec(raw, "AES");
        this.random = random;
    }

    public String encrypt(UUID userId, byte[] secret) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad(userId));
            byte[] encrypted = cipher.doFinal(secret);
            return PREFIX + Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Chiffrement du secret TOTP impossible", ex);
        }
    }

    public byte[] decrypt(UUID userId, String stored) {
        if (stored == null || !stored.startsWith(PREFIX)) {
            throw new IllegalStateException("Format de secret TOTP inconnu");
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            cipher.updateAAD(aad(userId));
            return cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("Secret TOTP illisible (clé de chiffrement changée ou donnée altérée)", ex);
        }
    }

    private static byte[] aad(UUID userId) {
        return ("totp:" + userId).getBytes(StandardCharsets.US_ASCII);
    }
}
