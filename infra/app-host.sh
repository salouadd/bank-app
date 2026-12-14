#!/bin/bash
# Allumer / éteindre / voir le serveur NeoBank (pour ne payer l'instance que quand elle tourne).
# Usage : infra/app-host.sh start | stop | status
set -euo pipefail
export AWS_PROFILE=${AWS_PROFILE:-devsecops} AWS_REGION=${AWS_REGION:-eu-west-1} AWS_PAGER=""
I=i-0c8cdfd659693b01a
URL=https://tadbir-bank.duckdns.org
etat() { aws ec2 describe-instances --instance-ids $I --query 'Reservations[0].Instances[0].[State.Name,PublicIpAddress]' --output text; }
case "${1:-status}" in
  start)
    aws ec2 start-instances --instance-ids $I >/dev/null
    echo "Démarrage..."; aws ec2 wait instance-running --instance-ids $I
    IP=$(etat | awk '{print $2}'); echo "Serveur allumé, IP publique : $IP"
    echo "Attente de l'application (3 à 6 min : K3s, PostgreSQL, Kafka, 7 services Java)..."
    for i in $(seq 1 60); do
      DNS=$(getent hosts tadbir-bank.duckdns.org | awk '{print $1}' || true)
      if [ "$DNS" = "$IP" ] && [ "$(curl -s -o /dev/null -w '%{http_code}' -m 5 $URL/healthz || true)" = 200 ]; then
        echo "Application prête : $URL"; exit 0; fi
      sleep 10
    done
    echo "Pas encore prête après 10 min. DNS -> ${DNS:-?}, IP serveur -> $IP"
    [ "${DNS:-}" != "$IP" ] && echo "Le domaine ne pointe pas vers le serveur : mise à jour DuckDNS non installée ? (sudo bash /root/neobank-k8s/setup-duckdns.sh)"
    exit 1 ;;
  stop)
    aws ec2 stop-instances --instance-ids $I >/dev/null
    echo "Arrêt..."; aws ec2 wait instance-stopped --instance-ids $I; echo "Serveur éteint (seuls les disques restent facturés)." ;;
  status) etat ;;
  *) echo "Usage : $0 start | stop | status"; exit 1 ;;
esac
