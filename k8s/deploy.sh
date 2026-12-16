#!/bin/bash
# Déploie NeoBank sur K3s depuis le poste : copie k8s/ sur le serveur par SSM, crée les Secrets s'ils manquent,
# applique les manifests avec les images ECR de l'étiquette demandée, puis attend que tout soit prêt.
#   k8s/deploy.sh [étiquette]     (par défaut : commit courant ; les images doivent déjà être dans ECR)
set -euo pipefail
cd "$(dirname "$0")"
REGION=${AWS_REGION:-eu-west-1}
INSTANCE=${NEOBANK_INSTANCE_ID:-$(aws ec2 describe-instances --region "$REGION" \
  --filters Name=tag:Name,Values=neobank-app-host Name=instance-state-name,Values=running \
  --query 'Reservations[0].Instances[0].InstanceId' --output text)}
TAG=${1:-$(git rev-parse --short HEAD)}
REGISTRY="$(aws sts get-caller-identity --query Account --output text).dkr.ecr.$REGION.amazonaws.com"

for repo in identity-service core-banking-service payment-service notification-service financial-coach-service \
            release-service api-gateway web-frontend; do
  aws ecr describe-images --region "$REGION" --repository-name "neobank/$repo" --image-ids imageTag="$TAG" >/dev/null \
    || { echo "Image absente de ECR : neobank/$repo:$TAG" >&2; exit 1; }
done

BUNDLE=$(tar -czf - --exclude=deploy.sh . | base64 -w0)
PARAMS=$(mktemp); trap 'rm -f "$PARAMS"' EXIT
python3 -I - "$BUNDLE" "$REGISTRY" "$TAG" > "$PARAMS" <<'PY'
import json, sys
bundle, registry, tag = sys.argv[1:4]
cmds = [
  "set -e",
  "rm -rf /root/neobank-k8s && mkdir -p /root/neobank-k8s && cd /root/neobank-k8s",
  f"echo {bundle} | base64 -d | tar -xzf -",
  f"sed -i 's|ECR_REGISTRY|{registry}|; s|IMAGE_TAG|{tag}|' kustomization.yaml monitoring/kustomization.yaml",
  "k3s kubectl apply -f cluster/traefik-config.yaml",
  "bash create-secrets.sh",
  "k3s kubectl apply -k .",
  "for d in postgres redis kafka identity-service core-banking-service payment-service notification-service "
  "financial-coach-service release-service api-gateway frontend; do "
  "k3s kubectl -n neobank rollout status deployment/$d --timeout=600s; done",
  # Monitoring (Prometheus, Alertmanager, Grafana) : apply côté serveur, à cause de la taille des tableaux de bord
  "bash monitoring/create-secrets.sh",
  "k3s kubectl apply --server-side --force-conflicts -k monitoring",
  "for d in prometheus alertmanager grafana kube-state-metrics; do "
  "k3s kubectl -n monitoring rollout status deployment/$d --timeout=300s; done",
  "k3s kubectl -n monitoring rollout status daemonset/node-exporter --timeout=120s",
  "k3s kubectl -n neobank get pods -o wide",
  "k3s kubectl -n monitoring get pods -o wide",
]
print(json.dumps({"commands": cmds, "executionTimeout": ["1800"]}))
PY
CMD=$(aws ssm send-command --region "$REGION" --instance-ids "$INSTANCE" --document-name AWS-RunShellScript \
  --timeout-seconds 1800 --comment "neobank deploy $TAG" --parameters "file://$PARAMS" --query Command.CommandId --output text)
echo "Déploiement $TAG sur $INSTANCE (commande SSM $CMD)..."
while :; do
  ST=$(aws ssm get-command-invocation --region "$REGION" --command-id "$CMD" --instance-id "$INSTANCE" --query Status --output text 2>/dev/null || echo Pending)
  case $ST in Success|Failed|Cancelled|TimedOut) break;; esac; sleep 10
done
aws ssm get-command-invocation --region "$REGION" --command-id "$CMD" --instance-id "$INSTANCE" \
  --query '[StandardOutputContent,StandardErrorContent]' --output text
[ "$ST" = Success ]
