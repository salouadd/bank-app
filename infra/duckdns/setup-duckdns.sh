#!/bin/bash
# Mise à jour automatique de tadbir-bank.duckdns.org avec l'IP publique du serveur
# (l'IP change à chaque arrêt/démarrage : pas d'Elastic IP).
# À lancer sur le serveur, dans une session SSM :  sudo bash setup-duckdns.sh
# Le token est saisi sans écho et stocké dans /etc/duckdns/token (root, 0600) : jamais dans Git ni les journaux.
set -euo pipefail
DOMAIN=tadbir-bank
[ "$(id -u)" = 0 ] || { echo "Lancer avec sudo"; exit 1; }
install -d -m 700 /etc/duckdns
if [ ! -s /etc/duckdns/token ] || [ "${1:-}" = "--nouveau-token" ]; then
  read -rsp "Token DuckDNS : " TOKEN; echo
  [[ "$TOKEN" =~ ^[0-9a-f-]{36}$ ]] || { echo "Format de token inattendu"; exit 1; }
  ( umask 077; printf '%s' "$TOKEN" > /etc/duckdns/token ); unset TOKEN
fi
cat > /usr/local/sbin/duckdns-update <<SCRIPT
#!/bin/bash
set -euo pipefail
T=\$(curl -sf -m 5 -X PUT -H 'X-aws-ec2-metadata-token-ttl-seconds: 60' http://169.254.169.254/latest/api/token)
IP=\$(curl -sf -m 5 -H "X-aws-ec2-metadata-token: \$T" http://169.254.169.254/latest/meta-data/public-ipv4)
# token passé par un fichier de config curl (pas dans la ligne de commande visible par ps)
R=\$(printf 'url = "https://www.duckdns.org/update?domains=$DOMAIN&ip=%s&token=%s"\n' "\$IP" "\$(cat /etc/duckdns/token)" | curl -sf -m 15 -K -)
[ "\$R" = OK ] && logger -t duckdns "$DOMAIN.duckdns.org -> \$IP" || { logger -t duckdns "échec de mise à jour (\$R)"; exit 1; }
SCRIPT
chmod 700 /usr/local/sbin/duckdns-update
cat > /etc/systemd/system/duckdns.service <<'UNIT'
[Unit]
Description=Mise a jour DuckDNS
Wants=network-online.target
After=network-online.target
[Service]
Type=oneshot
ExecStart=/usr/local/sbin/duckdns-update
UNIT
cat > /etc/systemd/system/duckdns.timer <<'UNIT'
[Unit]
Description=Mise a jour DuckDNS au demarrage puis toutes les 10 min
[Timer]
OnBootSec=30s
OnUnitActiveSec=10min
[Install]
WantedBy=timers.target
UNIT
systemctl daemon-reload
systemctl enable --now duckdns.timer >/dev/null
systemctl start duckdns.service && journalctl -t duckdns -n 1 --no-pager -o cat
