#!/bin/bash
# Active l'envoi des alertes par email. À lancer sur le serveur (session SSM) :
#   sudo bash /root/neobank-k8s/monitoring/set-alert-email.sh
# Avec Gmail : activer la validation en deux étapes du compte, puis créer un « mot de passe d'application »
# (https://myaccount.google.com/apppasswords) ; c'est lui qu'on saisit ici, pas le mot de passe du compte.
# Le mot de passe est demandé sans écho et stocké seulement dans le Secret Kubernetes (chiffré au repos par K3s).
set -euo pipefail
K="k3s kubectl -n monitoring"
read -rp "Adresse qui reçoit les alertes : " TO
read -rp "Serveur SMTP [smtp.gmail.com:587] : " SMARTHOST; SMARTHOST=${SMARTHOST:-smtp.gmail.com:587}
read -rp "Compte SMTP (adresse d'envoi) : " FROM
read -rsp "Mot de passe SMTP (mot de passe d'application) : " PASS; echo
[ -n "$TO" ] && [ -n "$FROM" ] && [ -n "$PASS" ] || { echo "Valeurs manquantes, rien n'a changé." >&2; exit 1; }
for v in "$TO" "$FROM" "$SMARTHOST"; do
  [[ "$v" =~ ^[A-Za-z0-9._%+@:-]+$ ]] || { echo "Valeur invalide : $v" >&2; exit 1; }
done

D=$(mktemp -d); trap 'rm -rf "$D"' EXIT; chmod 700 "$D"
printf '%s' "$PASS" > "$D/smtp_password"
cat > "$D/alertmanager.yml" <<YML
global:
  smtp_smarthost: '$SMARTHOST'
  smtp_from: 'NeoBank monitoring <$FROM>'
  smtp_auth_username: '$FROM'
  smtp_auth_password_file: /etc/alertmanager/smtp_password
  smtp_require_tls: true
route:
  receiver: email
  group_by: [alertname, service]
  group_wait: 1m
  group_interval: 10m
  repeat_interval: 12h        # une alerte toujours active est rappelée deux fois par jour
receivers:
  - name: email
    email_configs:
      - to: '$TO'
        send_resolved: true   # un second email quand le problème est réglé
YML
$K create secret generic alertmanager-config --from-file="$D/alertmanager.yml" --from-file="$D/smtp_password" \
  --dry-run=client -o yaml | $K apply -f - >/dev/null
$K rollout restart deployment/alertmanager >/dev/null
$K rollout status deployment/alertmanager --timeout=120s >/dev/null
echo "Alertes envoyées à $TO. Test : sudo bash /root/neobank-k8s/monitoring/test-alert.sh"
