#!/bin/bash
# Rapatrie la dernière sauvegarde PostgreSQL du serveur vers le poste (copie hors AWS), par SSH à travers SSM.
#   infra/backup/fetch-latest-backup.sh [dossier]      (défaut : ~/neobank-backups, droits 700)
set -euo pipefail
REGION=${AWS_REGION:-eu-west-1}
DEST=${1:-$HOME/neobank-backups}
INSTANCE=${NEOBANK_INSTANCE_ID:-$(aws ec2 describe-instances --region "$REGION" \
  --filters Name=tag:Name,Values=neobank-app-host Name=instance-state-name,Values=running \
  --query 'Reservations[0].Instances[0].InstanceId' --output text)}
SSH=(ssh -i "$HOME/.ssh/neobank-app-host" -o StrictHostKeyChecking=accept-new
     -o ProxyCommand="aws ssm start-session --region $REGION --target %h --document-name AWS-StartSSHSession --parameters portNumber=%p"
     "ubuntu@$INSTANCE")
REMOTE=$("${SSH[@]}" "sudo sh -c 'ls -1t /mnt/neobank-data/k3s-storage/*_neobank_postgres-backups/neobank-*.sql.gz | head -1'")
[ -n "$REMOTE" ] || { echo "Aucune sauvegarde sur le serveur" >&2; exit 1; }
install -d -m 700 "$DEST"
OUT="$DEST/$(basename "$REMOTE")"
"${SSH[@]}" "sudo cat '$REMOTE'" > "$OUT.part"
gzip -t "$OUT.part" && mv "$OUT.part" "$OUT" && chmod 600 "$OUT"
echo "Sauvegarde copiée : $OUT ($(du -h "$OUT" | cut -f1))"
