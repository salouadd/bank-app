#!/bin/sh
# Donne le rôle ADMIN à un utilisateur DÉJÀ inscrit (CONTRAT.md §10.1, solution « script SQL ponctuel »).
# Le PREMIER administrateur est créé au démarrage par Identity (INITIAL_ADMIN_EMAIL / INITIAL_ADMIN_PASSWORD dans .env) ;
# ce script sert à nommer les administrateurs suivants.
#
# Usage, depuis la racine, plateforme démarrée :
#   sh infra/make-admin.sh admin@example.com
# Puis se reconnecter : le rôle est lu à la connexion, l'ancien JWT garde l'ancien rôle jusqu'à son expiration.
set -e
if [ -z "$1" ]; then
  echo "Usage : sh infra/make-admin.sh <email>" >&2
  exit 1
fi
# :'email' est échappé par psql : pas d'injection SQL possible via l'argument
docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U postgres -d identity_db -v email="$1" <<'SQL'
UPDATE users SET role = 'ROLE_ADMIN', updated_at = now() WHERE email = lower(trim(:'email'));
SELECT CASE WHEN count(*) = 1 THEN 'OK : ' || min(email) || ' est ADMIN'
            ELSE 'Aucun utilisateur avec cet email (inscrivez-le d''abord via POST /api/users/register)' END AS resultat
FROM users WHERE email = lower(trim(:'email')) AND role = 'ROLE_ADMIN';
SQL
