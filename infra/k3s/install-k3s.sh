#!/bin/bash
# Installe K3s (nœud unique) sur l'hôte NeoBank. À lancer en root sur l'EC2 (via SSM). Idempotent.
#  - Ingress : Traefik intégré à K3s (ingress-nginx est arrêté depuis mars 2026, plus de correctifs).
#  - Volumes persistants (local-path) sur le volume EBS /mnt/neobank-data (Stage 2).
#  - Images ECR : ecr-credential-provider de kubelet, avec le rôle IAM de l'instance (aucun secret stocké,
#    pas de jeton à renouveler à la main).
#  - Mémoire réservée au système et à Kubernetes, éviction avant saturation des 8 GiB.
#  - Secrets Kubernetes chiffrés au repos.
set -euo pipefail

K3S_VERSION="${K3S_VERSION:-v1.37.3+k3s1}"
ECR_PROVIDER_VERSION="${ECR_PROVIDER_VERSION:-v1.37.1}"
ECR_PROVIDER_SHA256="${ECR_PROVIDER_SHA256:-f05b9d72cfd73782e75943d746172cbad5bc89a0e42b0cd98b784565f1bfe33e}"
REGION="${AWS_REGION:-eu-west-1}"
DATA_DIR=/mnt/neobank-data

mountpoint -q "$DATA_DIR" || { echo "ERREUR : $DATA_DIR n'est pas monté (volume EBS du Stage 2)" >&2; exit 1; }
install -d -m 0700 "$DATA_DIR/k3s-storage"

# ---- ecr-credential-provider (vérifié par SHA-256)
CP_DIR=/var/lib/rancher/credentialprovider
install -d "$CP_DIR/bin"
if ! echo "$ECR_PROVIDER_SHA256  $CP_DIR/bin/ecr-credential-provider" | sha256sum -c --status 2>/dev/null; then
  curl -sSfL -o /tmp/ecr-credential-provider \
    "https://artifacts.k8s.io/binaries/cloud-provider-aws/${ECR_PROVIDER_VERSION}/linux/amd64/ecr-credential-provider-linux-amd64"
  echo "$ECR_PROVIDER_SHA256  /tmp/ecr-credential-provider" | sha256sum -c -
  install -m 0755 /tmp/ecr-credential-provider "$CP_DIR/bin/ecr-credential-provider"
  rm -f /tmp/ecr-credential-provider
fi
cat > "$CP_DIR/config.yaml" <<YAML
apiVersion: kubelet.config.k8s.io/v1
kind: CredentialProviderConfig
providers:
  - name: ecr-credential-provider
    matchImages:
      - "*.dkr.ecr.*.amazonaws.com"
    defaultCacheDuration: "6h"
    apiVersion: credentialprovider.kubelet.k8s.io/v1
    env:
      - name: AWS_REGION
        value: "${REGION}"
YAML

# ---- configuration K3s
install -d /etc/rancher/k3s
cat > /etc/rancher/k3s/config.yaml <<YAML
write-kubeconfig-mode: "0600"
secrets-encryption: true
default-local-storage-path: ${DATA_DIR}/k3s-storage
image-credential-provider-bin-dir: ${CP_DIR}/bin
image-credential-provider-config: ${CP_DIR}/config.yaml
kubelet-arg:
  - "system-reserved=cpu=250m,memory=512Mi"
  - "kube-reserved=cpu=250m,memory=768Mi"
  - "eviction-hard=memory.available<300Mi,nodefs.available<10%"
YAML

# ---- installation (script officiel, version figée)
if ! command -v k3s >/dev/null || ! k3s --version | grep -q "${K3S_VERSION%%+*}"; then
  curl -sfL https://get.k3s.io | INSTALL_K3S_VERSION="$K3S_VERSION" sh -s - server
else
  systemctl restart k3s
fi

# ---- attente du nœud et de Traefik
for i in $(seq 1 60); do
  k3s kubectl get nodes 2>/dev/null | grep -q ' Ready' && break
  sleep 5
done
for i in $(seq 1 60); do   # Traefik est déployé par le job helm-install-traefik
  k3s kubectl -n kube-system get deployment traefik >/dev/null 2>&1 && break
  sleep 5
done
k3s kubectl -n kube-system rollout status deployment/traefik --timeout=300s
k3s kubectl get nodes -o wide
