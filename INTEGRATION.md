# INTEGRATION — Analyse de structure et incohérences du projet `devsecops`

> Date de l'analyse : 2026-12-02
> Périmètre : les 6 dossiers à la racine (`api-gateway-main`, `core_banking-main`, `financial-coach-service`, `identity-service`, `notification-service-perso-main`, `payments-main`) et `.idea/`.
> Méthode : lecture des `pom.xml`, `application*.y(a)ml`, Dockerfiles, fichiers Compose/Swarm, contrôleurs, configurations de sécurité, clients HTTP, listeners Kafka et documentation. Rien n'a été compilé ni exécuté.

Légende de gravité :
- 🔴 **Bloquant** : l'intégration ne peut pas fonctionner (requêtes rejetées, 404, service injoignable).
- 🟠 **Majeur** : fonctionne mal, faille de sécurité ou incohérence de données.
- 🟡 **Mineur** : hétérogénéité, dette technique, hygiène du dépôt.

---

## 1. Vue d'ensemble de la structure

```
devsecops/
├── .idea/                          projet IntelliJ racine (aucun module Maven déclaré)
├── api-gateway-main/               Spring Cloud Gateway (WebFlux), Boot 4.1.2, Java 21  — com.neobank.gateway
├── core_banking-main/              Spring MVC + JPA, Boot 3.5.16, Java 17                — com.banking.corebanking
├── financial-coach-service/        Spring MVC + JPA + Spring AI, Boot 3.5.16, Java 21    — com.neobank.coachservice
├── identity-service/               Spring MVC + JPA + JJWT, Boot 3.5.15, Java 21         — com.neobank.identityservice
├── notification-service-perso-main Spring MVC + JPA + Kafka, Boot 3.4.2, Java 21         — com.example.notificationservice
└── payments-main/                  Spring MVC + JPA, Boot 4.0.9, Java 21                 — com.digitalbank.payments
```

Il n'y a **aucun fichier d'orchestration commun** (pas de `pom.xml` parent, pas de `docker-compose.yml` racine, pas de pipeline commun). Chaque service est un dépôt indépendant copié côte à côte, avec ses propres conventions.

### Tableau des ports : ce que chaque service écoute vs ce que le gateway attend

| Service | Port réel (code) | Port publié (Compose du service) | Attendu par le gateway (`application.yml`) | Attendu par le gateway (`docker-compose.yml`) | Attendu par le gateway (`docker-stack.yml`) |
|---|---|---|---|---|---|
| api-gateway | 8080 | 8080 | — | — | — |
| identity-service | 8081 | 127.0.0.1:8081 | localhost:8081 ✅ | identity-service:8081 ✅ | identity-service:8081 ✅ |
| **core-banking** | **8080** (`PORT` par défaut) | *aucun Compose* | localhost:**8082** ❌ | host.docker.internal:**8082** ❌ | core-banking-service:**8082** ❌ |
| financial-coach | 8082 | 8082 | financial-coach-service:8082 ⚠️ | host.docker.internal:8082 ✅ | financial-coach-service:8082 ✅ |
| **payments** | **8080** (pas de `server.port`) | **8085**:8080 | localhost:**8083** ❌ | host.docker.internal:**8083** ❌ | payment-service:**8083** ❌ |
| notification | 8084 | 8084 | localhost:8084 ✅ | host.docker.internal:8084 ✅ | notification-service:8084 ✅ |
| kafka-ui (notification) | 8080 | **8085** | — | — | — |

---

## 2. 🔴 Incohérences bloquantes

### 2.1 Conflits de ports
1. **Core Banking écoute sur 8080, comme le gateway** (`core_banking-main/src/main/resources/application.yml` : `port: ${PORT:8080}`). Lancés tous les deux sur l'hôte, le second ne démarre pas.
2. **Le gateway attend Core Banking ET Financial Coach sur le même port 8082** (`api-gateway-main/docker-compose.yml` : `CORE_BANKING_SERVICE_URL` et `FINANCIAL_COACH_SERVICE_URL` = `http://host.docker.internal:8082`). Les deux routes tapent donc le même processus : les appels `/api/accounts/**` arrivent dans Financial Coach.
3. **Payments** écoute sur 8080 dans le conteneur et est publié sur 8085, alors que le gateway l'attend sur **8083** partout. (Le `payments-main/README.md` le signale lui-même, mais rien n'a été corrigé.)
4. **Port hôte 8085 utilisé deux fois** : `payments` (`8085:8080`) et `kafka-ui` du Compose notification (`8085:8080`).
5. **Port hôte 5432 utilisé deux fois** : PostgreSQL d'identity (`127.0.0.1:5432:5432`) et PostgreSQL de notification (`5432:5432`). Les deux Compose ne peuvent pas tourner en même temps.

