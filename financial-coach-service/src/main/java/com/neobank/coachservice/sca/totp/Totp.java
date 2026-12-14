package com.neobank.coachservice.sca.totp;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Mots de passe à usage unique basés sur le temps (TOTP, RFC 6238), compatibles avec Google Authenticator,
 * Microsoft Authenticator, Aegis, 1Password... : HMAC-SHA1, 6 chiffres, pas de 30 secondes.
 * Classe sans état ; seul le JDK est utilisé.
 */
public final class Totp {

    public static final int DIGITS = 6;
    public static final int PERIOD_SECONDS = 30;
    /** Décalage d'horloge toléré entre le téléphone et le serveur : un pas avant ou après (± 30 s). */
    public static final int WINDOW = 1;
    /** 160 bits : taille recommandée par la RFC 4226 pour HMAC-SHA1. */
    private static final int SECRET_BYTES = 20;
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Totp() {
    }

    public static byte[] newSecret(SecureRandom random) {
        byte[] secret = new byte[SECRET_BYTES];
        random.nextBytes(secret);
        return secret;
    }

    /** Numéro du pas de temps (compteur T de la RFC 6238) pour un instant en secondes. */
    public static long step(long epochSeconds) {
        return Math.floorDiv(epochSeconds, PERIOD_SECONDS);
    }

    /** Code à {@code digits} chiffres pour un pas donné (RFC 4226 §5.3, troncature dynamique). */
    public static String code(byte[] secret, long step, int digits) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            int otp = binary % (int) Math.pow(10, digits);
            return String.format(Locale.ROOT, "%0" + digits + "d", otp);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HmacSHA1 indisponible", ex);
        }
    }

    /**
     * Cherche le pas (dans la fenêtre ± {@link #WINDOW}) dont le code correspond.
     * @return le pas trouvé, ou -1. Comparaison en temps constant pour chaque candidat.
     */
    public static long matchingStep(byte[] secret, String candidate, long currentStep) {
        if (candidate == null || !candidate.matches("\\d{" + DIGITS + "}")) {
            return -1;
        }
        byte[] given = candidate.getBytes(StandardCharsets.US_ASCII);
        long found = -1;
        for (long s = currentStep - WINDOW; s <= currentStep + WINDOW; s++) {
            byte[] expected = code(secret, s, DIGITS).getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(expected, given) && found < 0) {
                found = s;
            }
        }
        return found;
    }

    /** Base32 sans « = » (RFC 4648), format attendu par les applications d'authentification. */
    public static String base32(byte[] data) {
        StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32_ALPHABET.charAt((buffer >> (bits - 5)) & 0x1f));
                bits -= 5;
            }
        }
        if (bits > 0) {
            out.append(BASE32_ALPHABET.charAt((buffer << (5 - bits)) & 0x1f));
        }
        return out.toString();
    }
}
