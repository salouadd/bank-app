# Rapport de vulnérabilités : NeoBank

- **Date** : 14 décembre 2026
- **Branche** : `fix/admin-security-ci`
- **Pipeline** : Jenkins local, job `neobank`
- **Build avant correction** : n°3
- **Build après correction** : n°5 (SUCCESS)

Outils utilisés :

| Contrôle | Outil | Cible |
|---|---|---|
| Secrets | Gitleaks | historique Git complet |
| SAST | Semgrep 1.100.0 | code Java et TypeScript |
| SCA, dépendances | Trivy `rootfs` | JAR construits et `package-lock.json` |
| SCA, images | Trivy `image` | les 8 images Docker |
| DAST | OWASP ZAP baseline | pile de test démarrée par `docker compose` |

---

## 1. Synthèse

| Contrôle | Avant (build n°3) | Après (build n°5) |
|---|---|---|
| Trivy, dépendances | 9 HIGH, 6 MEDIUM, 3 LOW | **0** |
| Trivy, images | **5 CRITICAL**, 75 HIGH, 699 MEDIUM, 146 LOW, 18 UNKNOWN | **0 CRITICAL, 0 HIGH**, 379 MEDIUM, 66 LOW, 18 UNKNOWN |
| ZAP, frontend | 0 échec, 3 avertissements (1 moyen, 1 faible, 1 info) | 0 échec, 1 avertissement (moyen) |
| ZAP, gateway | 0 échec, 1 avertissement (info) | 0 échec, 0 avertissement |
| Semgrep (SAST) | 2 WARNING | 2 WARNING (acceptés, voir §4) |
| Gitleaks | 7 alertes, toutes des faux positifs | 7 (faux positifs, voir §5) |

**Comment lire les chiffres Trivy.** Ils comptent les occurrences : une même CVE est comptée une fois par paquet et par image où elle apparaît. Les 5 CRITICAL et 84 HIGH du build n°3 correspondent à **34 CVE distinctes**.

**Ce qui reste après correction.** Tous les MEDIUM, LOW et UNKNOWN viennent des 5 images Ubuntu (Eclipse Temurin). Ubuntu n'a encore publié aucun correctif pour ces CVE, donc aucune mise à jour n'est disponible. Les 3 images Alpine n'ont plus aucune vulnérabilité.

---

## 2. SCA : vulnérabilités par image (Trivy)

Format des colonnes : CRITICAL / HIGH / MEDIUM / LOW / UNKNOWN.

| Image | Base | Avant (n°3) | Après (n°5) |
|---|---|---|---|
| frontend | Alpine 3.24 (nginx 1.30.6) | **5** / 28 / 30 / 57 / 0 | 0 / 0 / 0 / 0 / 0 |
| identity-service | Alpine 3.24 | 0 / 15 / 18 / 11 / 0 | 0 / 0 / 0 / 0 / 0 |
| api-gateway | Alpine 3.24 | 0 / 12 / 16 / 10 / 0 | 0 / 0 / 0 / 0 / 0 |
| notification-service | Ubuntu 26.04 | 0 / 7 / 171 / 13 / 6 | 0 / 0 / 91 / 12 / 6 |
| financial-coach-service | Ubuntu 26.04 | 0 / 4 / 169 / 12 / 6 | 0 / 0 / 91 / 12 / 6 |
| payment-service | Ubuntu 26.04 | 0 / 3 / 93 / 13 / 6 | 0 / 0 / 91 / 12 / 6 |
| core-banking-service | Ubuntu 24.04 | 0 / 3 / 101 / 15 / 0 | 0 / 0 / 53 / 15 / 0 |
| release-service | Ubuntu 24.04 | 0 / 3 / 101 / 15 / 0 | 0 / 0 / 53 / 15 / 0 |
| Dépendances (JAR + npm) | — | 0 / 9 / 6 / 3 / 0 | 0 / 0 / 0 / 0 / 0 |

---

## 3. Détail des CVE CRITICAL et HIGH, et leur correction

### 3.1 CRITICAL (5 CVE, toutes dans l'image frontend)