### 2.2 Routage gateway ↔ chemins réels des services

`RoutesConfig.java` applique `stripPrefix(1)` (retrait de `/api`) sur les routes `identity`, `banking`, `payment`, `notification`.

| Route gateway | Chemin envoyé au service | Chemin réellement exposé | Résultat |
|---|---|---|---|
| `/api/users/**` | `/users/**` | `/users/**` | ✅ |
| `/api/kyc/**` | `/kyc/**` | `/kyc/**` | ✅ |
| `/api/auth/login`, `/api/auth/refresh` | `/auth/login`, `/auth/refresh` | **n'existent pas** (login = `/users/login`, aucun refresh) | ❌ 404 |
| `/api/accounts/**` | `/accounts/**` | **`/api/v1/accounts/**`** | ❌ 404 |
| *(aucune route)* | — | `/api/v1/transactions`, `/api/v2/transfers`, `/api/v2/transactions`, `/api/v2/ledger/**`, `/api/v2/accounts/**` | ❌ inaccessibles |
| `/api/v1/coach/**` (sans strip) | `/api/v1/coach/**` | `/api/v1/coach/**` | ✅ |
| `/api/payments/**` | `/payments/**` | `/payments/**` | ✅ |
| `/api/notifications/**` | `/notifications/**` | `/notifications/{userId}` | ✅ |

Autres chemins fantômes dans le gateway :
- `ADMIN_PATHS=/api/accounts/*/unblock` : aucun endpoint `unblock` dans Core Banking (le changement de statut est `PATCH /api/v1/accounts/{id}/status`).
- `INTERNAL_PATHS = /api/accounts/*/debit/**, /api/accounts/*/credit/**` : n'existent pas (Core Banking a `/deposit` et `/withdraw`, qui eux **ne sont pas bloqués**).
- `DashboardController` appelle `{banking}/accounts/{id}/balance` et `{banking}/accounts/{id}/transactions?limit=5` → devrait être `/api/v1/accounts/{id}/...` (et `limit` n'est pas un paramètre supporté ; la V2 utilise `page`/`size`).

### 2.3 Authentification incompatible avec Core Banking
- Le gateway transmet un **JWT Bearer** + `X-User-Id` / `X-User-Role`.
- Core Banking (`config/SecurityConfig.java`) n'accepte que **HTTP Basic** avec deux utilisateurs en mémoire `ADMIN` / `OPERATOR`. Il ne connaît ni JWT, ni JWKS, ni le rôle `USER`.
- Conséquence : **toutes** les requêtes `/api/accounts/**` et les parties `balance`/`transactions` du dashboard reçoivent 401.
- Core Banking n'a en plus **aucun contrôle de propriété** (n'importe quel opérateur lit n'importe quel compte ; `GET /api/v1/accounts` liste tout). Le README le dit : « API destinée aux opérateurs internes ». Il n'est donc pas conçu pour être exposé aux clients finaux via le gateway.
- `BANKING_ADMIN_PASSWORD` et `BANKING_OPERATOR_PASSWORD` n'ont pas de valeur par défaut : le service ne démarre pas sans eux, et aucun Compose ne les fournit (Core Banking n'a pas de Compose).

### 2.4 Financial Coach rejette les tokens d'Identity (configuration locale)
- Identity émet `iss = identity-service` (défaut de `application.yml` et des Compose).
- `financial-coach-service/.env` fixe `JWT_ISSUER=https://identity.example.test`.
- Financial Coach valide l'issuer strictement → **tous les tokens sont rejetés (401)** en local avec ce `.env`.
- De plus `security.jwt.issuer` / `audience` n'ont **aucune valeur par défaut** dans `application.yml` : lancement hors Docker sans variables = échec au démarrage.

