#!/bin/bash
# Crée les Secrets Kubernetes de NeoBank SUR LE SERVEUR (root). Idempotent : ne remplace jamais un Secret existant,
# sinon les mots de passe ne correspondraient plus aux bases déjà créées.
# Les valeurs sont générées ici et ne sont jamais affichées ni envoyées ailleurs.
#   - neobank-secrets  : mots de passe des bases et comptes techniques, clé TOTP, admin initial, clé Groq
#   - neobank-jwt-keys : paire RSA 3072 bits de signature des JWT
#   - neobank-kyc-keys : clés AES-256 et HMAC des données KYC (les perdre = pièces illisibles : à sauvegarder)
# Clé Groq : provisoire ("mock-key-for-dev") ; la remplacer avec set-groq-key.sh.
set -euo pipefail
NS=neobank
ADMIN_EMAIL="${INITIAL_ADMIN_EMAIL:-admin@neobank.ma}"
K="k3s kubectl -n $NS"

k3s kubectl get namespace $NS >/dev/null 2>&1 || k3s kubectl create namespace $NS
rnd() { openssl rand -hex 24; }      # hexadécimal : aucun caractère qui casserait SQL ou une URL

if $K get secret neobank-secrets >/dev/null 2>&1; then
  echo "neobank-secrets existe déjà : conservé"
else
  $K create secret generic neobank-secrets \
    --from-literal=POSTGRES_PASSWORD="$(rnd)" \
    --from-literal=IDENTITY_DB_PASSWORD="$(rnd)" \
    --from-literal=BANKING_DB_PASSWORD="$(rnd)" \
    --from-literal=PAYMENTS_DB_PASSWORD="$(rnd)" \
    --from-literal=NOTIF_DB_PASSWORD="$(rnd)" \
    --from-literal=COACH_DB_PASSWORD="$(rnd)" \
    --from-literal=RELEASE_DB_PASSWORD="$(rnd)" \
    --from-literal=BANKING_ADMIN_PASSWORD="$(rnd)" \
    --from-literal=BANKING_OPERATOR_PASSWORD="$(rnd)" \
    --from-literal=PAYMENT_SERVICE_PASSWORD="$(rnd)" \
    --from-literal=SCA_TOTP_ENCRYPTION_KEY="$(openssl rand -base64 32)" \
    --from-literal=INITIAL_ADMIN_EMAIL="$ADMIN_EMAIL" \
    --from-literal=INITIAL_ADMIN_PASSWORD="$(openssl rand -base64 18 | tr -d '/+=')" \
    --from-literal=GROQ_API_KEY="mock-key-for-dev" >/dev/null
  echo "neobank-secrets créé (admin initial : $ADMIN_EMAIL)"
fi

if $K get secret neobank-jwt-keys >/dev/null 2>&1; then
  echo "neobank-jwt-keys existe déjà : conservé"
else
  D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$D/jwt-private.pem" 2>/dev/null   # PKCS#8
  openssl pkey -in "$D/jwt-private.pem" -pubout -out "$D/jwt-public.pem"                             # X.509
  $K create secret generic neobank-jwt-keys \
    --from-file=jwt-private.pem="$D/jwt-private.pem" --from-file=jwt-public.pem="$D/jwt-public.pem" >/dev/null
  echo "neobank-jwt-keys créé (RSA 3072 bits)"
fi

if $K get secret neobank-kyc-keys >/dev/null 2>&1; then
  echo "neobank-kyc-keys existe déjà : conservé"
else
  $K create secret generic neobank-kyc-keys \
    --from-literal=KYC_ENCRYPTION_KEY="$(openssl rand -base64 32)" \
    --from-literal=KYC_HMAC_KEY="$(openssl rand -base64 32)" >/dev/null
  echo "neobank-kyc-keys créé (AES-256 + HMAC) : à sauvegarder hors du serveur"
fi