| CVE | Paquet | Version vulnérable | Version corrigée | Description |
|---|---|---|---|---|
| CVE-2026-111497 | brotli-libs | 1.2.0-r1 | 1.2.1-r0 | Écriture hors limites dans le décodeur Brotli |
| CVE-2026-113425 | nginx | 1.30.6-r1 | 1.30.7-r0 | Use-after-free dans le proxy mail |
| CVE-2026-121810 | nginx | 1.30.6-r1 | 1.30.7-r0 | Use-after-free avec HTTP/3 |
| CVE-2026-123007 | nginx | 1.30.6-r1 | 1.30.7-r0 | Débordement de la fenêtre de contrôle de flux HTTP/2 |
| CVE-2026-123633 | nginx | 1.30.6-r1 | 1.30.7-r0 | Use-after-free avec HTTP/2 |

**Correction (fichier `frontend/Dockerfile`).** L'image officielle `nginxinc/nginx-unprivileged:1.30-alpine` est restée en nginx 1.30.6, même dans sa version la plus récente. Son nginx est figé (`nginx=1.30.6-r1` dans `/etc/apk/world`), donc `apk upgrade` ne le met pas à jour. L'image d'exécution est donc maintenant :

- `alpine:3.24`, avec `apk upgrade` puis `apk add nginx` depuis le dépôt Alpine, qui fournit **nginx 1.30.9** ;
- un processus qui tourne sans les droits root (`USER nginx`) ;
- la même configuration `nginx.conf` : pid et fichiers temporaires dans `/tmp`, port 8080.

### 3.2 HIGH : bibliothèques Java (dépendances de Kafka)

| CVE | Bibliothèque | Version vulnérable | Version corrigée | Description | Où |
|---|---|---|---|---|---|
| CVE-2026-106451 | at.yawk.lz4:lz4-java | 1.11.2 | **1.11.4** | Exécution de code via un fichier temporaire non sécurisé | identity, payment, notification |
| CVE-2026-108106 | org.xerial.snappy:snappy-java | 1.1.10.7 | **1.1.10.9** | Déni de service par allocation mémoire non bornée | identity, payment, notification |
| CVE-2026-93451 | org.xerial.snappy:snappy-java | 1.1.10.7 | **1.1.10.9** | Débordement de tampon avec des données compressées malformées | identity, payment, notification |

**Correction.** Ces bibliothèques arrivent par `kafka-clients`. La section `<dependencyManagement>` des fichiers `pom.xml` d'identity-service, payment-service et notification-service force maintenant les versions corrigées. Vérifications faites :
- `mvn dependency:tree` résout bien 1.11.4 et 1.1.10.9 ;
- tous les tests passent, y compris ceux qui utilisent Kafka.

Ces deux lignes pourront être retirées quand Spring Boot embarquera lui-même les versions corrigées.

### 3.3 HIGH : paquets système Alpine (frontend, api-gateway, identity-service)

| CVE | Paquet | Vulnérable → corrigé | Description | Images |
|---|---|---|---|---|
| CVE-2026-118899 | nginx | 1.30.6-r1 → 1.30.7-r0 | Déni de service via une connexion TLS forgée | frontend |
| CVE-2026-123634 | nginx | 1.30.6-r1 → 1.30.7-r0 | Use-after-free dans le résolveur DNS | frontend |
| CVE-2026-107494 | openssl, libssl3, libcrypto3 | 3.5.9 → 3.5.10-r0 | Déni de service par file de trames QUIC non bornée | frontend, api-gateway, identity |
| CVE-2026-124709 | openssl, libssl3, libcrypto3 | 3.5.9 → 3.5.9-r2 | Déni de service par fuite mémoire QUIC | frontend, api-gateway, identity |
| CVE-2026-140044 | busybox, busybox-binsh, ssl_client | 1.37.0-r31 → r32 | Fuite d'informations via httpd | frontend, api-gateway, identity |
| CVE-2026-119373 | sqlite-libs | 3.53.4 → 3.54.1 | Déni de service, débordement de tas dans FTS5 | api-gateway, identity |
| CVE-2026-119374 | sqlite-libs | 3.53.4 → 3.54.1 | Exécution de code via un index FTS5 corrompu | api-gateway, identity |
| CVE-2026-119379 | sqlite-libs | 3.53.4 → 3.54.1 | Exécution de code via des changesets forgés | api-gateway, identity |
| CVE-2026-92392 | curl, libcurl | 8.22.0 → 8.23.0 | Use-after-free lors d'un envoi HTTP/2 | frontend |
| CVE-2026-107891 | musl, musl-utils | 1.2.6-r2 → r3 | Exécution de code, débordement d'entier dans `regcomp` | frontend |
| CVE-2026-85091 | zlib | 1.3.2-r0 → r1 | Exécution de code, débordement de tas dans `gz_vacate()` | frontend |
| CVE-2026-113351, CVE-2026-115506, CVE-2026-117610, CVE-2026-118370 | libexpat | 2.9.0 → 2.10.0 | Dénis de service lors de l'analyse XML | frontend |
| CVE-2026-11979, CVE-2026-86138, CVE-2026-86139, CVE-2026-86140, CVE-2026-86142, CVE-2026-86143, CVE-2026-86144 | libxml2 | 2.13.9-r2 → r5 | Débordements de tampon, exécution de code, SSRF | frontend |
| CVE-2026-125350, CVE-2026-87636, CVE-2026-9947 | libxslt | 1.1.43-r3 → r4 | Use-after-free et confusion de type lors du traitement XML | frontend |