### 2.5 Financial Coach dépend d'un « Transaction Service » qui n'existe pas
- `TransactionServiceClient` appelle `GET {base-url}/api/v1/internal/users/{userId}/inflows?since=...`.
- Défaut : `https://transaction-service.internal:8443` ; `.env` : `http://host.docker.internal:8083` (= port attendu pour Payments).
- **Aucun service du projet n'expose cet endpoint** (ni Core Banking, ni Payments). La détection de salaire (`/api/v1/coach/salary/detect`) ne peut pas fonctionner.
- Le client lit les transactions par `userId` alors que Core Banking indexe les comptes par `customerId` et les transactions par compte : il n'existe pas de lien entre les deux.

### 2.6 Notification ne reçoit aucun événement
- Notification écoute 8 topics Kafka : `user.registered`, `payment.completed`, `payment.failed`, `card.blocked`, `fraud.detected`, `loan.approved`, `loan.rejected`, `notification.requested`.
- **Aucun service ne produit sur Kafka** : ni Identity (inscription), ni Payments, ni Core Banking n'ont de dépendance `spring-kafka` ni de `KafkaTemplate`.
- Les topics `card.*`, `fraud.*`, `loan.*` correspondent à des services (cartes, fraude, crédit) **absents du projet**.
- Kafka n'est démarré que dans le Compose de notification (réseau `default` privé) : même si un producteur existait, il ne serait pas sur le même réseau.

