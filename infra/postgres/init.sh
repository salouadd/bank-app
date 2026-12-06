#!/bin/sh
# Exécuté une seule fois par l'image postgres, au premier démarrage (volume pgdata vide).
# Crée une base et un utilisateur par microservice (CONTRAT.md §1).
# Pour le rejouer : docker compose down -v (efface TOUTES les données).
set -e

create() {  # $1 = utilisateur, $2 = base, $3 = mot de passe
  if [ -z "$3" ]; then
    echo "init.sh : mot de passe manquant pour l'utilisateur $1" >&2
    exit 1
  fi
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<SQL
CREATE USER $1 WITH PASSWORD '$3';
CREATE DATABASE $2 OWNER $1;
REVOKE ALL ON DATABASE $2 FROM PUBLIC;
SQL
}

create identity identity_db     "$IDENTITY_DB_PASSWORD"
create banking  core_banking    "$BANKING_DB_PASSWORD"
create payments payments        "$PAYMENTS_DB_PASSWORD"
create notif    notification_db "$NOTIF_DB_PASSWORD"
create coach    coach_db        "$COACH_DB_PASSWORD"
create release  release_db      "$RELEASE_DB_PASSWORD"