**Correction.**
- `RUN apk upgrade --no-cache` est ajouté dans les Dockerfiles d'api-gateway, d'identity-service et du frontend.
- Le pipeline construit les images avec `docker compose build --pull` (`Jenkinsfile`), donc toujours à partir des images de base les plus récentes.

### 3.4 HIGH : paquets système Ubuntu (glibc)

| CVE | Paquets | Vulnérable → corrigé | Description | Images |
|---|---|---|---|---|
| CVE-2026-136270 | libc6, libc-bin, locales | 2.39-0ubuntu8.12 → 8.13 | Élévation de privilèges via `OUTPUT_CHARSET` dans les programmes AT_SECURE | core-banking, release (Ubuntu 24.04) |
| CVE-2026-136270 | libc6, libc-bin, locales, libc-gconv-modules-extra | 2.43-2ubuntu2.7 → 2.8 | Même CVE | financial-coach, notification (Ubuntu 26.04) |

**Correction.** `apt-get upgrade -y` est ajouté avant l'installation des paquets dans les Dockerfiles de core-banking, release, financial-coach et notification. Le Dockerfile de payment-service le faisait déjà.

---

## 4. SAST (Semgrep)

| Sévérité | Règle | Fichier | Analyse | Décision |
|---|---|---|---|---|
| WARNING | use-of-weak-rsa-key | `identity-service/.../security/JwtKeyProvider.java:107` | Clé RSA de 2048 bits **éphémère**, générée seulement en mode développement (`allow-ephemeral-keys`). 2048 bits reste admis par le NIST jusqu'en 2030. | Acceptée |
| WARNING | use-of-weak-rsa-key | `api-gateway/tools/MockServices.java:47` | Outil de test, jamais déployé | Faux positif |

**Recommandation.** Passer `infra/generate-keys.sh` à 3072 bits pour les clés JWT de production.

**Limite de l'analyse.** Semgrep 1.100 n'a pas pu analyser entièrement 7 fichiers (« PartialParsing ») :
- les `CommonErrorHandler.java` de 6 services, à cause d'une syntaxe Java 21 récente ;
- `HeroCarousel.tsx`, à cause du mot-clé TypeScript `satisfies`.

Mettre à jour l'image Semgrep résoudra ce problème.

---

## 5. Secrets (Gitleaks) : 7 alertes, toutes des faux positifs

| Règle | Fichier | Nature |
|---|---|---|
| generic-api-key | `identity-service/.../AdminBootstrapRunnerTest.java:35` | Mot de passe de test |
| generic-api-key | `identity-service/.../LocalDocumentStorageTest.java:51` | Constante de test |
| generic-api-key | `identity-service/.../KycServiceTest.java:195` | Constante de test |
| private-key | `identity-service/.../JwtKeyProviderTest.java:162` | Chaîne `BEGIN PRIVATE KEY` utilisée dans un test (pas une vraie clé) |
| generic-api-key | `release-service/.../apk/TestApks.java:41` | Données de test |
| generic-api-key | `api-gateway/tools/E2E.java:60` | En-tête `Idempotency-Key` d'un outil de test |
| curl-auth-user | `core-banking-service/README.md:98` | Exemple de documentation `admin:s3cr3t` |