### 2.7 Réseaux Docker non partagés
| Compose / Stack | Réseau |
|---|---|
| api-gateway `docker-compose.yml` | crée `banking-network-local` |
| notification `docker-compose.yml` | rejoint `banking-network-local` (external) ✅ |
| payments `docker-compose.yml` | rejoint `banking-network-local` (external, déclaré sous la clé `gateway-net`) ✅ mais le service s'appelle `payments`, pas `payment-service` |
| identity `docker-compose.yml` | réseau par défaut privé ❌ (le gateway démarre en plus **sa propre copie** d'identity) |
| financial-coach `docker-compose.yml` | réseau par défaut privé ❌ (le gateway passe par `host.docker.internal`) |
| core-banking | **aucun Compose** ❌ |
| api-gateway `docker-stack.yml` (Swarm) | réseau externe `gateway` |
| identity / coach `docker-stack.yml` | `${GATEWAY_OVERLAY_NETWORK}` + `platform-backend` (étape 9 : overlay commun `neobank-backend`) |

Les noms DNS attendus en Swarm (`core-banking-service`, `payment-service`) ne correspondent à aucun service déclaré.

---

## 3. 🟠 Incohérences majeures

### 3.1 Identité de l'utilisateur : `sub` vs `userId`
- Identity émet `sub = email` et un claim séparé `userId = UUID`.
- `UserHeadersFilter` (routes gateway) pose `X-User-Id = claim userId` (UUID) ✅.
- `DashboardController` pose `X-User-Id = jwt.getSubject()` (= **email**) et appelle `/notifications/{email}` ❌. Le contrôle de propriété de Notification compare donc un email à des `user_id`… et Payments, qui attend un `UUID` dans `X-User-Id`, renverrait 400 s'il était appelé ainsi.
- Financial Coach (`JwtPrincipalUtils`) lit `userId` puis se rabat sur `sub` (email) → `UUID.fromString(email)` échoue si `userId` manque.

### 3.2 Rôles
| Composant | Valeurs utilisées |
|---|---|
| Identity (enum `Role`) | `ROLE_USER`, `ROLE_ADMIN` |
| Gateway | accepte `USER`, `ADMIN`, `ROLE_USER`, `ROLE_ADMIN` ; pose `X-User-Role = ROLE_xxx` |
| Dashboard (gateway) | pose `X-User-Role` = valeur **brute** du claim (non normalisée, contrairement à `UserHeadersFilter`) |
| Notification | compare à `"ROLE_ADMIN"` |
| Core Banking | `ADMIN`, `OPERATOR` (HTTP Basic, aucun `USER`) |
| Payments | n'utilise pas de rôle |

### 3.3 Audience JWT unique et mal nommée
Identity émet **une seule audience** `financial-coach-service`, et le gateway exige cette même audience (`JWT_AUDIENCE=financial-coach-service`). Tous les services se basent donc sur une audience qui porte le nom d'un seul d'entre eux. Soit l'audience doit devenir générique (ex. `neobank-api`), soit Identity doit émettre une liste d'audiences.

### 3.4 Deux sources de vérité pour les comptes et les soldes
- **Core Banking** : table `accounts` (numéro de compte, `customer_id`, statut, devise enum), ledger en partie double, virements `/api/v2/transfers` avec idempotence.
- **Payments** : **sa propre** table `accounts` (`iban`, `customer_id`, `balance`), et effectue les débits/crédits **localement** (`TransferService.transfer` → `from.debit()` / `to.credit()`), sans jamais appeler Core Banking.
- Résultat : un virement Payments ne modifie pas le solde affiché par Core Banking (et donc par le dashboard). Les comptes sont identifiés par IBAN d'un côté, par `accountNumber`/UUID de l'autre.
- Le commentaire de sécurité du gateway parle d'opérations internes `debit`/`credit` de Core Banking « réservées à Payment » : ce flux Payments → Core Banking n'est pas implémenté.

### 3.5 Services qui font confiance aux en-têtes sans se protéger
- **Payments** n'a pas Spring Security : il fait confiance à `X-User-Id` et publie son port (`8085`). N'importe qui sur le réseau/l'hôte peut se faire passer pour n'importe quel client en appelant directement le port.
- **Notification** idem : pas de Spring Security, `X-User-Id`/`X-User-Role` facultatifs et de confiance, port `8084` publié sur l'hôte. Un `X-User-Role: ROLE_ADMIN` envoyé directement donne accès à toutes les notifications.
- **Core Banking** : `/deposit` et `/withdraw` sont ouverts à tout `OPERATOR` et ne sont pas bloqués par le gateway.

### 3.6 Codes et formats d'erreur hétérogènes
| Service | Format d'erreur | Fonds insuffisants |
|---|---|---|
| Gateway | `{code, message, traceId}` | — |
| Core Banking | `{timestamp, status, error, message, path}` | **409** |
| Identity | `{status, error, message, path, timestamp, validationErrors}` | — |
| Payments | format Spring par défaut (`ResponseStatusException`) | **422** |
| Notification | format Spring par défaut | — |

Le commentaire de `RoutesConfig` cite « 409 INSUFFICIENT_FUNDS » comme exemple, ce qui ne correspond qu'à Core Banking.

### 3.7 Traçabilité
- Gateway : `X-Trace-Id`.
- Identity : `X-Correlation-ID`.
- Autres services : rien.
Les logs ne peuvent pas être corrélés d'un service à l'autre.

### 3.8 Secrets et données personnelles dans l'arborescence
- `financial-coach-service/.env` contient une **clé `GROQ_API_KEY` réelle** (préfixe `gsk_`). Elle est ignorée par `.gitignore`, mais le fichier est présent dans le dossier de travail et peut être copié/partagé. **À révoquer et régénérer si ce dossier a circulé.**
- `identity-service/uploads/kyc/` contient **deux pièces KYC** (un vrai PDF et un fichier texte UTF-16 nommé `.pdf`). Ce sont potentiellement des données personnelles ; `uploads/` n'apparaît pas dans le `.gitignore` d'identity.
- Mots de passe par défaut en clair : notification (`notif_pass` dans le YAML et le Compose), financial-coach (`password`), identity profil test (`password`), README Core Banking (`s3cr3t`, `op3r4t0r`, et leur encodage Base64).

### 3.9 Compose du gateway non portable
- `IDENTITY_BUILD_CONTEXT` vaut par défaut `C:/Users/lenovo/Desktop/bank` : chemin d'une autre machine.
- Le service `identity-service` de ce Compose n'a ni base de données ni variables (`SPRING_DATASOURCE_*`) : il démarre avec le profil `local` qui pointe sur `localhost:5432` dans le conteneur → échec.
- Il duplique le service identity déjà défini dans `identity-service/docker-compose.yml` (même nom de conteneur possible).

### 3.10 Profils Spring incohérents
- Payments : le Compose active `SPRING_PROFILES_ACTIVE=dev`, mais seul `application-prod.yml` existe.
- Financial Coach : le Compose active `local`, mais il n'existe pas de `application-local.yml` (seulement `prod`).
- Identity : profils `local`, `test`, `prod` ; profil par défaut `local`.
- Core Banking, Notification : aucun profil.

---

## 4. 🟡 Incohérences mineures / hétérogénéité

### 4.1 Versions et socle technique
| Service | Spring Boot | Java | groupId |
|---|---|---|---|
| api-gateway | **4.1.2** | 21 | `com.neobank` |
| payments | **4.0.9** | 21 | `com.digitalbank` |
| financial-coach | 3.5.16 | 21 | `com.neobank` |
| core-banking | 3.5.16 | **17** | `com.banking` |
| identity | 3.5.15 | 21 | `com.neobank` |
| notification | **3.4.2** | 21 | `com.example` |

Trois générations de Spring Boot (3.4, 3.5, 4.x), deux versions de Java, quatre `groupId` différents. Les images de base varient aussi (`alpine`, `noble`, Debian par défaut, Maven 3.9 / 3.9.9 / 3.10.0).

### 4.2 Conventions de nommage
- Dossiers : suffixe `-main` (export ZIP GitHub) sur 4 dossiers sur 6, `core_banking` avec underscore, `notification-service-perso-main` (« perso »).
- Préfixes d'API : `/api/v1/...` (Core Banking, Coach), `/api/v2/...` (Core Banking), `/users`, `/kyc` (Identity, sans `/api`), `/payments` (sans `/api` ni version), `/notifications`.
- Variables d'environnement de base de données : `DB_URL`/`DB_USERNAME` (Core Banking), `DB_URL`/`DB_USER` (Payments, Notification), `SPRING_DATASOURCE_*` (Identity, Coach).
- Bases : `core_banking`, `payments`, `notification_db`, `identity_db`, `coach_db`.
- Extensions de config : `.yml` (gateway, core banking, payments) vs `.yaml` (identity, coach, notification).

### 4.3 Code
- `financial-coach-service/.../service/TransactionServiceClient.java` déclare `package com.neobank.coachservice.client;` alors qu'il est dans le dossier `service/` (le package ne correspond pas au dossier).
- `SecurityConfig.java` est à la racine du package dans Identity et Coach, alors que les autres services le mettent dans `config/` ou `security/`.
- Core Banking garde en parallèle `TransactionController` (v1) et `TransactionControllerV2`, `TransactionService` et `TransactionServiceV2`, plus `GET /api/v1/accounts/{id}/transactions` et `GET /api/v2/accounts/{id}/transactions` : doublons d'API.
- Le commentaire de `DashboardController` dit que `UserHeadersFilter` est un « filtre de ROUTE », alors que c'est un `GlobalFilter` (la conclusion, qu'il ne s'applique pas au contrôleur, reste juste).
- Notification : `show-sql: true` en configuration principale (logs verbeux, données possiblement sensibles).
- Notification : `created_at TIMESTAMP` (sans fuseau) alors que Payments utilise `TIMESTAMPTZ`.

### 4.4 Observabilité
- Prometheus exposé : gateway (port interne 9090) et coach (`/actuator/prometheus`). Les autres services n'ont pas `micrometer-registry-prometheus`.
- Core Banking n'a **pas d'actuator** : pas de `/actuator/health` pour les sondes.
- Healthchecks Docker présents seulement dans le gateway et notification.

### 4.5 CI/CD hétérogène
| Service | Jenkins | GitHub Actions | Autre |
|---|---|---|---|
| api-gateway | `Jenkinsfile` | — | `ci/`, gitleaks |
| identity | `Jenkinsfile` + `Jenkinsfile-deploy` | `devsecops-pipeline.yml` | — |
| notification | `Jenkinsfile` | `devsecops.yml` | pre-commit |
| payments | `Jenkinsfile` | — | — |
| financial-coach | — | `ci-security.yml`, dependabot | — |
| core-banking | **aucun** | **aucun** | — |

### 4.6 Tests (fichiers sous `src/test`)
api-gateway 25, financial-coach 15, identity 9, core-banking 7, notification 2, payments 2. Aucun test d'intégration inter-services.

### 4.7 Hygiène du dépôt
- `identity-service/-Method` : fichier vide créé par erreur (argument PowerShell mal passé).
- Dossiers `target/` présents (identity, coach) : artefacts de build.
- `.idea/` à la racine **et** dans identity, coach, payments ; `identity-service/identity-service.iml`. Le `.idea/modules.xml` racine ne déclare aucun module Maven : IntelliJ ne voit pas les 6 projets.
- Deux sous-dossiers seulement sont des dépôts Git (`identity-service/.git`, `financial-coach-service/.git`) ; la racine n'en est pas un.
- Financial Coach : 8 README numérotés (`README2/3/4/5/7/8/19/20.md`), pas de `README.md`, plus un `HELP.md` Spring Initializr et un PDF. Identity : `HELP.md` Initializr.
- `api-gateway-main` : `mvnw.cmd` présent mais pas `mvnw` (inutilisable sous Linux/CI) ; Core Banking : ni `mvnw` ni `.mvn/`.
- `api-gateway-main/README-GATEWAY-INTEGRATION-PROMPT.md` est un modèle de prompt, pas une documentation du gateway, et le gateway n'a pas de `README.md`.

---

## 5. Plan de correction recommandé (ordre conseillé)

1. **Figer un contrat commun** (un fichier à la racine) : ports internes, noms DNS, préfixes d'URL, claims JWT (`userId` = UUID, `role` = `ROLE_USER|ROLE_ADMIN`, audience commune), en-têtes (`X-User-Id`, `X-User-Role`, `X-Trace-Id`), format d'erreur `{code, message, traceId}`.
2. **Ports** : Core Banking → `8082` ou autre port libre et cohérent ; Financial Coach → port distinct (ex. `8086`) ; Payments → `server.port: 8083` ; supprimer les doublons `8085` et `5432` côté hôte.
3. **Gateway** :
   - route `banking` : `rewritePath("/api/accounts/(?<s>.*)", "/api/v1/accounts/${s}")` (ou ne pas retirer `/api`), et ajouter les routes v2 utiles ;
   - remplacer `/api/auth/login` par `/api/users/login`, supprimer `/api/auth/refresh` tant qu'il n'existe pas ;
   - corriger `ADMIN_PATHS` et `INTERNAL_PATHS` (bloquer `/deposit`, `/withdraw`) ;
   - `DashboardController` : utiliser le claim `userId` et le rôle normalisé, corriger les chemins Core Banking.
4. **Core Banking** : ajouter `spring-boot-starter-oauth2-resource-server` (JWKS d'Identity) et un contrôle de propriété par `customerId` = `userId`, ou décider explicitement qu'il n'est **pas** exposé aux clients et passer uniquement par Payments.
5. **Payments ↔ Core Banking** : décider qui détient les soldes. Recommandé : Core Banking reste la source de vérité, Payments appelle `POST /api/v2/transfers` (avec `Idempotency-Key`) au lieu de gérer ses propres soldes.
6. **Financial Coach** : pointer `SERVICES_TRANSACTION_SERVICE_BASE_URL` vers Core Banking et y créer l'endpoint d'entrées par utilisateur (ou adapter le client à `/api/v2/transactions`) ; aligner `JWT_ISSUER=identity-service` dans `.env` ; ajouter des valeurs par défaut locales.
7. **Kafka** : sortir Kafka du Compose notification vers un Compose commun ; ajouter des producteurs (`user.registered` dans Identity, `payment.completed/failed` dans Payments) avec le même schéma JSON que les records `event/*` ; retirer ou documenter les topics sans producteur.
8. **Un `docker-compose.yml` racine** sur un seul réseau, sans publier d'autre port que celui du gateway ; ajouter Spring Security (ou un filtre réseau) à Payments et Notification pour ne pas faire confiance aux en-têtes venant d'ailleurs que du gateway.
9. **Secrets** : révoquer la clé Groq, retirer `identity-service/uploads/kyc/*` et ajouter `uploads/` au `.gitignore`, supprimer les mots de passe par défaut.
10. **Harmonisation** (au fil de l'eau) : une seule version de Spring Boot et de Java, un `groupId` commun, `mvnw` partout, une CI par service sur le même modèle, nettoyage de `-Method`, `target/`, `.idea/` imbriqués et des README numérotés.
