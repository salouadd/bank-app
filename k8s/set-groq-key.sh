#!/bin/bash
# Remplace la clé Groq dans le Secret, puis redémarre le coach. À lancer SUR LE SERVEUR, dans une session SSM :
#   sudo bash set-groq-key.sh        (la clé est demandée sans être affichée ni gardée dans l'historique)
set -euo pipefail
read -rsp "Clé API Groq : " KEY; echo
[ -n "$KEY" ] || { echo "Clé vide : rien changé" >&2; exit 1; }
B64=$(printf %s "$KEY" | base64 -w0)
k3s kubectl -n neobank patch secret neobank-secrets --type merge -p "{\"data\":{\"GROQ_API_KEY\":\"$B64\"}}" >/dev/null
k3s kubectl -n neobank rollout restart deployment/financial-coach-service
echo "Clé Groq mise à jour, coach redémarré."
