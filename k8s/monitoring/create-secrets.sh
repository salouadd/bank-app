#!/bin/bash
# Secrets du monitoring, générés SUR LE SERVEUR et jamais remplacés s'ils existent (lancé par deploy.sh).
#   - grafana-admin       : mot de passe aléatoire du compte admin de Grafana
#   - alertmanager-config : configuration d'Alertmanager, sans destinataire au départ (set-alert-email.sh la complète)
set -euo pipefail
K="k3s kubectl -n monitoring"
k3s kubectl get namespace monitoring >/dev/null 2>&1 || k3s kubectl create namespace monitoring >/dev/null

if ! $K get secret grafana-admin >/dev/null 2>&1; then
  $K create secret generic grafana-admin --from-literal=password="$(openssl rand -base64 24 | tr -d '/+=')" >/dev/null
  echo "grafana-admin créé"
fi

if ! $K get secret alertmanager-config >/dev/null 2>&1; then
  cat > /tmp/alertmanager.yml.$$ <<'YML'
# Aucun destinataire configuré : les alertes restent visibles dans Grafana et Alertmanager.
# Pour recevoir des emails : sudo bash /root/neobank-k8s/monitoring/set-alert-email.sh
route:
  receiver: aucun
receivers:
  - name: aucun
YML
  $K create secret generic alertmanager-config --from-file=alertmanager.yml=/tmp/alertmanager.yml.$$ >/dev/null
  rm -f /tmp/alertmanager.yml.$$
  echo "alertmanager-config créé (sans email)"
fi
