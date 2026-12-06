-- Versions de l'application mobile (CONTRAT.md §4.8)
CREATE TABLE app_release (
    id                  UUID PRIMARY KEY,
    package_name        VARCHAR(255)  NOT NULL,
    version_code        BIGINT        NOT NULL,
    version_name        VARCHAR(50)   NOT NULL,
    channel             VARCHAR(16)   NOT NULL CHECK (channel IN ('STABLE', 'BETA')),
    min_sdk_version     INTEGER       NOT NULL,
    storage_key         VARCHAR(64)   NOT NULL UNIQUE,
    size_bytes          BIGINT        NOT NULL CHECK (size_bytes > 0),
    sha256              VARCHAR(64)   NOT NULL,
    signer_cert_sha256  VARCHAR(64)   NOT NULL,
    release_notes       VARCHAR(5000),
    mandatory           BOOLEAN       NOT NULL DEFAULT FALSE,
    status              VARCHAR(16)   NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'REVOKED')),
    uploaded_by         UUID,
    created_at          TIMESTAMPTZ   NOT NULL,
    published_at        TIMESTAMPTZ,
    revoked_at          TIMESTAMPTZ,
    -- Android refuse d'installer un versionCode inférieur ou égal : un numéro n'est jamais réutilisé
    CONSTRAINT uk_app_release_version_code UNIQUE (version_code)
);

CREATE INDEX idx_app_release_status_channel ON app_release (status, channel, version_code DESC);

-- Journal des téléchargements (qui, quand, depuis où)
CREATE TABLE release_download (
    id             BIGSERIAL PRIMARY KEY,
    release_id     UUID         NOT NULL REFERENCES app_release (id),
    user_id        UUID,
    client_ip      VARCHAR(45),
    user_agent     VARCHAR(255),
    downloaded_at  TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_release_download_release ON release_download (release_id);
