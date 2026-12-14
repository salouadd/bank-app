# Jenkins local pour le pipeline NeoBank (Jenkinsfile racine) : JDK 21, Maven, client Docker + Compose, Trivy, Gitleaks.
# Les outils sont copiés depuis leurs images officielles. Pour figer une version, remplacer :latest par un numéro vérifié.
FROM jenkins/jenkins:lts-jdk21

USER root

# openssl : génération des secrets et des clés JWT de la pile de test DAST
RUN apt-get update && apt-get install -y --no-install-recommends openssl && rm -rf /var/lib/apt/lists/*

# Maven 3.9 (même famille que les Dockerfiles des services)
COPY --from=maven:3.9-eclipse-temurin-21 /usr/share/maven /opt/maven
RUN ln -s /opt/maven/bin/mvn /usr/local/bin/mvn

# Client Docker récent + plugins compose et buildx (un vieux client est refusé par Docker 29+)
COPY --from=docker:cli /usr/local/bin/docker /usr/local/bin/docker
COPY --from=docker:cli /usr/local/libexec/docker/cli-plugins/ /usr/local/libexec/docker/cli-plugins/

# SCA (dépendances et images) et détection de secrets
COPY --from=aquasec/trivy:latest /usr/local/bin/trivy /usr/local/bin/trivy
COPY --from=ghcr.io/gitleaks/gitleaks:latest /usr/bin/gitleaks /usr/local/bin/gitleaks

# Utilisateur admin et job du pipeline, créés au premier démarrage (voir init.groovy.d)
COPY init.groovy.d/ /usr/share/jenkins/ref/init.groovy.d/

USER jenkins

RUN jenkins-plugin-cli --plugins \
    workflow-aggregator git credentials-binding timestamper junit ws-cleanup
