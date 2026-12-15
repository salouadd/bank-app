package com.neobank.identityservice.kyc;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Chiffrement des données KYC dans l'application (en plus du chiffrement du disque) :
 * <ul>
 *   <li>pièces (PDF, JPEG, PNG) : AES-256-GCM, format {@code "NBKYC1" | IV (12 o) | chiffré + tag (16 o)} ;</li>
 *   <li>numéro de pièce : AES-256-GCM, format texte {@code "v1:" + Base64(IV | chiffré + tag)} ;</li>
 *   <li>empreinte du numéro : HMAC-SHA256 (clé distincte) du type + numéro normalisé, pour retrouver une même pièce
 *       sans stocker le numéro en clair.</li>
 * </ul>
 * GCM authentifie : une donnée modifiée ou une mauvaise clé fait échouer le déchiffrement (jamais de données fausses).
 */
@Component
@EnableConfigurationProperties(KycEncryptionProperties.class)
public class KycCrypto {

    private static final Logger log = LoggerFactory.getLogger(KycCrypto.class);
    static final byte[] FILE_MAGIC = "NBKYC1".getBytes(StandardCharsets.US_ASCII);
    static final String FIELD_PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecretKeySpec encryptionKey;
    private final SecretKeySpec hmacKey;
    private final SecureRandom random = new SecureRandom();

    public KycCrypto(KycEncryptionProperties properties) {
        boolean missing = isBlank(properties.getKey()) || isBlank(properties.getHmacKey());
        if (missing && !properties.isAllowEphemeralKeys()) {
            throw new IllegalStateException("IDENTITY_KYC_ENCRYPTION_KEY et IDENTITY_KYC_HMAC_KEY sont obligatoires");
        }
        if (missing) {
            log.warn("KYC encryption keys not configured: ephemeral keys (development only, data unreadable after restart)");
        }
        this.encryptionKey = new SecretKeySpec(missing ? randomKey() : decodeKey(properties.getKey(), "IDENTITY_KYC_ENCRYPTION_KEY"), "AES");
        this.hmacKey = new SecretKeySpec(missing ? randomKey() : decodeKey(properties.getHmacKey(), "IDENTITY_KYC_HMAC_KEY"), "HmacSHA256");
        if (Arrays.equals(encryptionKey.getEncoded(), hmacKey.getEncoded())) {
            throw new IllegalStateException("Les clés KYC de chiffrement et HMAC doivent être différentes");
        }
    }

    // ------------------------------------------------------------------ pièces

    public byte[] encryptFile(byte[] plain) {
        byte[] iv = newIv();
        byte[] sealed = aes(Cipher.ENCRYPT_MODE, iv, plain, FILE_MAGIC);
        return ByteBuffer.allocate(FILE_MAGIC.length + IV_BYTES + sealed.length)
                .put(FILE_MAGIC).put(iv).put(sealed).array();
    }

    public boolean isEncryptedFile(byte[] content) {
        return content.length > FILE_MAGIC.length + IV_BYTES
                && Arrays.equals(Arrays.copyOf(content, FILE_MAGIC.length), FILE_MAGIC);
    }

    public byte[] decryptFile(byte[] stored) {
        if (!isEncryptedFile(stored)) {
            throw new IllegalStateException("KYC document is not encrypted");
        }
        byte[] iv = Arrays.copyOfRange(stored, FILE_MAGIC.length, FILE_MAGIC.length + IV_BYTES);
        byte[] sealed = Arrays.copyOfRange(stored, FILE_MAGIC.length + IV_BYTES, stored.length);
        return aes(Cipher.DECRYPT_MODE, iv, sealed, FILE_MAGIC);
    }

    // ------------------------------------------------------------------ numéro de pièce

    public String encryptField(String plain) {
        byte[] iv = newIv();
        byte[] sealed = aes(Cipher.ENCRYPT_MODE, iv, plain.getBytes(StandardCharsets.UTF_8), FIELD_PREFIX.getBytes(StandardCharsets.US_ASCII));
        return FIELD_PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(IV_BYTES + sealed.length).put(iv).put(sealed).array());
    }

    public boolean isEncryptedField(String value) {
        return value != null && value.startsWith(FIELD_PREFIX);
    }

    public String decryptField(String stored) {
        if (!isEncryptedField(stored)) {
            throw new IllegalStateException("KYC field is not encrypted");
        }
        byte[] raw = Base64.getDecoder().decode(stored.substring(FIELD_PREFIX.length()));
        byte[] iv = Arrays.copyOf(raw, IV_BYTES);
        byte[] sealed = Arrays.copyOfRange(raw, IV_BYTES, raw.length);
        return new String(aes(Cipher.DECRYPT_MODE, iv, sealed, FIELD_PREFIX.getBytes(StandardCharsets.US_ASCII)), StandardCharsets.UTF_8);
    }

    /** Empreinte stable d'une pièce : même type + même numéro (espaces, tirets et casse ignorés) = même empreinte. */
    public String documentFingerprint(String documentType, String documentNumber) {
        String normalized = documentType + ":" + documentNumber.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hmacKey);
            return HexFormat.of().formatHex(mac.doFinal(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }

    // ------------------------------------------------------------------ outils

    private byte[] aes(int mode, byte[] iv, byte[] input, byte[] aad) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, encryptionKey, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad);
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            // mauvaise clé ou donnée altérée : on ne renvoie jamais de contenu non authentifié
            throw new IllegalStateException("KYC decryption/encryption failed", e);
        }
    }

    private byte[] newIv() {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        return iv;
    }

    private byte[] randomKey() {
        byte[] key = new byte[KEY_BYTES];
        random.nextBytes(key);
        return key;
    }

    private static byte[] decodeKey(String base64, String name) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(name + " doit être en Base64");
        }
        if (key.length != KEY_BYTES) {
            throw new IllegalStateException(name + " doit faire 32 octets (256 bits)");
        }
        return key;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
