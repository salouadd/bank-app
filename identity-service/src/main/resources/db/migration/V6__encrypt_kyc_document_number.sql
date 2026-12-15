-- Numéro de pièce chiffré dans l'application (texte "v1:..." plus long que le numéro) et empreinte HMAC.
-- Les lignes existantes sont chiffrées au démarrage par KycEncryptionMigration.
ALTER TABLE kyc_records
    ALTER COLUMN document_number TYPE VARCHAR(255);
ALTER TABLE kyc_records
    ADD COLUMN document_number_hash VARCHAR(64);
CREATE INDEX idx_kyc_records_document_number_hash ON kyc_records (document_number_hash);
