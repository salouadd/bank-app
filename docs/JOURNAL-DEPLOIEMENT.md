# Journal du projet NeoBank : ce qui a été fait, et pourquoi

- **Période** : 14 décembre 2026
- **Branche de travail** : `fix/admin-security-ci`. La pull request n°2 a été fusionnée dans `main` ; les commits suivants sont encore sur la branche.
- **Région AWS** : eu-west-1 (Irlande)

Ce document raconte, dans l'ordre, chaque étape réalisée : ce qui a été fait, **pourquoi**, et comment le résultat a été vérifié. Le détail des vulnérabilités est dans [`securite/RAPPORT-VULNERABILITES.md`](securite/RAPPORT-VULNERABILITES.md).

> Aucun secret ne figure dans ce document : mots de passe, tokens, clés API et clés privées sont volontairement absents.

---

## Sommaire

1. [L'application](#1-lapplication)
2. [Audit de départ (lecture seule)](#2-audit-de-départ-lecture-seule)
3. [Test de chaque service en local](#3-test-de-chaque-service-en-local)
4. [Correction de la faille ADMIN dans payment-service](#4-correction-de-la-faille-admin-dans-payment-service)
5. [Clé Groq (coach financier)](#5-clé-groq-coach-financier)
6. [Création automatique du premier administrateur](#6-création-automatique-du-premier-administrateur)
7. [Pipeline Jenkins DevSecOps local](#7-pipeline-jenkins-devsecops-local)
8. [Les builds Jenkins, leurs problèmes et leurs corrections](#8-les-builds-jenkins-leurs-problèmes-et-leurs-corrections)
9. [Correction des vulnérabilités](#9-correction-des-vulnérabilités)
10. [Stage 1 : serveur EC2 (Terraform)](#10-stage-1--serveur-ec2-terraform)
11. [Stage 2 : volume de données et dépôt ECR (Terraform)](#11-stage-2--volume-de-données-et-dépôt-ecr-terraform)
12. [Installation de K3s](#12-installation-de-k3s)
13. [État actuel de l'infrastructure AWS](#13-état-actuel-de-linfrastructure-aws)
14. [Exploitation au quotidien](#14-exploitation-au-quotidien)
15. [Coûts](#15-coûts)
16. [Écarts avec le plan de déploiement](#16-écarts-avec-le-plan-de-déploiement)
17. [Historique des commits](#17-historique-des-commits)
18. [Reste à faire](#18-reste-à-faire)
19. [Déploiement de NeoBank sur K3s](#19-déploiement-de-neobank-sur-k3s)
20. [Sauvegardes PostgreSQL](#20-sauvegardes-postgresql)
21. [CSP stricte (retrait de unsafe-inline)](#21-csp-stricte-retrait-de-unsafe-inline)
22. [HTTPS et nom de domaine](#22-https-et-nom-de-domaine)
23. [KYC obligatoire](#23-kyc-obligatoire)
24. [Chiffrement des données KYC](#24-chiffrement-des-données-kyc)
25. [Elastic IP et monitoring](#25-elastic-ip-et-monitoring)
26. [Test IDOR](#26-test-idor)
27. [Écran admin : statut réel des comptes](#27-écran-admin--statut-réel-des-comptes)
28. [CI mobile avec GitHub Actions](#28-ci-mobile-avec-github-actions)
29. [Mobile : écran protégé, verrouillage automatique, R8](#29-mobile--écran-protégé-verrouillage-automatique-r8)
30. [Mobile : épinglage TLS, détection du root, biométrie réparée](#30-mobile--épinglage-tls-détection-du-root-biométrie-réparée)

---

## 1. L'application

NeoBank est un monorepo de microservices Spring Boot 4.1.2 (Java 21) avec un frontend React.

| Service | Port | Rôle |
|---|---|---|
| api-gateway | 8080 | Point d'entrée unique (Spring Cloud Gateway). Vérifie les JWT, applique les rôles, limite le débit (Redis), gère CORS. |
| identity-service | 8081 | Inscription, connexion, JWT RS256 (JWKS), profils, KYC, double authentification TOTP |
| core-banking-service | 8082 | Comptes, soldes, dépôts et retraits (ADMIN) |
| payment-service | 8083 | Virements internes, SEPA et instantanés, avec idempotence |
| notification-service | 8084 | Notifications reçues par Kafka |
| financial-coach-service | 8086 | Analyse de budget par IA (Spring AI et Groq) |
| release-service | 8087 | Distribution de l'APK de l'application mobile |
| frontend | 8080 (nginx) | Application React/Vite servie par nginx, qui relaie `/api` vers le gateway |

Infrastructure : PostgreSQL 16, Kafka 3.8 (mode KRaft, sans ZooKeeper), Redis.
Sécurité : jetons JWT signés en RS256, rôles `ROLE_USER` et `ROLE_ADMIN`.

---

## 2. Audit de départ (lecture seule)

**Pourquoi** : avant de toucher à quoi que ce soit, il fallait comparer le plan (`plan_dep.pdf`) avec le code et avec ce qui existait vraiment sur AWS. Consigne : **aucune** création, modification ou suppression, ni sur AWS ni dans les fichiers.

### 2.1 Ce qui existait sur AWS

| Élément | État |
|---|---|
| VPC `deployment-vpc` (10.50.0.0/16) | ✅ Présent, avec 2 sous-réseaux publics (eu-west-1a et 1b), une passerelle Internet et une table de routage |
| Security groups `neobank-alb` et `neobank-workloads` | ✅ Présents |
| 8 dépôts ECR `neobank/*` | ✅ IMMUTABLE, scan à l'envoi, chiffrés AES256, politique de nettoyage. **Tous vides.** |
| Stage 1 (serveur de l'application) | ❌ Non appliqué : ni security group, ni paire de clés, ni rôle IAM, ni EC2 |
| Jenkins | 4 instances t4g.micro (arm64), toutes arrêtées, plus une Elastic IP attachée au contrôleur |

### 2.2 Écarts entre le plan et le dépôt

- Le plan cite un `config-server`, mais aucun code n'existe pour lui (son dépôt ECR existe quand même).
- `release-service` n'avait **pas** de dépôt ECR.
- Le plan parle de React Native pour le mobile ; l'application mobile est en réalité en Kotlin.
- Le plan indique PostgreSQL 17 ; `docker-compose.yml` utilise la 16.
- Les volumes des fichiers KYC et des APK n'étaient pas prévus dans la persistance.
- Le code Terraform de la fondation (VPC, ECR) **n'est pas dans le dépôt**.

### 2.3 Secrets écrits en dur dans le code

Aucun vrai secret trouvé. Il y avait seulement des valeurs par défaut faibles ou d'exemple :
- `${POSTGRES_PASSWORD:-password}` dans le compose du coach financier ;
- une clé Groq factice (`mock-key`) par défaut ;
- `ci-only-password` et `sonar-local-only` ;
- l'exemple `admin:s3cr3t` dans un README.

---

## 3. Test de chaque service en local

**Pourquoi** : vérifier que l'application fonctionne **avant** de la déployer, service par service, pour isoler les problèmes.

**Comment** :
- démarrage de chaque service seul avec `docker compose` ;
- un fichier `.env` aux secrets aléatoires et des clés JWT générées, gardés hors du dépôt ;
- des limites mémoire proches de celles visées pour K3s : 640 Mo par JVM, avec `-XX:MaxRAMPercentage=60` et `UseSerialGC`.

| Service | Démarrage | Mémoire mesurée | Tests fonctionnels |
|---|---|---|---|
| identity | 4,7 s | ~247 Mo | Inscription, connexion, JWKS, TOTP |
| core-banking | 5,2 s | ~263 Mo | Comptes, dépôt, contrôle d'accès (404/403/401) |
| payment | 4,6 s | ~279 Mo | Virements, idempotence, 409, 422, SEPA réglé |
| notification | — | ~288 Mo | Notifications reçues par Kafka |
| financial-coach | 6,4 s | ~386 Mo | Endpoints du coach |
| release | 4,5 s | ~342 Mo | `check-update`, protection ADMIN, rejet d'un faux APK (422) |
| api-gateway | 3,4 s | ~243 Mo | Routage, 401/403, CORS, 429 après 10 connexions |
| frontend | — | ~9 Mo | En-têtes de sécurité, relais `/api` |
| PostgreSQL / Kafka | — | 83 Mo / 301 Mo | — |

**Total : environ 2,6 Go.** Ce chiffre a servi à dimensionner le serveur de 8 Go.

**Résultat** : tout fonctionne. Les tests ont révélé une faille (section 4) et un manque pratique (section 6).

---

## 4. Correction de la faille ADMIN dans payment-service

**Problème** : un administrateur pouvait faire un virement **depuis le compte de n'importe quel client**. Le contrôle de propriété du compte était contourné pour le rôle ADMIN.

**Pourquoi c'était là** : les nouveaux comptes démarrent à 0 DH, et l'administrateur doit pouvoir créditer un compte (par exemple 100 DH) pour que le client puisse envoyer et recevoir de l'argent. Le droit ADMIN avait été élargi aux virements pour ça.

**Correction** :
- Le crédit d'un compte reste un droit ADMIN, mais il passe par le **dépôt** de core-banking-service (`/api/accounts/{id}/deposit`), qui est fait pour ça.
- Dans `payment-service/.../transfer/TransferService.java` (méthode `account()`), **un virement n'est possible que depuis un compte dont l'appelant est le propriétaire**, quel que soit son rôle. Sinon, le service répond 404, pour ne pas révéler que le compte existe.
- La règle couvre les virements internes, SEPA et instantanés.

**Vérification** :
- 3 nouveaux tests dans `TransferFlowTest` (un par type de virement) : un admin qui débite le compte d'un client reçoit 404, et aucun ordre ni mouvement n'est créé. Ces tests **échouent sans la correction** : vérifié sur une copie du code.
- Les 42 tests du service passent.
- En conditions réelles : un admin qui tente de débiter le compte de Bob reçoit 404 et le solde ne bouge pas. Le dépôt ADMIN fonctionne (100 → 200). Les virements entre clients fonctionnent.

---

## 5. Clé Groq (coach financier)

**Pourquoi** : le coach financier appelle l'API Groq pour analyser le budget. Sans clé valide, il utilise une clé factice et ne fonctionne pas.

**Ce qui a été fait** :
- la clé a été testée : `analyze-budget` répond 200 en 2,3 s, après le consentement de l'utilisateur (`PUT consent`) ;
- elle n'est **pas** dans le dépôt : elle vient de la variable d'environnement `GROQ_API_KEY` ;
- sur Kubernetes, elle ira dans le Secret `neobank-secrets`.

⚠️ La clé a été échangée dans la conversation : **il faut la régénérer** sur la console Groq.

---

## 6. Création automatique du premier administrateur

**Problème** : à chaque nouvelle base de données, il fallait créer l'administrateur **à la main, en SQL**.

**Correction** (`identity-service/.../config/AdminBootstrapRunner.java`) :
- Au démarrage, si les variables `INITIAL_ADMIN_EMAIL` et `INITIAL_ADMIN_PASSWORD` sont définies et qu'**aucun admin n'existe encore** :
  - l'utilisateur est promu ADMIN s'il existe déjà (son mot de passe ne change pas) ;
  - sinon, il est créé avec un mot de passe haché en BCrypt, le rôle `ROLE_ADMIN`, le statut ACTIVE, et un profil.
- Dès qu'un admin existe, le runner ne fait plus rien. Il n'écrase donc jamais un admin existant.
- Validations : les deux variables doivent être définies ensemble, l'email doit être valide, et le mot de passe doit faire au moins 12 caractères et au plus 72 octets (la limite de BCrypt). En cas d'erreur, **le service refuse de démarrer** : une erreur de configuration est visible tout de suite.
- Variables optionnelles : `INITIAL_ADMIN_FIRST_NAME` et `INITIAL_ADMIN_LAST_NAME`.
- Variables transmises par `docker-compose.yml` et documentées dans `.env.example`, `README.md` et `CONTRAT.md`.

**Vérification** :
- 8 tests unitaires : création, promotion, admin déjà présent, variables absentes, email sans mot de passe, mot de passe trop court, mot de passe trop long, email invalide ;
- 66 tests d'identity-service au vert ;
- en conditions réelles sur une base vide : admin créé et connexion avec le rôle ADMIN. Au redémarrage avec un autre email, rien n'est fait. Avec un mot de passe court, le démarrage est refusé.

---

## 7. Pipeline Jenkins DevSecOps local

**Pourquoi** : avant de déployer, vérifier la sécurité du code et des images avec des outils automatiques, dans un vrai pipeline Jenkins. Les choix ont été faits ensemble :
- **Trivy** pour l'analyse des dépendances, au lieu d'OWASP Dependency-Check ;
- **rapport seulement** : les scans signalent, ils ne bloquent pas le build ;
- un **Jenkins local** dans Docker, plutôt que les instances AWS arrêtées.

### 7.1 Fichiers créés

| Fichier | Rôle |
|---|---|
| `ci/jenkins/Dockerfile` | Image Jenkins (JDK 21) avec Maven, le client Docker et Compose, Trivy et Gitleaks |
| `ci/jenkins/init.groovy.d/01-security.groovy` | Compte `admin` créé au démarrage (mot de passe passé en variable) ; aucun accès anonyme |
| `ci/jenkins/init.groovy.d/02-node-and-job.groovy` | Configure le nœud `local-ci` et crée le job `neobank` (paramètres `BRANCH`, `RUN_TESTS`, `RUN_DAST`) |
| `ci/docker-compose.ci.yml` | Lance Jenkins sur `127.0.0.1:8088` seulement (pas accessible depuis le réseau) |
| `ci/docker-compose.dast.yml` | Pile de test pour ZAP, sans aucun port publié |
| `ci/gen-test-env.sh` | Génère des secrets jetables et des clés JWT pour la pile de test |
| `ci/zap-rules.tsv` | Avertissements ZAP volontairement ignorés, avec la raison de chacun |
| `Jenkinsfile` | Le pipeline complet |

### 7.2 Étapes du pipeline

1. Checkout de la branche, puis vérification des outils.
2. **Gitleaks** : recherche de secrets dans tout l'historique Git.
3. Compilation des 7 services.
4. **Tests** unitaires et d'intégration (Testcontainers).
5. **Frontend** : lint, tests, `npm audit` et build.
6. Packaging des JAR.
7. **SAST** : Semgrep sur le code Java et TypeScript.
8. **SCA des dépendances** : Trivy sur les JAR construits et `package-lock.json`.
9. Construction des 8 images Docker (avec `--pull`).
10. **SCA des images** : Trivy sur chaque image.
11. **DAST** : OWASP ZAP baseline sur la pile complète démarrée.
12. Archivage des rapports, puis nettoyage : la pile de test est arrêtée, et les secrets et clés sont supprimés.

---

## 8. Les builds Jenkins, leurs problèmes et leurs corrections

| Build | Résultat | Problème | Correction |
|---|---|---|---|
| n°1 | ❌ | `RateLimitIntegrationTests.healthNEstJamaisLimite` attendait 200 mais recevait **401**. Le test appelait `/actuator/health`, réservé aux ADMIN. Le bug était déjà dans le code d'origine. Comme le test échouait, **aucun scan ne s'est exécuté**. | Le test appelle maintenant la sonde publique `/healthz`. `/healthz` est exemptée de la limite de débit dans `RateLimitFilter` et `UserRateLimitFilter`, pour que les sondes Kubernetes ne soient jamais bloquées. Un `catchError` sur les tests laisse les scans s'exécuter même si un test échoue. |
| n°2 | ❌ | Trivy s'arrêtait en erreur : Maven Central répondait **« 429 Too Many Requests »** quand Trivy lisait les `pom.xml`. | Trivy analyse **hors ligne les JAR construits** (`rootfs --offline-scan`). C'est plus juste : on voit les dépendances réellement embarquées, transitives comprises. |
| n°3 | ✅ | Premier build complet : **5 CRITICAL et 84 HIGH** relevés. | Section 9 |
| n°4 | ✅ | Après correction : 0 CRITICAL et 0 HIGH. ZAP signale 2 nouveaux avertissements faibles. | Section 9 |
| n°5 | ✅ | Plus qu'un avertissement ZAP (CSP), gardé volontairement | — |

---

## 9. Correction des vulnérabilités

Le détail complet est dans [`securite/RAPPORT-VULNERABILITES.md`](securite/RAPPORT-VULNERABILITES.md). En résumé :

| Problème | Pourquoi | Correction |
|---|---|---|
| **5 CRITICAL dans nginx 1.30.6** (HTTP/2, HTTP/3, mail) et brotli, image frontend | L'image officielle `nginx-unprivileged` restait en 1.30.6, même dans sa version la plus récente, avec un nginx figé | L'image frontend utilise **Alpine 3.24 avec son nginx 1.30.9**, toujours sans les droits root (utilisateur `nginx`) |
| HIGH dans openssl, busybox, sqlite, curl, libxml2… (images Alpine) | Paquets de l'image de base pas à jour | `apk upgrade` au build |
| HIGH dans glibc (images Ubuntu) | Même cause | `apt-get upgrade -y` au build |
| HIGH dans `lz4-java` 1.11.2 et `snappy-java` 1.1.10.7 | Dépendances transitives du client Kafka | Versions **1.11.4** et **1.1.10.9** forcées dans les `pom.xml` d'identity, payment et notification |
| Images de base anciennes | Le cache Docker réutilisait de vieilles couches | `docker compose build --pull` |
| ZAP : en-têtes COOP/COEP/CORP absents | Pas d'isolation entre origines | En-têtes ajoutés dans `frontend/nginx.conf` |
| ZAP : IP privée dans le JavaScript | Texte d'exemple `192.168.1.20` | Remplacé par `192.168.x.x` |
| ZAP : `robots.txt` absent | La SPA renvoyait `index.html` | Un vrai `frontend/public/robots.txt` |

**Résultat** :
- dépendances : 0 vulnérabilité ;
- les 8 images : 0 CRITICAL et 0 HIGH ;
- ZAP : 0 échec.

Les MEDIUM restants viennent des images Ubuntu, pour lesquelles Ubuntu n'a pas encore publié de correctif.

---

## 10. Stage 1 : serveur EC2 (Terraform)

**Pourquoi** : créer le serveur unique qui fera tourner K3s et toute l'application (section 12.2 du plan).

**Code** : `infra/terraform/stage1/`, avec un état Terraform local exclu de Git.

### 10.1 Décisions prises

| Décision | Pourquoi |
|---|---|
| **Identifiants root d'AWS** | Choix de l'utilisateur. Le risque a été signalé : il est recommandé de passer plus tard à un utilisateur IAM dédié. |
| **Accès administrateur par AWS SSM Session Manager, sans port 22 ouvert** | L'IP publique de l'utilisateur change (41.92.100.47, puis 41.92.100.214 quelques minutes plus tard). Une règle SSH limitée à une IP aurait coupé l'accès à chaque changement. Avec SSM, on passe par l'API AWS : **aucun port d'administration n'est exposé** et l'IP n'a plus d'importance. La clé SSH reste utilisable à travers SSM. |
| **Pas d'Elastic IP pour le moment** | Une Elastic IP est facturée **même quand le serveur est arrêté** (environ 3,65 $ par mois). Sans elle, l'IP publique n'est payée que quand le serveur tourne. Contrepartie : l'IP change à chaque redémarrage. |
| **Utilisation du VPC existant, sans le modifier** | La fondation a été créée ailleurs ; Terraform la lit seulement (`data sources`). |

### 10.2 Ressources créées (9)

| # | Ressource | Détail |
|---|---|---|
| 1 | Security group `neobank-app-host` | Dans `deployment-vpc` |
| 2 | Règle d'entrée HTTP | Port 80 depuis `0.0.0.0/0`. **C'est la seule entrée ouverte.** |
| 3 | Règle de sortie | Tout le trafic (paquets, ECR, Groq) |
| 4 | Paire de clés `neobank-app-host` | Clé ed25519 ; la clé privée reste sur le poste (`~/.ssh/neobank-app-host`) |
| 5 | Rôle IAM `neobank-app-host` | Pour l'instance |
| 6 | Politique `neobank-ecr-pull-only` | Téléchargement des images ECR uniquement, aucun envoi |
| 7 | Attachement de `AmazonSSMManagedInstanceCore` | Pour l'agent SSM |
| 8 | Profil d'instance | Attache le rôle à l'EC2 |
| 9 | EC2 `i-0c8cdfd659693b01a` | m7i-flex.large (2 vCPU, 8 Gio, éligible free tier), Ubuntu 24.04, eu-west-1a. Disque de 30 Go gp3 **chiffré**. Seul IMDSv2 est accepté, avec 1 saut, pour que les pods ne puissent pas lire les identifiants du rôle. |

**Script de premier démarrage** (`user-data.sh.tftpl`) : 4 Go de swap (swappiness à 10), mises à jour système, Docker, AWS CLI, `jq`, `curl`, et l'outil d'authentification ECR.

**Vérifications faites** :
- instance `running` avec le profil IAM ;
- SSM en ligne, et SSH à travers SSM fonctionnel ;
- port 22 fermé depuis Internet ;
- requête sans jeton IMDS refusée (401) ;
- obtention d'un jeton ECR possible, mais toute autre action ECR refusée (`AccessDenied`) ;
- swap actif, Docker actif ;
- fondation et instances Jenkins inchangées ;
- un nouveau `terraform plan` ne montre aucun écart.

---

## 11. Stage 2 : volume de données et dépôt ECR (Terraform)

**Pourquoi** : les données (PostgreSQL, Kafka, fichiers KYC, APK) doivent **survivre** à un redémarrage ou à la recréation du serveur. Et il manquait un dépôt ECR pour `release-service`.

**Code** : `infra/terraform/stage2/`, avec un état local.

| # | Ressource | Détail |
|---|---|---|
| 1 | Volume EBS `neobank-data` (`vol-0e7711a9c7d2404cc`) | 20 Go gp3 **chiffré**, en eu-west-1a. **`prevent_destroy`** : Terraform refuse de le supprimer. |
| 2 | Attachement du volume | À l'EC2, en `/dev/sdf` (vu comme `/dev/nvme1n1` sur le serveur) |
| 3 | Dépôt ECR `neobank/release-service` | Mêmes réglages que les 8 autres : IMMUTABLE, scan à l'envoi, AES256 |
| 4 | Politique de nettoyage | Images sans étiquette supprimées après 7 jours, 10 versions gardées au maximum |

**Préparation du volume sur le serveur (via SSM)** :
- formatage en ext4 **seulement si le disque est vide**, pour ne jamais effacer de données ;
- montage sur **`/mnt/neobank-data`** ;
- ligne dans `/etc/fstab` avec l'UUID et l'option `nofail`.

**Vérifications faites** : volume `in-use`, chiffré, monté et accessible en écriture ; aucun écart dans Terraform. L'Elastic IP prévue par le plan au Stage 2 a été **reportée** (section 10.1).

---

## 12. Installation de K3s

**Pourquoi** : K3s est une distribution Kubernetes légère, adaptée à un seul serveur de 8 Go, sans le coût du plan de contrôle d'EKS (section 6.2 du plan).

**Script** : `infra/k3s/install-k3s.sh`. Il peut être relancé sans risque et a été exécuté via SSM.

| Réglage | Pourquoi |
|---|---|
| K3s **v1.37.3+k3s1**, version figée | Installation reproductible |
| **Traefik** comme Ingress, au lieu d'ingress-nginx | **ingress-nginx a été arrêté par Kubernetes en mars 2026** : plus aucun correctif de sécurité. Traefik est intégré à K3s, maintenu, et consomme moins de mémoire. |
| Stockage `local-path` sur `/mnt/neobank-data/k3s-storage` | Les volumes persistants sont sur le volume EBS, pas sur le disque système |
| `ecr-credential-provider` v1.37.1 (somme SHA-256 vérifiée) | kubelet télécharge les images ECR avec **le rôle IAM de l'instance**. Aucun mot de passe stocké, aucun jeton à renouveler toutes les 12 heures. |
| Mémoire réservée : 512 Mio pour le système, 768 Mio pour Kubernetes, éviction sous 300 Mio | Garder le serveur stable si les applications consomment trop |
| `secrets-encryption: true` | Secrets Kubernetes **chiffrés au repos** |
| `write-kubeconfig-mode: 0600` | Fichier d'accès au cluster lisible seulement par root |

**Vérifications faites** :
- nœud `Ready` ; CoreDNS, Traefik, local-path et metrics-server en `Running` ;
- mémoire allouable aux applications : **6,05 Gio**, CPU 1,5 ;
- chiffrement des Secrets activé ;
- Traefik répond sur le port 80 depuis Internet (404, normal tant que rien n'est déployé) ;
- ports 22, 443, 6443 (API Kubernetes) et 10250 (kubelet) **fermés** depuis Internet ;
- mémoire utilisée à vide : 1,4 Gio.

---

## 13. État actuel de l'infrastructure AWS

| Élément | Valeur |
|---|---|
| Instance | `i-0c8cdfd659693b01a`, m7i-flex.large, eu-west-1a |
| IP publique | Change à chaque redémarrage (54.229.186.192 au 14/12/2026) |
| Security group | `sg-0cc89f9b728db0785` : seul le port 80 est ouvert en entrée |
| Disques | 30 Go système, et 20 Go de données (`vol-0e7711a9c7d2404cc`) sur `/mnt/neobank-data` |
| Kubernetes | K3s v1.37.3 avec Traefik |
| Dépôts ECR | 9 (`neobank/*`), **encore vides** |
| Jenkins AWS | 4 instances arrêtées, inchangées |

---

## 14. Exploitation au quotidien

Une fois pour toutes, dans `~/.zshrc` :
```bash
export AWS_PROFILE=devsecops
export AWS_REGION=eu-west-1
export PATH=$HOME/.local/bin:$PATH   # terraform et session-manager-plugin
```

Se connecter au serveur :
```bash
aws ssm start-session --target i-0c8cdfd659693b01a
sudo -iu ubuntu                       # une fois connecté
sudo k3s kubectl get pods -A          # état du cluster
```

En SSH, à travers SSM :
```bash
ssh -i ~/.ssh/neobank-app-host \
  -o ProxyCommand='aws ssm start-session --target %h --document-name AWS-StartSSHSession --parameters portNumber=%p' \
  ubuntu@i-0c8cdfd659693b01a
```

Arrêter et redémarrer le serveur pour économiser les crédits :
```bash
aws ec2 stop-instances  --instance-ids i-0c8cdfd659693b01a
aws ec2 start-instances --instance-ids i-0c8cdfd659693b01a
aws ec2 describe-instances --instance-ids i-0c8cdfd659693b01a \
  --query 'Reservations[0].Instances[0].PublicIpAddress' --output text   # nouvelle IP
```

Terraform :
```bash
cd infra/terraform/stage1   # ou stage2
terraform plan              # doit afficher "No changes"
```
⚠️ Les fichiers `terraform.tfstate` n'existent **que sur le poste**. Il ne faut pas les supprimer : sans eux, Terraform ne peut plus gérer les ressources.

Jenkins local : http://localhost:8088 (job `neobank`).

---

## 15. Coûts

Ces coûts sont prélevés sur les crédits AWS (environ 133 $ au départ).

| Élément | Serveur en marche | Serveur arrêté |
|---|---|---|
| EC2 m7i-flex.large | Facturé à l'heure (éligible free tier) | 0 |
| IPv4 publique | ~0,005 $/h | 0 (pas d'Elastic IP) |
| Disque de 30 Go et volume de 20 Go | ~4 $/mois | ~4 $/mois |
| ECR | Quelques centimes par Go stocké | Pareil |

**Conseil** : arrêter le serveur quand on ne travaille pas dessus.

---

## 16. Écarts avec le plan de déploiement

| Plan | Réalisé | Raison |
|---|---|---|
| SSH limité à 196.77.19.52/32 | **SSM**, aucun port 22 | IP de l'opérateur variable ; aucun port d'administration exposé |
| Elastic IP au Stage 2 | **Reportée** | Pas de frais quand le serveur est arrêté |
| Ingress nginx | **Traefik** | ingress-nginx arrêté en mars 2026 |
| 8 dépôts ECR | 9 (ajout de `release-service`) | Service absent du plan |
| `config-server` | Pas de code ; dépôt ECR inutilisé | — |
| Utilisateur IAM dédié (recommandé) | Identifiants root | Choix de l'utilisateur |

---

## 17. Historique des commits

| Commit | Contenu |
|---|---|
| `54721dc` | Faille ADMIN des virements, création du premier admin, scans de sécurité dans le pipeline |
| `e7ce210` | `/healthz` jamais limitée ; scans exécutés même si un test échoue |
| `77e799c` | SCA Trivy sur les JAR, sans appel à Maven Central |
| `c29a364` | Correction des CVE (nginx Alpine, mises à jour système, lz4 et snappy, `--pull`) |
| `755ab03` | Avertissements ZAP (en-têtes, IP d'exemple, `robots.txt`, règles ZAP) |
| `a335d3d` | Rapport des vulnérabilités |
| `e72c6c9` | Terraform du Stage 1 |
| `7151c46` | Terraform du Stage 2 |

Le fichier `plan_dep.pdf` n'est **volontairement jamais commité** : il est exclu dans `.git/info/exclude`.

---

## 18. Reste à faire

### Déploiement
1. ~~Envoyer les 8 images vers ECR~~ : fait (section 19).
2. ~~Écrire les manifests Kubernetes~~ : fait (section 19).
3. ~~Déployer et tester~~ : fait (section 19).
3 bis. Remplacer la clé Groq factice par la vraie avec `k8s/set-groq-key.sh` (section 19.5).
4. Ajouter au pipeline Jenkins l'envoi vers ECR et le déploiement sur K3s (CD).
5. Plus tard : Elastic IP ou DNS gratuit, et HTTPS.
6. ~~Sauvegardes régulières avec `pg_dump`~~ : fait (section 20).

### Sécurité
- **Supprimer les deux tokens GitHub et régénérer la clé Groq**, échangés dans la conversation.
- Retirer `'unsafe-inline'` de la CSP après un test de l'interface dans un navigateur.
- Passer les 5 images Ubuntu sur Alpine pour éliminer les MEDIUM restants.
- Mettre à jour Semgrep ; ajouter `.gitleaks.toml` ; remplacer l'exemple `s3cr3t` dans le README.
- Passer les clés JWT à 3072 bits.
- Créer un utilisateur IAM dédié au lieu des identifiants root.

---

## 19. Déploiement de NeoBank sur K3s

### 19.1 Envoi des images vers ECR

- **Quoi** : les 8 images ont été construites en x86_64 avec `--pull`, étiquetées avec le SHA du commit **`7151c46`**, puis envoyées dans les dépôts `neobank/*`. Le frontend va dans `neobank/web-frontend`.
- **Pourquoi** : le serveur télécharge les images depuis ECR. Les dépôts sont IMMUTABLE : une étiquette désigne toujours exactement la même image, ce qui rend les déploiements traçables.
- **Remarque** : Docker envoie un *index* multi-plateforme (image et attestations). Le scan de base d'ECR n'analyse pas ces index, mais ces images avaient déjà été analysées par Trivy dans Jenkins (0 CRITICAL, 0 HIGH).

### 19.2 Manifests (`k8s/`)

| Fichier | Contenu |
|---|---|
| `00-namespace.yaml` | Namespace `neobank`, niveau de sécurité des pods « baseline » imposé et « restricted » signalé en avertissement |
| `10-postgres.yaml` | PostgreSQL 16, volume de 5 Go, script d'initialisation qui crée une base et un utilisateur par service |
| `11-redis.yaml` | Redis pour la limite de débit, sans persistance |
| `12-kafka.yaml` | Kafka 3.8 en mode KRaft, volume de 5 Go, tas Java de 384 Mo |
| `20` à `26-*.yaml` | Les 7 services Java : variables identiques à `docker-compose.yml`, mots de passe lus dans les Secrets |
| `30-frontend.yaml` | nginx, et l'Ingress Traefik : **seule entrée publique** |
| `40-network-policies.yaml` | Pare-feu interne : tout est refusé par défaut, puis chaque flux nécessaire est autorisé |
| `cluster/traefik-config.yaml` | `externalTrafficPolicy: Local`, pour garder l'IP réelle du visiteur |
| `kustomization.yaml` | Liste des fichiers et des images. `ECR_REGISTRY` et `IMAGE_TAG` sont remplacés au déploiement : aucun numéro de compte AWS dans Git. |
| `create-secrets.sh` | Génère les Secrets **sur le serveur** (section 19.3) |
| `set-groq-key.sh` | Remplace la clé Groq sans l'afficher |
| `deploy.sh` | Déploie depuis le poste, via SSM |

**Durcissement**, repris de `docker-compose.yml` :
- utilisateur non root, avec l'UID réel de chaque image ;
- système de fichiers en lecture seule, avec `/tmp` en emptyDir de 64 Mo ;
- toutes les capacités Linux retirées, aucune élévation de privilèges, profil seccomp `RuntimeDefault` ;
- pas de jeton de compte de service monté dans les pods.

**Mémoire** : les mêmes réglages que les tests locaux.
- Services Java : 384 Mio demandés, 640 Mio au maximum. Options : `MaxRAMPercentage=60`, `SerialGC`, `ExitOnOutOfMemoryError`.
- Somme des limites : environ 5,8 Gio, pour 6,05 Gio allouables.

**Sondes** :
- `startupProbe` jusqu'à 5 minutes, car les JVM démarrent ensemble sur 2 vCPU ;
- puis `readiness` et `liveness` sur `/actuator/health/*`, ou `/healthz` pour le gateway.

**Limite de débit** : `RATE_LIMIT_TRUSTED_PROXIES=2`. Deux proxys se trouvent devant le gateway (Traefik puis nginx), donc l'IP du client est l'avant-dernière de `X-Forwarded-For`.

### 19.3 Secrets

**Pourquoi les générer sur le serveur** : aucun mot de passe ne passe par Git, par le poste ou par les journaux SSM.

`create-secrets.sh` crée :
- **`neobank-secrets`**, avec 14 valeurs :
  - mots de passe des 6 bases et du superutilisateur PostgreSQL (hexadécimal aléatoire) ;
  - mots de passe des comptes techniques de core-banking ;
  - clé de chiffrement TOTP ;
  - admin initial `admin@neobank.ma`, avec un mot de passe aléatoire ;
  - clé Groq, factice au départ.
- **`neobank-jwt-keys`** : paire de clés RSA **3072 bits**, en suivant la recommandation du rapport de sécurité.

Le script **ne remplace jamais** un Secret existant, sinon les mots de passe ne correspondraient plus aux bases déjà créées. Les Secrets sont chiffrés au repos par K3s.

### 19.4 Déploiement et vérifications (14/12/2026)

`k8s/deploy.sh 7151c46` : **11 pods `Running`, 0 redémarrage**. Les images ont été téléchargées depuis ECR grâce au rôle IAM de l'instance, ce qui confirme que `ecr-credential-provider` fonctionne.

Test de bout en bout à travers Traefik :

| Test | Résultat |
|---|---|
| Frontend et `/healthz` | 200 |
| API sans jeton | 401 |
| Inscription et connexion de 2 clients | 201 / 200 |
| Connexion de l'admin créé automatiquement | 200, `ROLE_ADMIN` |
| L'admin ouvre les comptes / un client essaie | 201 / **403** |
| Dépôt de 100 par l'admin | 200 |
| Virement de 20 entre clients (IBAN valides) | 201, `COMPLETED`. Soldes 80 / 20. |
| L'admin tente de débiter le compte d'un client | **404** (correctif de la section 4) |
| Notification par Kafka | Reçue |
| Coach (consentement) | 200 |
| `/api/actuator/*` | 401 |
| 12 connexions ratées depuis Internet | 10 × 401, puis **429** : la limite de débit fonctionne |
| IP vue par le gateway | La vraie IP publique du visiteur |
| Un pod non autorisé tente de joindre postgres, kafka, identity ou frontend | **Bloqué** par les NetworkPolicies |
| En-têtes depuis Internet | CSP, X-Frame-Options et COOP présents |

**Mémoire au repos** : 3,9 Gio utilisés sur 7,6, et 3,7 Gio disponibles. Les services Java consomment entre 220 et 325 Mio, Kafka 361 Mio, PostgreSQL 136 Mio.

### 19.5 Opérations courantes

Le mot de passe de l'admin initial, à lire dans une session SSM. Il ne s'affiche que dans votre terminal :
```bash
aws ssm start-session --target i-0c8cdfd659693b01a
sudo k3s kubectl -n neobank get secret neobank-secrets -o jsonpath='{.data.INITIAL_ADMIN_PASSWORD}' | base64 -d; echo
```

Mettre la vraie clé Groq. Elle est demandée sans être affichée :
```bash
sudo bash /root/neobank-k8s/set-groq-key.sh
```

Redéployer une nouvelle version, une fois ses images envoyées dans ECR :
```bash
k8s/deploy.sh <étiquette>
```

L'application est sur `http://<IP publique>` : 54.229.186.192 au 14/12/2026. L'IP change si le serveur est arrêté puis redémarré.

---

## 20. Sauvegardes PostgreSQL

**Pourquoi** : le volume EBS survit à la perte du serveur, mais **pas à une erreur**. Une suppression accidentelle, une corruption ou une mauvaise migration y serait aussi enregistrée. Le plan prévoit donc des sauvegardes `pg_dump`, avec une copie sur le poste.

**Ce qui a été mis en place :**

| Élément | Détail |
|---|---|
| `k8s/50-postgres-backup.yaml` | Tâche planifiée Kubernetes (CronJob) **chaque nuit à 02:00 UTC** : `pg_dumpall`, compressé, sur un volume dédié de 2 Go. **7 jours** gardés. |
| Contrôles intégrés | `pipefail` : si `pg_dumpall` échoue, la tâche échoue au lieu d'afficher un faux « OK ». L'archive doit être lisible, et le dump doit se terminer par « database cluster dump complete ». |
| Sécurité | Utilisateur non root (`postgres`, UID 70), système de fichiers en lecture seule, mot de passe lu dans le Secret. Une NetworkPolicy autorise seulement cette tâche (en plus des services) à joindre PostgreSQL. |
| `infra/backup/fetch-latest-backup.sh` | Rapatrie la dernière sauvegarde sur le poste dans `~/neobank-backups` (droits 700/600), par SSH à travers SSM. L'archive est vérifiée. |

**Ce que le premier essai a révélé :**
- La connexion a été refusée : la NetworkPolicy, mise à jour quelques secondes avant, n'était pas encore active.
- Le script affichait quand même « Sauvegarde OK » avec un fichier vide, car l'erreur était masquée par le tube vers `gzip`.
- Corrigé par les contrôles décrits ci-dessus.

**Vérification de restauration** (14/12/2026) : la sauvegarde rapatriée a été restaurée dans un PostgreSQL 16 jetable. Résultat : les **6 bases** sont recréées, avec leurs utilisateurs (1 ADMIN et 4 clients de test) et le virement `COMPLETED`. Le conteneur de test a été supprimé ensuite.

**Commandes :**
```bash
# sauvegarde immédiate (dans une session SSM)
sudo k3s kubectl -n neobank create job backup-$(date +%s) --from=cronjob/postgres-backup
# copier la dernière sauvegarde sur le poste
infra/backup/fetch-latest-backup.sh
# restaurer (sur une base vide)
gzip -dc neobank-AAAAMMJJ-HHMMSS.sql.gz | psql -U postgres -d postgres
```

---

## 21. CSP stricte (retrait de unsafe-inline)

**Pourquoi** : ZAP signalait `style-src 'unsafe-inline'` dans la politique de sécurité du contenu (CSP). Ce réglage permet d'injecter du CSS dans la page, une technique utilisée pour voler des données affichées. C'était le dernier avertissement de ZAP.

**Ce qui a été fait :**
- `frontend/nginx.conf` : `style-src 'self'`.
- Les quelques `style={...}` de React ne sont pas concernés : ils passent par le DOM (CSSOM), que la CSP n'interdit pas, contrairement aux balises `<style>` ou aux attributs `style` écrits directement dans le HTML.
- **Un test automatique dans Chromium** (Playwright) a parcouru **24 pages**, en visiteur, client et admin, en thème clair et sombre, et a enregistré chaque violation CSP.
- **Une alerte cachée découverte** : la bibliothèque zod v4 teste `new Function` au premier usage (pour compiler les schémas), ce que `script-src 'self'` refuse. Corrigé avec `frontend/src/zodConfig.ts` (`z.config({ jitless: true })`) : la validation reste identique, sans `eval`.
- Résultat : **0 violation CSP**, affichage intact (vérifié sur captures d'écran), lint et 63 tests du frontend OK. Déployé en version `63dcbe1`. Seule l'image du frontend a été reconstruite ; les 7 autres ont reçu la nouvelle étiquette, avec une empreinte identique.

---

## 22. HTTPS et nom de domaine

**Pourquoi** : en HTTP, mots de passe et jetons JWT circulent en clair. Un certificat reconnu par les navigateurs nécessite un nom de domaine. Sans Elastic IP (pour ne rien payer quand le serveur est arrêté), l'IP change à chaque démarrage : il faut donc un DNS dynamique.

**Choix** : **DuckDNS**, gratuit, domaine `tadbir-bank.duckdns.org`, avec un certificat **Let's Encrypt** géré par Traefik, l'Ingress déjà en place dans K3s.

| Élément | Détail |
|---|---|
| Terraform (stage 1) | Port **443** ouvert (règle `https` du groupe de sécurité). |
| `infra/duckdns/setup-duckdns.sh` | Lancé sur le serveur. Le token est saisi sans écho et stocké dans `/etc/duckdns/token` (root, 0600). Un timer systemd met à jour l'IP **au démarrage puis toutes les 10 min** ; l'IP vient des métadonnées de l'instance (IMDSv2). Le token n'apparaît jamais dans la ligne de commande. |
| `k8s/cluster/traefik-config.yaml` | Redirection permanente HTTP vers HTTPS. Résolveur ACME `le` avec défi **HTTP-01** sur le port 80. Certificats stockés sur un volume persistant (pas de nouvelle demande à chaque redémarrage). Stratégie `Recreate` (volume RWO). |
| `k8s/30-frontend.yaml` | L'Ingress répond seulement pour `tadbir-bank.duckdns.org`, en HTTPS. Un Middleware Traefik ajoute **HSTS** (1 an). |

**Problèmes rencontrés :**
1. `tlsChallenge: {}` : le chart Helm ignore une valeur vide, et Traefik répondait « challenge not specified ». Corrigé avec une valeur explicite.
2. Le défi TLS-ALPN (port 443) a ensuite échoué (« unrecognized name »), la validation tombant pendant le redémarrage de Traefik. Comme Let's Encrypt bloque après 5 échecs par heure, je suis passé au défi **HTTP-01**. Avant de relancer, j'ai vérifié que `/.well-known/acme-challenge/` répondait 404 et non par la redirection. Certificat obtenu du premier coup.

**Vérifications depuis Internet** (14/12/2026) :
- `http://` renvoie 301 vers `https://`.
- Certificat Let's Encrypt valide jusqu'au 14/03/2027, renouvelé automatiquement par Traefik.
- En-têtes HSTS, CSP et X-Frame-Options présents.
- TLS 1.2 et 1.3 acceptés, TLS 1.1 refusé.
- L'accès direct par l'IP ne sert plus l'application (404).
- Test de bout en bout en HTTPS : inscription, connexion, rôles, dépôt, virement 80/20, notification Kafka, coach, actuator bloqué. Tout est OK.

---

## 23. KYC obligatoire

**Le problème** : à l'inscription, un client reçoit le statut `PENDING_KYC`, qui passe à `ACTIVE` quand l'admin valide sa pièce d'identité. Mais **aucun service ne lisait ce statut**. L'admin pouvait ouvrir un compte bancaire, et le client faire des virements, sans avoir jamais envoyé de pièce. En banque, c'est interdit (lutte contre le blanchiment).

**Pourquoi** : l'application est découpée en microservices. Seul Identity connaît le statut KYC ; Core Banking et Payments ne vérifiaient que le rôle (`USER` ou `ADMIN`). Le contrat d'API ne définissait que les routes KYC, sans règle d'accès.

**Correction** (commit `ab02bea`, déployée le 15/12/2026) :

| Service | Règle |
|---|---|
| Identity | Nouvelle route `GET /users/admin/{id}` (ADMIN) : statut d'un client |
| Core Banking | Avant d'ouvrir un compte, demande le statut à Identity avec le JWT de l'admin. Réponses : `409 KYC_REQUIRED` si le statut n'est pas `ACTIVE`, `404` si le client n'existe pas, `503` si Identity ne répond pas. Jamais d'ouverture par défaut. |
| Payments | Virements (interne, SEPA, instantané) et ajout de bénéficiaire : `403 KYC_REQUIRED` si le claim `status` du JWT n'est pas `ACTIVE` (claim absent = refus) |
| Frontend | Client non `ACTIVE` redirigé vers `/kyc`, avec un message. Côté admin, « Ouvrir un compte » remplacé par « KYC à valider ». |

Le statut dans le JWT est figé jusqu'à la reconnexion suivante (jeton de 15 min). Après validation du KYC, le client doit se reconnecter, et le message le lui indique.

**Vérifications :**
- Tests automatiques : identity 68, core-banking 69, payment 48, frontend 65, tous OK.
- Trivy : 0 CVE HIGH ou CRITICAL sur les 4 images reconstruites.
- Parcours en ligne, en HTTPS :
  - inscription, puis bénéficiaire, virement et ouverture de compte par l'admin, tous refusés ;
  - envoi de la pièce, puis validation par l'admin : statut `ACTIVE` ;
  - ouverture de compte acceptée ;
  - ancien jeton toujours refusé, puis bénéficiaire accepté après reconnexion ;
  - client de test supprimé ensuite.

**Situation au déploiement** : 4 clients réels inscrits avant la correction ont déjà un compte bancaire, sans KYC validé. Ils ne peuvent plus faire de virement, et le site les envoie vers la page KYC pour envoyer leur pièce.

---

## 24. Chiffrement des données KYC

**Constat** : les scans des pièces d'identité et les numéros de pièce étaient stockés **en clair**, dans le volume et dans la base. Seul le disque AWS était chiffré, ce qui protège du vol du disque mais pas d'un accès au serveur, à la base ou à une sauvegarde. Le numéro était seulement masqué à l'affichage (`****1234`).

**Correction** (commit `dc628a8`, déployée le 15/12/2026), dans identity-service :

| Donnée | Protection |
|---|---|
| Scans (PDF, JPEG, PNG) | Chiffrés en **AES-256-GCM** avant d'être écrits sur le disque (en-tête `NBKYC1`), déchiffrés seulement quand l'admin les télécharge |
| Numéro de pièce | Chiffré en AES-256-GCM dans la base (`v1:…`) |
| Empreinte du numéro | **HMAC-SHA256** avec une clé distincte : on retrouve une même pièce sans la déchiffrer. Une pièce déjà validée pour un autre client est refusée. |
| Clés | Secret Kubernetes séparé `neobank-kyc-keys`, créé par `create-secrets.sh`. Obligatoires hors développement : le service refuse de démarrer sans elles. Elles ne sont ni dans Git ni dans les sauvegardes de la base. |

GCM authentifie les données : un fichier modifié ou une mauvaise clé fait échouer la lecture, et l'application ne renvoie jamais de contenu altéré.

**Migration** : au démarrage, le service chiffre ce qui existait déjà. Elle est idempotente et sans données personnelles dans les journaux. Avant le déploiement, j'ai fait une sauvegarde de la base et une copie des pièces (root seulement). La copie a été supprimée une fois la migration validée.

**Vérifications :**
- Tests : identity 81 (13 nouveaux : aller-retour, altération, mauvaise clé, empreinte normalisée, validation des clés, migration, remplacement atomique).
- Trivy : 0 CVE HIGH ou CRITICAL sur l'image.
- Sur le serveur :
  - « 1 document number(s) and 1 file(s) encrypted » ;
  - plus aucun fichier ni numéro en clair ;
  - le document existant, téléchargé par l'admin, est **identique octet pour octet** à l'original.
- Parcours en ligne : nouvelle pièce enregistrée chiffrée (`NBKYC1`, `v1:`) ; même pièce envoyée par un autre client refusée (400).

**À retenir :**
- **Sauvegarder les clés `neobank-kyc-keys` hors du serveur** (gestionnaire de mots de passe). Sans elles, les pièces sont définitivement illisibles.
- Les sauvegardes de la base faites **avant** le 15/12/2026 à 00:47 contiennent encore les numéros en clair. Elles disparaissent d'elles-mêmes après 7 jours.

---

## 25. Elastic IP et monitoring

**Question de départ** : y avait-il un load balancer et un monitoring des pods ? **Non.**
- Pas de load balancer AWS : avec un seul serveur et un exemplaire par service, il coûterait ~16 à 20 $/mois sans rien apporter. Traefik (reverse proxy) et les Services Kubernetes suffisent.
- Le monitoring se limitait aux sondes Kubernetes et à `kubectl top`, sans historique ni alertes.

### 25.1 Elastic IP (15/12/2026)

| Élément | Détail |
|---|---|
| Terraform stage1 | `aws_eip.app_host` (**46.137.25.37**, `prevent_destroy`) + association au serveur. Plan : 2 ajouts, aucune autre modification. Plan suivant : aucun écart. |
| Pourquoi maintenant | Le script de mise à jour DuckDNS n'avait jamais été installé : à chaque redémarrage, le domaine pointait vers l'ancienne IP. |
| Coût | ~3,65 $/mois, **même serveur arrêté**. Total à l'arrêt : ~7,6 $/mois. |
| À faire une fois | Sur duckdns.org, régler `tadbir-bank` sur 46.137.25.37. Le script `setup-duckdns.sh` devient inutile. |

### 25.2 Monitoring

Détail complet : `docs/DOCUMENTATION-TECHNIQUE.md` §15.11.

| Composant | Version | Rôle |
|---|---|---|
| Prometheus | v3.17.0 | collecte toutes les 30 s ; 15 jours, 3 Go maximum ; 15 règles d'alerte |
| Alertmanager | v0.35.1 | envoi des alertes par email (`set-alert-email.sh`) |
| Grafana | 13.4.0, reconstruit (`neobank/grafana:13.4.0-1`) | 3 tableaux (vue d'ensemble NeoBank, JVM, serveur), accès par tunnel SSM uniquement |
| kube-state-metrics | v2.21.0 | état des objets Kubernetes |
| node-exporter | v1.13.1 | mémoire, CPU, disques du serveur |

Autres changements :
- dépôt ECR `neobank/grafana` (Terraform stage2) ;
- port 9090 des métriques du gateway exposé dans le cluster ;
- NetworkPolicy `allow-prometheus-scrape` ;
- `deploy.sh` déploie aussi le monitoring.

**Problèmes rencontrés :**
1. **Grafana officiel** : Trivy trouvait 9 HIGH dans ses paquets Alpine. L'image a été reconstruite avec `apk upgrade`.
2. **Alertmanager en échec au démarrage** (« permission denied ») : le Secret de configuration est lisible seulement par son groupe, et le pod n'avait pas de `fsGroup`. Corrigé.
3. **Panneau Traefik vide** : la métrique n'existe qu'après une première requête. Le panneau utilise maintenant le compteur des points d'entrée.
4. **Disques** : node-exporter listait aussi `/etc/hosts`, `/etc/hostname` et `/etc/resolv.conf` de son conteneur. Ils sont exclus.
5. **Taille du déploiement** : avec les tableaux de bord, l'archive envoyée par SSM passe de 12 à 60 Ko. SSM l'accepte (vérifié par un envoi de test). L'application du monitoring se fait côté serveur (`--server-side`), car le tableau Node Exporter Full dépasse la taille d'annotation d'un `apply` classique.

**Vérifications :**
- Prometheus :
  - **14 cibles sur 14 « up »** : 6 services, gateway, Traefik, cAdvisor, kube-state-metrics, node-exporter, Prometheus, Alertmanager ;
  - **15 règles, 0 en erreur**, 0 alerte active.
- Grafana :
  - 3 tableaux et 2 sources de données ;
  - toutes les requêtes du tableau NeoBank renvoient des données, sauf 4xx/5xx (aucune erreur depuis le redémarrage) ;
  - les 3 tableaux ont été affichés dans Chromium à travers le tunnel SSM, sans erreur de panneau (captures vérifiées) ;
  - un compte de vérification temporaire a été créé, puis supprimé ;
  - 401 sans mot de passe ou avec un mauvais mot de passe ;
  - port 30300 fermé depuis Internet.
- Pare-feu : un pod de `neobank` ne joint pas Prometheus, et le port 9090 du serveur est fermé depuis Internet.
- Alerte de test reçue par Alertmanager.
- L'application répond toujours : site 200, API sans jeton 401, connexion invalide 401.
- Mémoire du monitoring au repos : ~330 Mio.

---

## 26. Test IDOR

**Question** : un client peut-il accéder aux données d'un autre en changeant un identifiant dans l'URL (IDOR) ?

**Méthode** :
1. Relecture des 26 routes qui prennent un identifiant dans leur chemin.
2. Test en ligne, en HTTPS. Deux clients de test : A a un compte, un dépôt de 100, un virement vers B, un bénéficiaire et un coffre. B tente **27 accès ou actions** sur les données de A : comptes, soldes, historiques, grand livre, recherche par IBAN, tableau de bord, notifications, virements, SEPA avec le bénéficiaire de A, retrait, statut, routes internes, KYC, coffres, faux en-têtes `X-User-Id`/`X-User-Role`, réutilisation de la clé d'idempotence de A.
3. Toutes les données de test sont supprimées ensuite : base, fichiers KYC, ledger, clés d'idempotence.

**Résultat** : aucune donnée de A accessible à B. Un seul défaut, sans fuite :
- **Tableau de bord** (`GET /api/dashboard/{compte de A}`) : Core Banking refusait bien (404). Mais le gateway répondait **200 « dégradé »**, avec `balance` et `transactions` à `null` et les notifications **de B**.
- Un refus d'accès était ainsi présenté comme une panne.
- **Corrigé** (commit `66f2fee`) : le 404 ou 403 de Core Banking est repris tel quel, sans aucune partie.
- Ajout de 5 tests. Gateway : 153 tests OK. Trivy : 0 HIGH ou CRITICAL.

**Après correction** (version `66f2fee`) : **27 contrôles sur 27 réussis.** B reçoit `404 Compte introuvable`, et A voit toujours son tableau de bord complet.

---

## 27. Écran admin : statut réel des comptes

**Constat** : un compte « fermé » par l'admin restait utilisable par le client.

**Cause** : la clôture avait été **refusée** par Core Banking (409), parce que le solde n'était pas à 0. Le compte était donc resté **ACTIVE**. Le menu continuait pourtant d'afficher « CLOSED » (le choix de l'admin), avec un message générique de conflit.

**Correction** (commit `0c49314`, frontend seulement) :
- badge du statut réel ;
- CLOSED grisé si le solde n'est pas à 0 ;
- message explicite et retour au vrai statut en cas de refus ;
- dépôts et retraits masqués sur un compte non actif ;
- compte clôturé figé.

**Vérification** : 70 tests frontend OK (dont 5 nouveaux), ainsi que tsc, lint et build ; Trivy 0 HIGH ou CRITICAL. Version `0c49314` déployée : le code servi contient le nouvel écran, le site répond 200 et l'API sans jeton 401.

**Rappel** :
- BLOCKED gèle le compte : aucune entrée ni sortie d'argent, mais le client le voit encore. C'est réversible.
- CLOSED est définitif et exige un solde nul.
- Pour empêcher la connexion du client, il faut suspendre son compte utilisateur (Admin → Utilisateurs).

---

## 28. CI mobile avec GitHub Actions

**Choix** :
- **Jenkins reste la CI du backend.**
- L'application Android passe par **GitHub Actions** (`.github/workflows/mobile-ci.yml`). Les serveurs Jenkins (t4g.micro, 1 Go) ne peuvent pas compiler Android, alors que les machines GitHub ont le SDK Android et sont gratuites dans la limite des minutes incluses.
- Le workflow ne se lance que si `mobile/**` (ou le workflow lui-même) change.

**Étapes** (chaque étape bloque si elle échoue) :

| Job | Étape | Outil |
|---|---|---|
| Secrets et SAST | Recherche de secrets dans `mobile/` | Gitleaks v8.30.1 |
| | Analyse statique Kotlin et secrets | Semgrep 1.189.0 (`p/kotlin`, `p/secrets`) |
| Tests, lint et dépendances | Tests unitaires | Gradle `testDebugUnitTest` |
| | Android Lint, debug **et release** (configuration livrée) | `lintDebug lintRelease` |
| | Vulnérabilités HIGH/CRITICAL corrigeables des dépendances **embarquées dans l'APK** | `gradle.lockfile` de `releaseRuntimeClasspath` + Trivy 0.77.0 |

Les rapports de tests et de lint sont conservés 14 jours. **Aucun APK n'est produit :** l'APK release est compilé et signé dans Android Studio, la clé ne quitte jamais le poste et n'est jamais confiée à GitHub. L'admin publie l'APK depuis son panneau.

**Sécurité du workflow** :
- droits `contents: read`, sans aucun secret ;
- actions figées par empreinte SHA ;
- `persist-credentials: false` ;
- aucun `pull_request_target` ;
- images Docker en version fixe.

Dependabot (`.github/dependabot.yml`) propose chaque semaine les mises à jour des actions et des dépendances Gradle.

**Vérifié en local** (conteneur Android SDK 35, mêmes commandes) :
- 7 tests OK ;
- lint debug et release sans erreur (26 avertissements) ;
- Gitleaks : aucun secret ;
- Semgrep : 0 résultat ;
- Trivy : 0 HIGH/CRITICAL sur les 140 dépendances embarquées ;
- actionlint : 0 erreur.

Trivy sur **toutes** les configurations signale Netty (CVE-2026-75595, etc.). Netty n'est utilisé que par la plateforme de test interne d'Android (`_internal-unified-test-platform-*`) : il n'est pas dans l'APK, c'est pourquoi l'analyse se limite à `releaseRuntimeClasspath`.

`mobile/gradlew` est maintenant exécutable dans git (mode 755).

**Premier passage sur GitHub : échec, puis correction.**
- Erreur : « Plugin `com.google.dagger.hilt.android` 2.52 was not found ». Le même commit compile en local avec un cache Gradle vide, depuis Maven Central.
- Cause probable : Maven Central limite les machines partagées de GitHub (comme les refus 429 déjà rencontrés avec Jenkins).
- Correction (CI uniquement, le build local ne change pas) :
  - `.github/gradle/ci-mirror.init.gradle` fait d'abord passer Gradle par le **miroir officiel de Maven Central chez Google** (`maven-central.storage-download.googleapis.com`). Les dépôts du projet restent en secours.
  - Une étape « Téléchargement des dépendances » fait jusqu'à **3 essais** et, en cas d'échec final, affiche le détail (`--info`).
- Vérifié en local avec un cache vide : 289 téléchargements par le miroir, 0 par Maven Central ; tests et lint OK.

---

## 29. Mobile : écran protégé, verrouillage automatique, R8

Ces trois corrections font partie de l'APK **1.0.105**, pas encore publié.

| Correction | Détail |
|---|---|
| **`FLAG_SECURE` sur toute l'application** | posé dans `MainActivity` : connexion, accueil (solde, IBAN), détail du compte, virements, KYC. Pas de capture ni d'enregistrement d'écran, aperçu masqué dans les applications récentes. Avant, seuls 6 écrans étaient protégés, et `FlagSecureEffect` retirait le drapeau en quittant l'écran, ce qui laissait l'accueil exposé. |
| **Verrouillage automatique** (`core/security/AutoLock.kt`) | retour à l'écran de connexion après **2 min en arrière-plan** ou **5 min sans toucher l'écran**. Le jeton n'existant qu'en mémoire, le fermer suffit. |
| **R8 activé** (`isMinifyEnabled` et `isShrinkResources`) | code obscurci, avec les règles dans `mobile/proguard-rules.pro`. Garder `build/outputs/mapping/release/mapping.txt` de chaque version pour lire les traces d'erreur. |

**Vérifié** :
- 13 tests unitaires OK (6 nouveaux pour `AutoLock`) ; lint debug et release sans erreur ; `minifyReleaseWithR8` OK.
- Dans le dex obscurci, 266 classes de l'application sur 413 ont des noms illisibles. Les 42 sérialiseurs des DTO sont conservés, et les annotations Retrofit aussi (ex. `value="api/users/login"`).
- Pas d'émulateur disponible ici (pas de KVM) : **tester l'APK signé sur un téléphone avant de le publier** (connexion, comptes, virement, KYC, mise à jour, verrouillage).

La CI exécute maintenant `minifyReleaseWithR8` (sans produire d'APK) et conserve `mapping.txt` dans ses rapports.

---

## 30. Mobile : épinglage TLS, détection du root, biométrie réparée

Ces corrections font partie de l'APK **1.0.105**, pas encore publié.

**Défaut trouvé en chemin, le plus grave : la confirmation biométrique des virements ne s'affichait jamais.**
- L'écran convertissait l'activité en `FragmentActivity`, alors que `MainActivity` était une `ComponentActivity`. La conversion donnait `null`, et le code envoyait alors le virement **sans** biométrie.
- Correction :
  - `MainActivity` hérite de `FragmentActivity` ;
  - aucun virement n'est envoyé si la confirmation est impossible ;
  - les erreurs (pas de verrouillage d'écran, annulation) sont affichées.
- Android 9 et 10 refusent la combinaison « biométrie forte ou code du téléphone », qui aurait fait planter l'écran. Ces versions utilisent « toute biométrie ou code du téléphone ».

**Épinglage TLS** (`res/xml/network_security_config.xml`, release seulement) :
- Les pins portent sur les clés des racines Let's Encrypt **ISRG Root X1** (`C5+lpZ7t…r8M=`) et **X2** (`diGVwiVY…gzI=`), calculées à partir des certificats racine.
- On n'épingle pas le certificat du serveur : il est renouvelé avec une nouvelle clé tous les 60 à 90 jours et bloquerait l'application.
- **Expiration le 2027-12-27.** Passé cette date, Android revient à la vérification normale au lieu de bloquer l'application. Il faut repousser la date à chaque version.
- À surveiller : si Let's Encrypt fait passer les certificats sur de nouvelles racines, ou si le domaine change, mettre à jour ce fichier **avant** le changement.

**Détection du root** (`core/security/DeviceIntegrity.kt`) :
- Contrôles :
  - binaires `su` (17 chemins) ;
  - build `test-keys` ;
  - gestionnaires de root et frameworks d'injection (Magisk, KernelSU, APatch, SuperSU, LSPosed…), déclarés dans `<queries>` du manifeste ;
  - émulateur.
- Politique en **release** : avertissement au démarrage ; **virements et envoi de pièces KYC refusés** ; consultation possible.
- En **debug** : avertissement seulement (développement sur émulateur).
- Limite : contournable sur un appareil contrôlé par l'attaquant (Magisk DenyList, Frida). La vraie défense reste côté serveur.

**Vérifié** :
- 19 tests unitaires OK (6 nouveaux pour la détection, dont « pas de faux positif » sur Samsung et Xiaomi) ;
- lint debug et release OK ; `minifyReleaseWithR8` OK.
- Pas d'émulateur ici : tester sur téléphone (voir la liste ci-dessous).

**Test sur téléphone avant publication** :
- connexion en HTTPS : prouve que l'épinglage accepte le vrai certificat ;
- un virement : la fenêtre biométrique doit apparaître ;
- le KYC ;
- la mise à jour de l'application ;
- le verrouillage après 2 minutes en arrière-plan.
