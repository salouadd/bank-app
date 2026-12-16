#!/bin/bash
# Envoie une fausse alerte à Alertmanager pour vérifier la réception des emails (elle se résout seule après 5 min).
set -euo pipefail
END=$(date -u -d '+5 min' +%Y-%m-%dT%H:%M:%SZ)
k3s kubectl -n monitoring exec deploy/prometheus -- wget -qO- --header='Content-Type: application/json' \
  --post-data="[{\"labels\":{\"alertname\":\"TestAlerte\",\"severity\":\"info\",\"service\":\"test\"},\"annotations\":{\"summary\":\"Alerte de test NeoBank : la réception des emails fonctionne\"},\"endsAt\":\"$END\"}]" \
  http://alertmanager:9093/api/v2/alerts >/dev/null
echo "Alerte de test envoyée : l'email arrive en général en 1 à 2 minutes."
