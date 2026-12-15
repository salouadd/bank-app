package com.neobank.identityservice.kyc;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Clés de protection des données KYC (Base64, 32 octets chacune), fournies par un Secret, jamais dans le dépôt :
 * {@code key} chiffre les pièces et les numéros (AES-256-GCM), {@code hmacKey} calcule l'empreinte des numéros.
 * {@code allowEphemeralKeys} : clés aléatoires en mémoire si absentes (tests et poste de dev uniquement : les données
 * chiffrées deviennent illisibles au redémarrage). Toujours false en production.
 */
@ConfigurationProperties(prefix = "identity.kyc.encryption")
public class KycEncryptionProperties {

    private String key;
    private String hmacKey;
    private boolean allowEphemeralKeys = false;

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    public String getHmacKey() { return hmacKey; }
    public void setHmacKey(String hmacKey) { this.hmacKey = hmacKey; }
    public boolean isAllowEphemeralKeys() { return allowEphemeralKeys; }
    public void setAllowEphemeralKeys(boolean allowEphemeralKeys) { this.allowEphemeralKeys = allowEphemeralKeys; }
}
