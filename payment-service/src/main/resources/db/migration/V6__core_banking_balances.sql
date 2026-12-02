-- Étape 6 : Core Banking devient la seule source de vérité des soldes.
-- La table locale "accounts" (soldes en double) disparaît ; "transfers" reste l'historique des ordres de paiement.
DROP TABLE accounts;

-- Identifiant du virement Core Banking qui a déplacé l'argent. NULL = débit pas encore confirmé par Core Banking
-- (Core Banking indisponible) : un nouvel envoi avec la même Idempotency-Key reprend l'ordre.
ALTER TABLE transfers ADD COLUMN core_banking_transfer_id UUID;