**Recommandation.**
- Remplacer `s3cr3t` par un exemple neutre dans le README.
- Ajouter un `.gitleaks.toml` qui ignore les dossiers de test.

**Hors dépôt.** Deux tokens GitHub et la clé API Groq sont apparus dans la conversation. Il faut **les révoquer et les régénérer**.

---

## 6. DAST (OWASP ZAP baseline)

| Alerte | Risque | Avant (n°3) | Correction | Après (n°5) |
|---|---|---|---|---|
| CSP : `style-src 'unsafe-inline'` [10055] | Moyen | frontend | Non corrigée : il faut d'abord tester l'interface dans un navigateur pour vérifier qu'aucun style n'est bloqué | **Reste** |
| En-têtes Cross-Origin-Embedder / Opener / Resource-Policy manquants [90004] | Faible | frontend (signalé au build n°4) | `frontend/nginx.conf` : `Cross-Origin-Opener-Policy: same-origin`, `Cross-Origin-Resource-Policy: same-origin`, `Cross-Origin-Embedder-Policy: require-corp` | Corrigé |
| Private IP Disclosure [2] | Faible | frontend | `MobileAppPage.tsx` : le texte d'exemple `192.168.1.20` devient `192.168.x.x` | Corrigé |
| Modern Web Application [10109] | Info | frontend | Vrai `public/robots.txt` (au lieu du repli sur `index.html`), et règle ignorée dans `ci/zap-rules.tsv` | Ignoré (avec raison) |
| Storable / Non-Storable Content [10049] | Info | frontend et gateway | Comportement voulu : `/assets/` en cache 1 an (`immutable`), `index.html` en `no-cache`, API en `no-store`. Règle ignorée dans `ci/zap-rules.tsv` | Ignoré (avec raison) |

**Résultat après correction :**
- frontend : 0 échec, 1 avertissement, 65 contrôles réussis ;
- gateway : 0 échec, 0 avertissement, 67 contrôles réussis.

---

## 7. Corrections apportées au pipeline lui-même

| Problème | Correction |
|---|---|
| Le test `RateLimitIntegrationTests.healthNEstJamaisLimite` échouait (401 au lieu de 200) : il appelait `/actuator/health`, réservé aux ADMIN | Le test appelle `/healthz`. Cette sonde est exemptée de la limite de débit dans `RateLimitFilter` et `UserRateLimitFilter`. |
| Un test en échec empêchait les scans de s'exécuter | `catchError` sur les étapes de tests : le build est marqué en échec, mais les rapports sont quand même produits |
| Trivy `fs` s'arrêtait en FATAL : Maven Central répondait « 429 Too Many Requests » | Trivy `rootfs --offline-scan` sur les JAR construits, qui contiennent les dépendances réellement embarquées, transitives comprises |

---

## 8. Commits

| Commit | Contenu |
|---|---|
| `e7ce210` | Sonde `/healthz` jamais limitée ; scans exécutés même si un test échoue |
| `77e799c` | SCA Trivy sur les JAR, sans appel à Maven Central |
| `c29a364` | Correction des CVE : nginx Alpine 1.30.9, `apk`/`apt-get upgrade`, lz4-java 1.11.4, snappy-java 1.1.10.9, `build --pull` |
| `755ab03` | Avertissements ZAP : en-têtes COOP/CORP/COEP, IP d'exemple, `robots.txt`, `ci/zap-rules.tsv` |

---

## 9. Reste à faire

1. **CSP** : retirer `'unsafe-inline'` de `style-src` après un test de l'interface dans un navigateur.
2. **Images Ubuntu** : 379 MEDIUM sans correctif disponible. Passer core-banking, payment, notification, financial-coach et release sur `eclipse-temurin:21-jre-alpine` comme identity et gateway, qui n'ont plus aucune vulnérabilité.
3. **Semgrep** : mettre l'image à jour pour analyser toute la syntaxe Java 21 et TypeScript.
4. **Gitleaks** : ajouter `.gitleaks.toml` et remplacer l'exemple `s3cr3t` dans le README.
5. **Clés JWT** : passer à 3072 bits dans `infra/generate-keys.sh`.
6. **Secrets exposés** : révoquer les tokens GitHub et régénérer la clé Groq.
