#!/bin/sh
# Prépare une pile de test jetable (stage "Images" / "DAST" du Jenkinsfile) : .env avec des secrets aléatoires
# et clés JWT dans infra/keys. Les deux sont exclus de Git ; ils disparaissent avec le workspace.
# Usage, depuis la racine du dépôt : sh ci/gen-test-env.sh
set -e
cd "$(dirname "$0")/.."

p() { openssl rand -hex 16; }   # lettres et chiffres uniquement (exigé par infra/postgres/init.sh)

umask 077
cat > .env <<EOF
POSTGRES_PASSWORD=$(p)
IDENTITY_DB_PASSWORD=$(p)
BANKING_DB_PASSWORD=$(p)
PAYMENTS_DB_PASSWORD=$(p)
NOTIF_DB_PASSWORD=$(p)
COACH_DB_PASSWORD=$(p)
RELEASE_DB_PASSWORD=$(p)
INITIAL_ADMIN_EMAIL=admin@neobank.test
INITIAL_ADMIN_PASSWORD=Ci-$(p)
BANKING_ADMIN_PASSWORD=$(p)
BANKING_OPERATOR_PASSWORD=$(p)
PAYMENT_SERVICE_PASSWORD=$(p)
GROQ_API_KEY=
RELEASE_TRUSTED_SIGNER_SHA256=
SCA_TOTP_ENCRYPTION_KEY=$(openssl rand -base64 32)
IDENTITY_KYC_ENCRYPTION_KEY=$(openssl rand -base64 32)
IDENTITY_KYC_HMAC_KEY=$(openssl rand -base64 32)
EOF

umask 022
sh infra/generate-keys.sh
chmod 644 infra/keys/*.pem   # lisibles par l'utilisateur non root des conteneurs
echo "Pile de test prête : .env et infra/keys générés"
