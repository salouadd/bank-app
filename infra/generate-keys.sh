#!/bin/sh
# Génère la paire RSA utilisée par identity-service pour signer les JWT (CONTRAT.md §2).
# À lancer une fois par poste, depuis la racine du projet : sh infra/generate-keys.sh
# Les clés restent hors Git (infra/keys/ est dans .gitignore).
set -e
DIR="$(dirname "$0")/keys"
mkdir -p "$DIR"
if [ -f "$DIR/jwt-private.pem" ]; then
  echo "Les clés existent déjà dans $DIR : rien à faire (supprimez-les pour en générer de nouvelles)."
  exit 0
fi
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$DIR/jwt-private.pem"   # PKCS#8
openssl pkey -in "$DIR/jwt-private.pem" -pubout -out "$DIR/jwt-public.pem"                 # X.509
echo "Clés générées dans $DIR"
