-- Authentification forte (SCA) par TOTP : un secret par utilisateur, chiffré (AES-256-GCM) par l'application.
-- enabled = false tant que l'utilisateur n'a pas confirmé l'enrôlement avec un premier code valide.
CREATE TABLE user_totp_credentials (
    user_id           UUID PRIMARY KEY,
    secret_ciphertext VARCHAR(512) NOT NULL,
    enabled           BOOLEAN NOT NULL DEFAULT FALSE,
    -- Dernier pas de temps accepté : un même code ne sert qu'une fois (anti-rejeu)
    last_used_step    BIGINT,
    -- Protection contre la force brute, tous verrouillages confondus (un code à 6 chiffres = 10^6 possibilités)
    failed_attempts   INTEGER NOT NULL DEFAULT 0,
    locked_until      TIMESTAMP WITH TIME ZONE,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    enabled_at        TIMESTAMP WITH TIME ZONE,
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_totp_failed_attempts CHECK (failed_attempts >= 0)
);
