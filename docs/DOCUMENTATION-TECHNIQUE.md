# NeoBank (Tadbir Bank) : documentation technique complète

> **Ce que couvre ce document** : tout le système, du code de chaque microservice jusqu'au serveur AWS qui le fait tourner. On y explique ce que fait chaque service, comment il est construit, comment les services se parlent, comment la passerelle (API Gateway), le site web et l'application mobile s'y branchent, puis comment le tout est testé, sécurisé et déployé.
>
> **Documents liés** :
> - [`CONTRAT.md`](../CONTRAT.md) : la référence pour les ports, routes, claims JWT, en-têtes, topics Kafka et format d'erreur.
> - [`docs/JOURNAL-DEPLOIEMENT.md`](JOURNAL-DEPLOIEMENT.md) : l'historique daté de chaque opération, avec les problèmes rencontrés.
> - [`docs/securite/RAPPORT-VULNERABILITES.md`](securite/RAPPORT-VULNERABILITES.md) : le détail des failles corrigées.
>
> État décrit : décembre 2026, version déployée `10452fe`. Adresse publique : **https://tadbir-bank.duckdns.org** (IP fixe 46.137.25.37).

---

## Sommaire

1. [Vue d'ensemble](#1-vue-densemble)
2. [Les principes de l'architecture microservices](#2-les-principes-de-larchitecture-microservices)
3. [API Gateway : la porte d'entrée unique](#3-api-gateway--la-porte-dentrée-unique)
4. [Identity Service : identité, connexion, JWT, KYC](#4-identity-service--identité-connexion-jwt-kyc)
5. [Core Banking Service : comptes, soldes, grand livre](#5-core-banking-service--comptes-soldes-grand-livre)
6. [Payment Service : bénéficiaires et virements](#6-payment-service--bénéficiaires-et-virements)
7. [Notification Service : notifications par Kafka](#7-notification-service--notifications-par-kafka)
8. [Financial Coach Service : budget, IA, coffres, double authentification](#8-financial-coach-service--budget-ia-coffres-double-authentification)
9. [Release Service : distribution de l'APK mobile](#9-release-service--distribution-de-lapk-mobile)
10. [Comment tout est relié : les parcours de bout en bout](#10-comment-tout-est-relié--les-parcours-de-bout-en-bout)
11. [Le site web (frontend React)](#11-le-site-web-frontend-react)
12. [L'application mobile Android](#12-lapplication-mobile-android)
13. [Conteneurs et environnement local (Docker Compose)](#13-conteneurs-et-environnement-local-docker-compose)
14. [Intégration continue DevSecOps (Jenkins)](#14-intégration-continue-devsecops-jenkins)
15. [Déploiement sur AWS](#15-déploiement-sur-aws) (dont le [monitoring](#1511-le-monitoring--prometheus-alertmanager-grafana))
16. [La sécurité, couche par couche](#16-la-sécurité-couche-par-couche)
17. [Exploitation au quotidien](#17-exploitation-au-quotidien)
18. [Limites connues et pistes](#18-limites-connues-et-pistes)
19. [Glossaire](#19-glossaire)

---

## 1. Vue d'ensemble

### 1.1 Ce qu'est NeoBank

NeoBank (nom affiché : **Tadbir Bank**) est une **banque en ligne** de démonstration. Elle offre trois points d'accès : un site web, une application Android et une API. Elle permet de :

- s'inscrire, se connecter et faire vérifier son identité (KYC) ;
- détenir des comptes bancaires (ouverts par un administrateur) ;
- consulter soldes et historique ;
- enregistrer des bénéficiaires et faire des virements internes, SEPA ou instantanés ;
- recevoir des notifications ;
- profiter d'un **coach financier** : répartition du budget, détection du salaire, coffres d'épargne, analyse des dépenses par IA ;
- télécharger et mettre à jour l'application mobile, publiée par l'administrateur.

### 1.2 Les pièces du système

| Composant | Technologie | Port | Rôle en une phrase |
|---|---|---|---|
| **api-gateway** | Spring Cloud Gateway (WebFlux, réactif) | 8080 | Seule porte d'entrée de l'API : vérifie le JWT, applique les rôles, limite le débit, route vers les services |
| **identity-service** | Spring Boot (MVC) | 8081 | Comptes utilisateurs, mots de passe, émission des JWT, KYC (pièces d'identité chiffrées) |
| **core-banking-service** | Spring Boot (MVC) | 8082 | Comptes bancaires, soldes, dépôts, retraits, grand livre en partie double. **Seule source de vérité des soldes.** |
| **payment-service** | Spring Boot (MVC) | 8083 | Bénéficiaires, virements internes, SEPA et instantanés, idempotence, règlement SEPA |
| **notification-service** | Spring Boot (MVC) + Kafka | 8084 | Écoute les événements Kafka et enregistre les notifications de chaque utilisateur |
| **financial-coach-service** | Spring Boot (MVC) + Spring AI | 8086 | Budget, coffres, double authentification TOTP, analyse IA des dépenses (Groq) |
| **release-service** | Spring Boot (MVC) + apksig | 8087 | Réception, contrôle, publication et téléchargement des APK Android |
| **frontend** | React 18 + Vite + TypeScript, servi par nginx | 8080 (conteneur) | Site web client et administrateur |
| **mobile** | Kotlin + Jetpack Compose | — | Application Android |
| **PostgreSQL 16** | — | 5432 | Une base distincte par service |
| **Kafka 3.8** (KRaft) | — | 9092 | Bus d'événements asynchrones |
| **Redis** | — | 6379 | Compteurs de limite de débit du gateway |

Socle commun : **Java 21**, **Spring Boot 4.1.2**, Maven, Flyway pour les schémas, Jackson 3, Micrometer/Prometheus et journaux JSON (ECS).

### 1.3 Schéma général

```mermaid
flowchart TB
    subgraph Clients
        W[Navigateur<br/>site React]
        M[Application Android]
    end
    subgraph AWS["AWS eu-west-1 : EC2 + K3s"]
        T[Traefik<br/>HTTPS Let's Encrypt]
        N[nginx frontend<br/>fichiers statiques + relais /api]
        G[API Gateway :8080<br/>JWT, rôles, débit, circuits]
        I[identity :8081]
        C[core-banking :8082]
        P[payment :8083]
        NO[notification :8084]
        CO[coach :8086]
        R[release :8087]
        PG[(PostgreSQL<br/>6 bases)]
        K[[Kafka]]
        RD[(Redis)]
    end
    GROQ[(API Groq<br/>modèle IA)]

    W -- HTTPS --> T
    M -- HTTPS --> T
    T --> N --> G
    G --> I & C & P & NO & CO & R
    G --- RD
    P -- JWT utilisateur --> C
    C -- statut KYC --> I
    CO -- entrées d'argent --> C
    I -- user.registered --> K
    P -- payment.completed/failed --> K
    K --> NO
    I & C & P & NO & CO & R --- PG
    CO -- HTTPS --> GROQ
```

### 1.4 Organisation du dépôt

```
bank-app-main/
├── api-gateway/                 passerelle (Spring Cloud Gateway)
├── identity-service/            identité, JWT, KYC
├── core-banking-service/        comptes et grand livre
├── payment-service/             virements
├── notification-service/        notifications (Kafka)
├── financial-coach-service/     coach financier et IA
├── release-service/             APK mobile
├── frontend/                    site React + nginx
├── mobile/                      application Android (Kotlin, Compose)
├── infra/
│   ├── terraform/stage1|stage2|budget   infrastructure AWS
│   ├── k3s/                     installation de Kubernetes
│   ├── duckdns/                 DNS dynamique
│   ├── backup/                  récupération des sauvegardes
│   ├── postgres/                script de création des bases
│   ├── generate-keys.sh         clés JWT pour l'environnement local
│   ├── make-admin.sh            promotion d'un administrateur
│   └── app-host.sh              démarrer / arrêter le serveur AWS
├── k8s/                         manifests Kubernetes + scripts de déploiement
├── ci/                          Jenkins local, pile de test DAST
├── docker-compose.yml           toute la pile en local
├── Jenkinsfile                  pipeline DevSecOps
├── CONTRAT.md                   règles communes aux services
└── docs/                        journal, sécurité, cette documentation
```

---

## 2. Les principes de l'architecture microservices

### 2.1 Pourquoi des microservices

Chaque domaine métier (identité, comptes, paiements, notifications, coach, distribution mobile) est une **application indépendante**. Chacune a sa propre base de données, sa propre image Docker et son propre cycle de version. Conséquences :

- un service qui tombe ne fait pas tomber les autres ; le gateway renvoie un 503 propre pour ce service seulement ;
- chaque service peut être reconstruit et redéployé seul ;
- les responsabilités sont nettes : par exemple, **seul Core Banking modifie un solde**.

En contrepartie, il faut des **règles communes** pour que les services se comprennent. Elles sont écrites dans `CONTRAT.md`. Les plus importantes sont résumées ci-dessous.

### 2.2 Règle 1 : une base de données par service, jamais partagée

PostgreSQL héberge **six bases**, chacune avec son propre utilisateur et son propre mot de passe :

| Base | Utilisateur | Service |
|---|---|---|
| `identity_db` | `identity` | identity-service |
| `core_banking` | `banking` | core-banking-service |
| `payments` | `payments` | payment-service |
| `notification_db` | `notif` | notification-service |
| `coach_db` | `coach` | financial-coach-service |
| `release_db` | `release` | release-service |

Un service **ne lit jamais la base d'un autre**. Pour obtenir une donnée qui ne lui appartient pas, il appelle l'API du service propriétaire, ou il écoute ses événements Kafka. Le script `infra/postgres/init.sh` crée ces bases et utilisateurs au premier démarrage de PostgreSQL. Ensuite, chaque service crée et fait évoluer ses tables avec **Flyway** : fichiers `src/main/resources/db/migration/V1__...sql`, `V2__...`, etc., appliqués dans l'ordre au démarrage.

### 2.3 Règle 2 : un seul émetteur de jetons, une vérification partout

- **Identity** est le **seul** service qui émet des jetons JWT. Il les signe en **RS256** avec sa clé privée RSA.
- Il publie sa clé publique au format **JWKS** à l'adresse `/.well-known/jwks.json`.
- **Tous les autres services**, y compris le gateway, téléchargent cette clé publique et **vérifient eux-mêmes** chaque jeton : signature, émetteur (`iss = identity-service`), audience (`aud = neobank-api`) et expiration.

C'est le principe de **défense en profondeur** : même si quelqu'un contournait le gateway et atteignait un service directement sur le réseau interne, il n'obtiendrait rien sans un jeton valide.

Contenu d'un jeton :

| Claim | Exemple | Usage |
|---|---|---|
| `sub` | `client@exemple.ma` | informatif seulement, **jamais** utilisé comme identifiant |
| `userId` | `4e20d468-…` | **l'identifiant unique de l'utilisateur dans tout le système** |
| `role` | `ROLE_USER` ou `ROLE_ADMIN` | droits |
| `status` | `PENDING_KYC`, `ACTIVE`, `SUSPENDED` | état du compte (utilisé par Payments pour la règle KYC) |
| `iss`, `aud`, `exp`, `iat` | — | contrôles standard |

Le jeton est valable **15 minutes**. Il n'y a pas de jeton de rafraîchissement : l'utilisateur se reconnecte.

### 2.4 Règle 3 : les appels synchrones passent le jeton de l'utilisateur

Quand un service en appelle un autre pour le compte d'un utilisateur, il **retransmet le JWT de cet utilisateur** (`Authorization: Bearer …`). Le service appelé applique alors ses propres contrôles de propriété. Par exemple, Payments ne peut pas débiter le compte d'un client B en utilisant le jeton d'un client A : Core Banking le refusera.

Exception unique : le **job de règlement SEPA** de Payments rembourse un virement rejeté sans utilisateur connecté. Il s'authentifie alors auprès de Core Banking en **HTTP Basic**, avec le compte technique `payment-service`. Ce compte ne peut faire qu'une seule opération : un virement **depuis** le compte technique SEPA sortant.

### 2.5 Règle 4 : les événements asynchrones passent par Kafka

Quand un service doit **informer** les autres sans attendre de réponse, il publie un événement sur Kafka :

- la clé du message est le `userId` ;
- la valeur est un JSON ;
- l'événement est publié **après la validation de la transaction en base** (`@TransactionalEventListener(phase = AFTER_COMMIT)`). On ne notifie donc jamais quelque chose qui a été annulé.

Si Kafka est indisponible, l'opération métier (inscription, virement) **réussit quand même**. L'échec d'envoi est journalisé et la notification est perdue. Les producteurs sont réglés pour abandonner en 2 secondes au lieu de bloquer 60 secondes.

### 2.6 Règle 5 : un format d'erreur unique

Toutes les erreurs, du gateway comme des services, ont la même forme :

```json
{ "code": "INSUFFICIENT_FUNDS", "message": "Solde insuffisant", "traceId": "8f3c…" }
```

- Le **code HTTP** donne la famille d'erreur (400, 401, 403, 404, 409, 422, 429, 503…).
- Le champ **`code`** donne le cas précis. Un client teste `code`, jamais `message`.
- Les erreurs de validation ajoutent `fields` (champ → message).
- Aucune trace de pile ni détail technique ne sort jamais. Une erreur inattendue devient un `500 INTERNAL_ERROR`, et le détail est dans les journaux, retrouvable grâce au `traceId`.

Chaque service contient le même petit paquet `web/` : `ApiError`, `TraceIdFilter`, `CommonErrorHandler`, `SecurityErrors`.

### 2.7 Règle 6 : la traçabilité par `X-Trace-Id`

Le gateway attribue à chaque requête un identifiant `X-Trace-Id` (ou garde celui du client s'il est bien formé). Cet identifiant est transmis aux services, retransmis dans les appels entre services, écrit dans **chaque ligne de journal** et renvoyé au client dans la réponse. Si un utilisateur signale une erreur, son `traceId` permet de retrouver tout le parcours de sa requête.

### 2.8 Règle 7 : l'idempotence des mouvements d'argent

Toute création de mouvement d'argent exige un en-tête **`Idempotency-Key`** (1 à 64 caractères, un UUID de préférence) :

- même clé et même corps : **même réponse**, sans nouveau débit ;
- même clé et corps différent : **409 `IDEMPOTENCY_CONFLICT`**.

Ainsi, si le réseau coupe pendant un virement, le client renvoie exactement la même requête sans risque de payer deux fois.

### 2.9 Règle 8 : l'exploitation standard

Chaque service :

- expose `/actuator/health/liveness` et `/actuator/health/readiness`. La readiness vérifie aussi que la base est joignable ;
- expose `/actuator/prometheus` pour les métriques, jamais routé vers l'extérieur ;
- écrit des journaux JSON (format ECS) sur la sortie standard ;
- s'arrête proprement (`server.shutdown: graceful`) ;
- tourne sous un utilisateur **non root**, système de fichiers en lecture seule ;
- ne contient **aucun secret** dans son code ou sa configuration. Tout vient de variables d'environnement.

---

## 3. API Gateway : la porte d'entrée unique

**Dossier** : `api-gateway/` · **Paquet** : `com.neobank.gateway` · **Technologie** : Spring Cloud Gateway sur WebFlux (modèle réactif, non bloquant, adapté à un relais qui attend beaucoup les autres services).

### 3.1 Son rôle

Le gateway est **le seul composant de l'API joignable depuis l'extérieur**. Le site et l'application mobile n'appellent jamais un service directement : ils appellent `https://tadbir-bank.duckdns.org/api/...`, et le gateway décide à qui transmettre. Il concentre les contrôles transversaux, pour que chaque service n'ait pas à les réimplémenter :

| Fonction | Où dans le code |
|---|---|
| Routage et réécriture des chemins | `config/RoutesConfig.java` |
| Vérification du JWT et des rôles | `security/SecurityConfig.java` |
| Transmission de l'identité aux services | `security/UserHeadersFilter.java` |
| Limite de débit par IP et par utilisateur | `ratelimit/RateLimitFilter.java`, `UserRateLimitFilter.java`, `RedisRateLimitGate.java`, `ClientIpResolver.java` |
| Validation des requêtes (taille, type, Idempotency-Key) | `web/RequestValidationFilter.java` |
| Circuits de résilience et délais | `config/ResilienceConfig.java`, `web/FallbackController.java` |
| CORS | `web/GatewayCorsFilter.java` |
| Identifiant de requête | `web/TraceIdFilter.java` |
| Journal d'accès | `web/AccessLogFilter.java` |
| Tableau de bord agrégé | `web/DashboardController.java` |
| Sonde de santé publique `/healthz` | `web/HealthProbeController.java` |
| Métriques sur un port interne séparé (9090) | `web/MetricsServer.java` |
| Erreurs au format commun | `web/GlobalErrorHandler.java`, `web/ErrorResponses.java` |

### 3.2 Le chemin d'une requête dans le gateway

Les filtres s'exécutent dans un ordre précis (`getOrder()` de chaque filtre) :

```
Requête entrante
  │
  ├─ 1. TraceIdFilter            attribue/valide X-Trace-Id
  ├─ 2. GatewayCorsFilter        répond aux pré-requêtes CORS, pose les en-têtes
  ├─ 3. RateLimitFilter          limite PAR IP (avant même de lire le jeton)
  ├─ 4. RequestValidationFilter  taille du corps, Content-Type, Idempotency-Key
  ├─ 5. Spring Security          JWT RS256 valide ? rôle suffisant pour ce chemin ?
  ├─ 6. UserRateLimitFilter      limite PAR UTILISATEUR (identité connue)
  ├─ 7. UserHeadersFilter        supprime X-User-Id/X-User-Role du client, pose les vrais
  ├─ 8. Route choisie            réécriture du chemin
  ├─ 9. Circuit breaker + délai  503 propre si le service est en panne ou lent
  └─ 10. Retry (GET seulement)   2 nouvelles tentatives sur 502/503/504
  │
  ▼
Service en aval
```

Pourquoi cet ordre :

- La **limite par IP passe avant la sécurité**. Même un flot de requêtes sans jeton, qui finiraient en 401, est freiné. Sans cela, un attaquant pourrait faire travailler le décodage JWT à volonté.
- La **validation passe avant la sécurité**. Un corps de 2 Go est refusé (413) sans être lu.
- La **limite par utilisateur passe après la sécurité**, car l'identité n'est connue qu'une fois le jeton validé.

### 3.3 La table de routage

| Chemin public | Service | Chemin reçu par le service | Réécriture |
|---|---|---|---|
| `/api/users/**`, `/api/kyc/**` | identity | `/users/**`, `/kyc/**` | retrait de `/api` |
| `/.well-known/jwks.json` | identity | identique | aucune |
| `/api/accounts`, `/api/accounts/**` | core-banking | `/api/v1/accounts/**` | `/api/accounts` → `/api/v1/accounts` |
| `/api/v2/accounts/**`, `/api/v2/transactions/**`, `/api/v2/ledger/**` | core-banking | identique | aucune |
| `/api/payments/**` | payment | `/payments/**` | retrait de `/api` |
| `/api/notifications/**` | notification | `/notifications/**` | retrait de `/api` |
| `/api/v1/coach/analyze-budget` | coach (circuit « IA ») | identique | aucune, délai de 30 s |
| `/api/v1/coach/**` | coach | identique | aucune |
| `/api/releases`, `/api/releases/**` | release (circuit « release ») | `/releases/**` | retrait de `/api`, délai de 10 min |

Les adresses des services ne sont jamais écrites en dur. Elles viennent de variables d'environnement (`IDENTITY_SERVICE_URL`, `CORE_BANKING_SERVICE_URL`…), lues par `GatewayProperties`. En Kubernetes, ce sont des noms DNS internes, par exemple `http://identity-service:8081`.

Sur chaque route, le gateway **dédoublonne** les en-têtes CORS et `X-Trace-Id` (`dedupeResponseHeader … RETAIN_FIRST`). Si un service en renvoie aussi, le navigateur verrait deux valeurs et rejetterait la réponse.

### 3.4 Qui a le droit d'appeler quoi

Règles appliquées par `SecurityConfig`, dans cet ordre :

1. **Bloqué pour tout le monde**, administrateurs compris : `/api/v2/transfers/**` (virements Core Banking, réservés à Payments en interne) et `/api/v1/internal/**`. Règle métier : **un client ne déplace de l'argent que par Payments.**
2. **Public** : `POST /api/users/register`, `POST /api/users/login`, `GET /.well-known/jwks.json`, `GET /healthz`, `GET /api/releases/check-update`. Ce dernier est public parce que l'application mobile vérifie les mises à jour avant que l'utilisateur se connecte.
3. **USER seulement** : `/api/v1/coach/**`.
4. **ADMIN seulement** :
   - la gestion des APK (`GET`/`POST /api/releases`, `PATCH …/publish`, `…/revoke`). Cette règle est **écrite dans le code** et non dans une variable : une variable incomplète ne peut pas l'ouvrir ;
   - `/actuator/**` ;
   - la liste `ADMIN_PATHS` : ouverture de compte, changement de statut, dépôt, retrait, liste des utilisateurs.
5. **Tout le reste** : un jeton valide avec le rôle USER ou ADMIN.

Un jeton avec un rôle inconnu est authentifié mais **ne reçoit aucun droit** (403 partout). Les algorithmes autres que RS256 (`HS256`, `none`) sont refusés. La clé publique est téléchargée au **premier** jeton reçu, puis gardée en cache : le gateway démarre même si Identity n'est pas encore prêt.

### 3.5 La transmission de l'identité aux services

`UserHeadersFilter` commence par **supprimer** les en-têtes `X-User-Id` et `X-User-Role` envoyés par le client : un attaquant pourrait sinon s'y déclarer administrateur. Ensuite, si le jeton est valide, il pose les vraies valeurs, tirées du jeton. Les services, eux, **prennent l'identité dans le jeton** qu'ils revérifient. Les en-têtes ne sont qu'une commodité.

### 3.6 La limite de débit

Les compteurs sont dans **Redis**, en algorithme de seau à jetons (`RedisRateLimiter` de Spring Cloud Gateway, script Lua atomique) :

| Limite | Valeur | Clé |
|---|---|---|
| Connexion et inscription | **10 par minute** | IP + route |
| Toutes les autres routes, par IP | 20/s en moyenne, pointes à 40 | IP |
| Par utilisateur connecté | 10/s en moyenne, pointes à 20 | identité du jeton |

- **Dépassement** : `429 TOO_MANY_REQUESTS`. Vérifié en production : 10 connexions ratées donnent 401, la 11e donne 429.
- **IP réelle** : derrière Traefik puis nginx, le gateway lit l'IP du client dans `X-Forwarded-For`, avec `RATE_LIMIT_TRUSTED_PROXIES=2`. Il ne fait confiance qu'aux deux derniers relais, car un client peut écrire n'importe quoi au début de cet en-tête.
- **Redis en panne** : le gateway **laisse passer** (*fail-open*) et journalise un avertissement. Le choix privilégie la disponibilité de la banque.
- `/healthz` n'est jamais limité, pour que les sondes Kubernetes ne soient jamais bloquées.

### 3.7 La validation des requêtes

`RequestValidationFilter` refuse avant transmission :

- un corps trop grand (`413`) : 1 Mio pour le JSON, 10 Mio pour les pièces KYC, 151 Mio pour l'envoi d'un APK. Le `Content-Length` est vérifié d'avance ; un corps sans taille annoncée est compté au passage et coupé au-delà de la limite ;
- un type de contenu autre que JSON, ou multipart pour le KYC et les APK (`415`) ;
- un `Idempotency-Key` mal formé (`400`). Cela empêche l'injection de caractères dans les journaux.

### 3.8 La résilience : circuits et délais

Chaque service a son **circuit breaker** (Resilience4j) :

- il observe les **10 derniers appels** ;
- s'il y a **50 % d'échecs**, le circuit s'ouvre : pendant **10 s**, le gateway répond tout de suite 503 sans solliciter le service malade ;
- il laisse ensuite passer **3 appels d'essai** avant de se refermer ;
- un **échec**, c'est un service injoignable, un délai dépassé, ou une réponse 502, 503 ou 504. Les erreurs métier (404, 409…) ne sont **jamais** comptées : le client les reçoit telles quelles.

Délais maximum :

| Cas | Délai |
|---|---|
| Cas général | **3 s** |
| Analyse IA du coach | **30 s** (le modèle de langage met plusieurs secondes) |
| Envoi et téléchargement d'APK | **10 min** (transfert d'un gros fichier) |

**Nouvelles tentatives** : seulement pour les **lectures** (GET), 2 au maximum, avec une attente croissante de 50 puis 100 ms. Jamais pour POST, PUT, PATCH ou DELETE : rejouer un virement risquerait de le doubler.

### 3.9 Le tableau de bord agrégé

`GET /api/dashboard/{accountId}` est **le seul endpoint servi par le gateway lui-même**. Il appelle **en parallèle**, avec le JWT de l'utilisateur :

- Core Banking : solde et 5 dernières opérations ;
- Notification : notifications.

Il renvoie `{accountId, balance, transactions, notifications, degraded[]}`. Si l'un des deux services ne répond pas, la réponse arrive quand même, avec le nom de la partie manquante dans `degraded`. En revanche, si Core Banking répond **404 ou 403** (compte inexistant ou appartenant à un autre client), le tableau de bord renvoie ce même code, **sans aucune partie** : un refus n'est jamais présenté comme une panne. Corrigé le 16/12/2026 après un test IDOR, où la réponse était un 200 « dégradé » (sans fuite de données, mais trompeur). C'est un exemple du motif « API composition ».

---

## 4. Identity Service : identité, connexion, JWT, KYC

**Dossier** : `identity-service/` · **Paquet** : `com.neobank.identityservice` · **Base** : `identity_db`

### 4.1 Son rôle

- inscrire les utilisateurs et vérifier leurs mots de passe ;
- **émettre les JWT** et publier la clé publique (JWKS) ;
- gérer le **KYC** : réception, chiffrement, vérification ou rejet des pièces d'identité, et passage du statut `PENDING_KYC` à `ACTIVE` ;
- créer le **premier administrateur** au démarrage ;
- annoncer chaque nouvelle inscription sur Kafka (`user.registered`).

### 4.2 Organisation du code

| Paquet | Contenu |
|---|---|
| `controller/` | `UserController` (inscription, connexion, profil, administration), `KycController`, `JwksController` |
| `service/` | `AuthService` (inscription, connexion), `UserService`, `KycService`, `DocumentStorage` + `LocalDocumentStorage` (fichiers des pièces) |
| `security/` | `JwtService` (création des jetons), `JwtKeyProvider` (chargement des clés RSA), `JwtAuthFilter` (vérification des jetons entrants) |
| `kyc/` | `KycCrypto` (chiffrement AES-GCM et HMAC), `KycEncryptionProperties`, `KycEncryptionMigration` |
| `model/` | `User`, `Profile`, `KycRecord`, énumérations `Role`, `UserStatus`, `KycStatus`, `DocumentType` |
| `repository/` | accès JPA aux tables |
| `messaging/` | `UserEventsPublisher` : publication de `user.registered` |
| `config/` | `AdminBootstrapRunner` (premier admin), `RsaKeyConfig`, `KycConfig`, `OpenApiConfig` |
| `exception/`, `web/` | erreurs au format commun |

### 4.3 Inscription et connexion

**Inscription** (`POST /users/register`) :

1. L'email est normalisé (`EmailNormalizer` : minuscules, espaces retirés), pour éviter deux comptes `Ali@x.ma` et `ali@x.ma`.
2. Un email déjà utilisé donne `409 EMAIL_ALREADY_EXISTS`.
3. Le mot de passe est haché avec **BCrypt**. Le mot de passe en clair n'est jamais stocké.
4. L'utilisateur est créé avec le rôle `ROLE_USER` et le statut **`PENDING_KYC`**.
5. Après validation de la transaction, l'événement `user.registered` part sur Kafka. Notification enregistre alors un message de bienvenue.

**Connexion** (`POST /users/login`) :

1. Le mot de passe est comparé au hachage BCrypt.
2. En cas d'échec : `401 UNAUTHORIZED`, sans dire si c'est l'email ou le mot de passe qui est faux.
3. En cas de succès : un JWT est signé avec la clé privée RSA et renvoyé sous la forme `{accessToken, tokenType: "Bearer", expiresIn: 900}`.

### 4.4 Les clés JWT

- Paire RSA **3072 bits** en production, montée en fichiers dans `/run/keys` : clé privée PKCS#8, clé publique X.509.
- `IDENTITY_JWT_ALLOW_EPHEMERAL_KEYS=false` : sans fichiers de clés, le service **refuse de démarrer**. Il ne génère pas de clés au hasard, sinon chaque redémarrage invaliderait tous les jetons en cours.
- La clé publique est servie sur `GET /.well-known/jwks.json`, avec l'identifiant `kid = neobank-auth-key-1`.

### 4.5 Le premier administrateur

`AdminBootstrapRunner` s'exécute au démarrage. **Si la base ne contient encore aucun administrateur**, il crée le compte défini par `INITIAL_ADMIN_EMAIL` et `INITIAL_ADMIN_PASSWORD` (12 caractères au minimum), ou promeut l'utilisateur déjà inscrit avec cet email. Dès qu'un administrateur existe, ces variables n'ont plus aucun effet : les changer plus tard ne donne aucun droit à personne. En production, ce compte est `admin@neobank.ma`, avec un mot de passe aléatoire généré sur le serveur (section 15.6). Les administrateurs suivants sont promus avec `infra/make-admin.sh <email>`.

### 4.6 Le KYC : vérification d'identité

**Le parcours :**

```mermaid
sequenceDiagram
    participant Client
    participant GW as Gateway
    participant ID as Identity
    participant Disk as Volume chiffré
    participant Admin
    Client->>GW: POST /api/kyc/upload (type, numéro, fichier)
    GW->>ID: POST /kyc/upload (JWT)
    ID->>ID: contrôle type réel du fichier, taille ≤ 10 Mo
    ID->>ID: empreinte HMAC du numéro : déjà VERIFIED pour un autre client ? → 400
    ID->>Disk: fichier chiffré AES-256-GCM (en-tête NBKYC1)
    ID->>ID: numéro chiffré (v1:…) + empreinte en base, statut PENDING
    ID-->>Client: 201
    Admin->>GW: GET /api/kyc/admin/pending
    Admin->>GW: GET /api/kyc/admin/documents/{id}/file
    GW->>ID: lecture → déchiffrement → envoi du fichier original
    Admin->>GW: PUT /api/kyc/admin/documents/{id}/verify
    ID->>ID: document VERIFIED, utilisateur ACTIVE
```

**Les contrôles à l'envoi** :

- Le **vrai type du fichier** est reconnu à partir de ses premiers octets (PDF, JPEG, PNG). On ne se fie ni à son nom ni au `Content-Type` annoncé.
- Le fichier est enregistré sous un **nom aléatoire** (UUID). Le nom d'origine n'est jamais utilisé, ce qui empêche l'écriture hors du dossier (*path traversal*).
- Si l'écriture en base échoue, le fichier déjà écrit est supprimé, pour ne pas laisser d'orphelin.

**Le chiffrement** (depuis le commit `dc628a8`), dans `kyc/KycCrypto.java` :

| Donnée | Protection |
|---|---|
| Fichier de la pièce | **AES-256-GCM**. Format : `NBKYC1` + vecteur d'initialisation aléatoire de 12 octets + données chiffrées + étiquette d'authentification de 128 bits. L'en-tête sert de donnée associée (AAD). |
| Numéro de pièce | AES-256-GCM, stocké sous la forme `v1:<Base64>` |
| Empreinte du numéro | **HMAC-SHA256** de `TYPE:NUMÉRO`, après normalisation : espaces et tirets retirés, majuscules. Elle utilise une **clé différente** de celle du chiffrement. |

Pourquoi ces choix :

- **GCM** chiffre et authentifie à la fois. Un fichier modifié, ou une mauvaise clé, fait échouer la lecture : l'application ne renvoie jamais un contenu altéré.
- **Le vecteur d'initialisation est aléatoire** : le même document chiffré deux fois donne deux résultats différents.
- **L'empreinte HMAC** permet de répondre à la question « cette pièce est-elle déjà utilisée par un autre client ? » **sans déchiffrer** les numéros. Une seconde clé est nécessaire : sans elle, on ne peut pas calculer d'empreintes pour deviner des numéros.

**Les clés** :

- Elles sont dans le Secret Kubernetes `neobank-kyc-keys` (`KYC_ENCRYPTION_KEY`, `KYC_HMAC_KEY`) : 32 octets aléatoires chacune, en Base64.
- Elles doivent être différentes, sinon le démarrage est refusé.
- Hors environnement de développement, le service **refuse de démarrer sans elles**.
- **Les perdre rend toutes les pièces définitivement illisibles** : elles doivent être sauvegardées hors du serveur.

**La migration** : au démarrage, `KycEncryptionMigration` chiffre les numéros et les fichiers enregistrés avant le chiffrement. Elle calcule aussi les empreintes manquantes. Un fichier est remplacé de façon **atomique** : écriture dans un fichier temporaire, puis renommage. On peut la relancer sans risque, car ce qui est déjà chiffré est ignoré. Ses journaux ne contiennent que des nombres, jamais de données personnelles.

**L'affichage** : le numéro n'est jamais renvoyé en entier au client ; il voit `****7654`. Seul l'administrateur peut télécharger le fichier, qui est alors déchiffré à la volée.

### 4.7 Le statut KYC, utilisé par les autres services

Seul Identity connaît le statut KYC. Les autres services l'obtiennent de deux façons :

| Service | Comment il connaît le statut | Pourquoi ce moyen |
|---|---|---|
| Payments | claim `status` du JWT | Rapide, aucun appel réseau. Le statut est figé jusqu'à la reconnexion suivante (15 min au plus), ce qui est acceptable pour bloquer un client non vérifié. |
| Core Banking | appel à Identity `GET /users/admin/{id}` à chaque ouverture de compte | Ouvrir un compte est rare et sensible : on veut le statut **en temps réel**. |

---

## 5. Core Banking Service : comptes, soldes, grand livre

**Dossier** : `core-banking-service/` · **Paquet** : `com.banking.corebanking` · **Base** : `core_banking`

### 5.1 Son rôle

C'est le **cœur comptable**. Il est la **seule source de vérité des soldes** : aucun autre service ne calcule ni ne stocke un solde.

- comptes bancaires : création, consultation, changement de statut ;
- dépôts et retraits (par un administrateur) ;
- virements entre comptes (appelés uniquement par Payments) ;
- **grand livre en partie double** : chaque mouvement est enregistré sous forme d'écritures équilibrées ;
- historique paginé et filtrable ;
- entrées d'argent d'un client, pour le coach (endpoint interne).

### 5.2 Organisation du code

| Paquet | Contenu |
|---|---|
| `account/` | `Account` (numéro = IBAN, type, devise, statut, solde), `AccountService`, `AccountController`, `TechnicalAccounts` (compte SEPA sortant) |
| `transaction/` | opérations de dépôt et de retrait, en V1 (dépréciée) et V2 (paginée) |
| `transfer/` | `TransferService` : virement entre deux comptes, par identifiant ou par numéro de compte |
| `ledger/` | `LedgerService` (écritures), `LedgerTransaction` et `LedgerEntry`, requêtes de consultation |
| `idempotency/` | enregistrement des clés d'idempotence et des réponses déjà données |
| `internal/` | `InflowService` : entrées d'argent pour le coach |
| `kyc/` | `CustomerKycGuard` : vérifie le statut KYC auprès d'Identity |
| `security/` | `SecurityConfig` (JWT et HTTP Basic), `AccessGuard` (contrôles de propriété) |

### 5.3 Le grand livre en partie double

Chaque opération crée une **transaction comptable** (`LedgerTransaction`) composée d'**écritures** (`LedgerEntry`) de débit et de crédit **dont la somme est nulle**. Par exemple, un virement de 20 de A vers B donne :

| Écriture | Compte | Sens | Montant |
|---|---|---|---|
| 1 | A | DÉBIT | 20 |
| 2 | B | CRÉDIT | 20 |

Avantages : l'argent ne peut ni apparaître ni disparaître ; un solde peut toujours être recalculé et vérifié à partir des écritures ; on a un historique d'audit complet. Le solde du compte et les écritures sont modifiés **dans la même transaction de base de données**. Pendant un virement, les comptes sont verrouillés en écriture, pour que deux virements simultanés ne puissent pas faire passer un solde sous zéro.

### 5.4 Les règles métier

| Règle | Erreur renvoyée |
|---|---|
| Solde insuffisant | `409 INSUFFICIENT_FUNDS` |
| Compte bloqué ou fermé | `409 ACCOUNT_NOT_ACTIVE` |
| Devises différentes entre source et destination (il n'y a pas de conversion) | `409 CURRENCY_MISMATCH` |
| Transition de statut impossible (un compte fermé ne peut pas être rouvert, par exemple) | `409 CONFLICT` |
| Ouverture de compte pour un client dont le KYC n'est pas validé | `409 KYC_REQUIRED` |
| Ressource d'un autre client | `404 NOT_FOUND` (on ne révèle jamais qu'elle existe) |

### 5.5 Qui peut faire quoi

Core Banking accepte deux modes d'authentification :

| Mode | Utilisateurs | Droits |
|---|---|---|
| **JWT** (venant du gateway ou de Payments) | `ROLE_USER` | ses propres comptes seulement, en lecture |
| | `ROLE_ADMIN` | tout : ouverture, statut, dépôt, retrait, liste |
| **HTTP Basic** (réseau interne seulement) | `ROLE_OPERATOR` | back-office : comme ADMIN, sauf le changement de statut |
| | `ROLE_PAYMENT_SERVICE` | **une seule opération** : un virement **depuis** le compte SEPA sortant (remboursements) |

`AccessGuard` vérifie à chaque lecture que le compte appartient à l'appelant, sauf pour un administrateur.

### 5.6 La vérification KYC avant l'ouverture d'un compte

`CustomerKycGuard` (paquet `kyc/`) est appelé par `AccountController.create` :

1. Il appelle Identity : `GET {IDENTITY_SERVICE_URL}/users/admin/{customerId}`, avec le **JWT de l'administrateur** qui ouvre le compte.
2. Il interprète la réponse :
   - statut ≠ `ACTIVE` : `409 KYC_REQUIRED` ;
   - client inconnu : `404` ;
   - refus d'Identity : `403` ;
   - Identity injoignable ou lent : `503`. Les délais sont de 2 s pour la connexion et 3 s pour la lecture (`IdentityClientConfig`).
3. **Jamais d'ouverture par défaut** : en cas de doute, on refuse.

### 5.7 Le compte technique SEPA sortant

Au démarrage, Core Banking crée le compte `NEOBANK-SEPA-OUT`. Il appartient à l'identifiant nul `00000000-…`, qui ne correspond à aucun client. Un virement vers une autre banque est enregistré comme un virement **du client vers ce compte**. Un rejet donne un virement **de ce compte vers le client**. Ainsi, l'argent sorti reste visible dans le grand livre, au lieu de disparaître.

---

## 6. Payment Service : bénéficiaires et virements

**Dossier** : `payment-service/` · **Paquet** : `com.digitalbank.payments` · **Base** : `payments`

### 6.1 Son rôle

C'est **la seule porte par laquelle un client déplace de l'argent**. Payments **ne stocke aucun solde** : il enregistre des **ordres de virement**, vérifie les règles, puis demande à Core Banking d'exécuter les mouvements.

### 6.2 Organisation du code

| Paquet | Contenu |
|---|---|
| `beneficiary/` | `Beneficiary`, `BeneficiaryService`, `IbanValidator` (contrôle du format et de la clé modulo 97) |
| `transfer/` | `TransferService` (virement interne), `SepaTransferService`, `InstantTransferService`, `TransferExecutor`, `SepaSettlementJob` + `SepaSettlementService` (règlement), `SimulatedBank` |
| `corebanking/` | `CoreBankingClient` : appels HTTP vers Core Banking |
| `events/` | `PaymentEventsPublisher` : `payment.completed` et `payment.failed` |
| `security/` | `Caller` (extraction de l'identité et contrôle KYC), `SecurityConfig` |
| `web/` | `PaymentsErrorHandler` et erreurs au format commun |

### 6.3 Les trois types de virement

| Type | Destination | Plafond | Exécution |
|---|---|---|---|
| **Interne** | un autre compte NeoBank (IBAN) | — | immédiate : `COMPLETED` |
| **Instantané** | un bénéficiaire externe | **5 000** | immédiate : `COMPLETED`, ou `REJECTED` si la banque destinataire refuse |
| **SEPA** | un bénéficiaire externe | **10 000** | différée : `PENDING`, puis réglé ou remboursé par le job de règlement |

Dépasser un plafond donne `422 BUSINESS_RULE`.

### 6.4 Le déroulé d'un virement interne

```mermaid
sequenceDiagram
    participant Client
    participant GW as Gateway
    participant PAY as Payments
    participant CB as Core Banking
    participant K as Kafka
    participant NO as Notification
    Client->>GW: POST /api/payments/transfers/internal + Idempotency-Key
    GW->>PAY: /payments/transfers/internal (JWT)
    PAY->>PAY: Caller.verified : claim status = ACTIVE ? sinon 403 KYC_REQUIRED
    PAY->>PAY: même Idempotency-Key déjà vue ? → même réponse
    PAY->>CB: GET /api/v1/accounts/by-number/{iban} (JWT client) : existe ? à lui ? devise ?
    PAY->>PAY: ordre enregistré
    PAY->>CB: POST /api/v2/transfers/by-account-number<br/>Idempotency-Key: payment-<id de l'ordre>
    CB->>CB: verrou, contrôle du solde, écritures DÉBIT/CRÉDIT
    CB-->>PAY: 201
    PAY->>PAY: ordre COMPLETED
    PAY-->>Client: 201
    PAY->>K: payment.completed (après commit)
    K->>NO: notification enregistrée
```

Points clés :

- Payments **retransmet le JWT du client** à Core Banking, qui revérifie que le compte source lui appartient.
- L'appel à Core Banking porte sa propre clé d'idempotence, `payment-<id de l'ordre>`. Si Core Banking a exécuté le virement mais que la réponse s'est perdue, le nouvel essai ne débite pas une deuxième fois.
- Si Core Banking est indisponible, le client reçoit `503`. Il **renvoie la même requête avec la même `Idempotency-Key`**, et l'ordre est repris sans double débit.

### 6.5 SEPA et le job de règlement

1. Au moment du virement, l'argent part **du compte du client vers `NEOBANK-SEPA-OUT`**, et l'ordre est enregistré en `PENDING`.
2. `SepaSettlementJob` s'exécute **toutes les 30 secondes**. Pour chaque ordre en attente, dans **une transaction avec la ligne verrouillée** (deux exécutions ne peuvent jamais traiter le même ordre) :
   - banque destinataire OK : `COMPLETED` ;
   - rejet : **remboursement** du compte SEPA sortant vers le client, en HTTP Basic, avec la clé `refund-<id>`, puis `FAILED`.
3. Si le remboursement échoue, la transaction est annulée et l'ordre reste `PENDING`. Il sera retraité au passage suivant.

> **Simulation** : il n'y a pas de vraie chambre de compensation SEPA. `SimulatedBank` rejette un IBAN de test (`GB29NWBK60161331926819`) et accepte tous les autres. En production réelle, cette classe serait remplacée par une intégration avec un réseau interbancaire.

### 6.6 La règle KYC

`Caller.verified(jwt)` est appelé au début des virements (internes, SEPA, instantanés) et de l'ajout d'un bénéficiaire. Si le claim `status` n'est pas `ACTIVE`, ou s'il est absent : `403 KYC_REQUIRED`, avec le message « …Si elle vient d'être validée, reconnectez-vous. ». La consultation reste possible.

---

## 7. Notification Service : notifications par Kafka

**Dossier** : `notification-service/` · **Paquet** : `com.neobank.notificationservice` · **Base** : `notification_db`

### 7.1 Son rôle

Il **écoute** les événements Kafka et enregistre pour chaque utilisateur une notification lisible. Il ne reçoit jamais d'appel des autres services : le couplage est **asynchrone**. Si Notification est arrêté, les événements attendent dans Kafka et sont traités à son redémarrage.

### 7.2 Les événements écoutés

Tous les consommateurs appartiennent au groupe `notification-service` :

| Topic | Producteur | Notification produite |
|---|---|---|
| `user.registered` | Identity | bienvenue |
| `payment.completed` | Payments | virement effectué |
| `payment.failed` | Payments | virement rejeté, avec le motif |
| `notification.requested` | n'importe quel service | message générique : modèle + données |
| `card.blocked`, `fraud.detected`, `loan.approved`, `loan.rejected` | aucun pour l'instant | réservés à de futurs services (cartes, fraude, crédits) |

Code :

- `listener/` : un écouteur par famille d'événements ;
- `event/` : les formats JSON ;
- `service/NotificationService` : enregistrement ;
- `config/KafkaErrorHandlingConfig` : `DefaultErrorHandler`, nouvelles tentatives limitées. Un message illisible ne bloque pas la file.

### 7.3 Lecture

`GET /notifications/{userId}` : l'utilisateur ne peut lire que **ses** notifications (le `userId` du chemin doit être celui du JWT, sinon 403). Un administrateur peut lire celles de tout le monde. Les en-têtes `X-User-Id` et `X-User-Role` sont ignorés : l'identité vient du jeton.

---

## 8. Financial Coach Service : budget, IA, coffres, double authentification

**Dossier** : `financial-coach-service/` · **Paquet** : `com.neobank.coachservice` · **Base** : `coach_db`

### 8.1 Son rôle

C'est le service « conseil » de la banque. Tout y est réservé au rôle USER :

| Fonction | Endpoint | Ce que fait le code |
|---|---|---|
| **Profil budgétaire** | `GET`/`PUT /api/v1/coach/profile` | revenus, charges fixes, objectifs (`BudgetProfileService`) |
| **Répartition du budget** | `POST /api/v1/coach/allocate` | répartition besoins / envies / épargne : ratios personnalisés, ceux du profil, ou 50/30/20 par défaut (`BudgetAllocationService`) |
| **Détection du salaire** | `GET /api/v1/coach/salary/detect` | lit les entrées d'argent dans Core Banking et repère les versements réguliers (`SalaryDetectionService`) |
| **Analyse IA des dépenses** | `POST /api/v1/coach/analyze-budget` | envoie un résumé des dépenses au modèle de langage et renvoie des conseils (`AiExpenseAuditorService`) |
| **Historique des recommandations** | `GET /api/v1/coach/recommendations` | conseils déjà donnés |
| **Coffres d'épargne** (*smart vaults*) | `/api/v1/coach/vaults…` | création, modification, suppression de coffres avec objectif (`SmartVaultService`) |
| **Verrouillage d'un coffre** | `…/lock-intent` puis `…/lock-confirm` | en deux étapes, avec double authentification (`VaultLockService`) |
| **Double authentification TOTP** | `/api/v1/coach/sca/totp…` | inscription, confirmation, désactivation (`TotpService`) |
| **Vie privée (RGPD)** | `/api/v1/coach/me/consent`, `/me/export`, `/me/data` | consentement IA, export, effacement (`PrivacyManagementService`) |

### 8.2 L'intelligence artificielle

- **Spring AI 2.1** avec un client compatible OpenAI, branché sur **Groq** (`https://api.groq.com/openai/v1`), modèle `openai/gpt-oss-120b`, **température 0,1** pour des réponses rigoureuses et sans invention.
- **Consentement obligatoire** : sans consentement enregistré, `403 AI_CONSENT_REQUIRED`. Le consentement est versionné (`policyVersion`).
- **Limite par utilisateur** (`UserRateLimiter`), pour maîtriser les coûts et les abus : `429` au-delà.
- **Délai de 30 s** au gateway (circuit « IA » séparé). Une lenteur de l'IA n'ouvre donc pas le circuit du reste du coach.
- La clé Groq est un Secret Kubernetes. Elle se remplace sans être affichée, avec `k8s/set-groq-key.sh`.

### 8.3 La double authentification (SCA) et le verrouillage d'un coffre

Verrouiller de l'argent dans un coffre est une opération sensible. Elle est protégée par une **authentification forte** :

1. **Inscription TOTP** : le service génère un secret, que l'utilisateur ajoute dans une application d'authentification (QR code). Le secret est **chiffré en base** (`TotpSecretCipher`, clé `SCA_TOTP_ENCRYPTION_KEY`).
2. **`lock-intent`** : crée une intention de verrouillage avec un défi. Le plafond est de 50 000 MAD par opération.
3. **`lock-confirm`** : exige un code TOTP valide. La protection contre le rejeu empêche d'utiliser deux fois le même code, et un défi expiré donne `410`.
4. **10 codes faux** : blocage de 15 minutes (`429 SCA_LOCKED`).

Un prestataire SCA externe (`HttpScaProvider`) peut remplacer le TOTP si on le configure.

### 8.4 Les données personnelles

- `DataRetentionScheduler` supprime chaque nuit (02:00 UTC) les recommandations arrivées au terme de leur durée de conservation.
- `AuditLog` garde une trace des actions sensibles.
- `ProductionConfigurationValidator` refuse de démarrer en profil `prod` avec une configuration dangereuse.
- `RequestSizeLimitFilter` borne la taille des requêtes.
- `SecurityMonitoringMetrics` expose des compteurs de sécurité à Prometheus.

---

## 9. Release Service : distribution de l'APK mobile

**Dossier** : `release-service/` · **Paquet** : `com.neobank.releaseservice` · **Base** : `release_db`

### 9.1 Son rôle

L'application Android n'est pas publiée sur le Play Store. Elle est **distribuée par la banque elle-même**. Release Service reçoit les APK envoyés par l'administrateur, les **contrôle sévèrement**, les publie, puis les sert aux utilisateurs. Il répond aussi à l'application installée : « une mise à jour est-elle disponible ? ».

### 9.2 Le cycle de vie d'une version

```
 envoi (ADMIN)      publication (ADMIN)      révocation (ADMIN)
──────────────► DRAFT ──────────────► PUBLISHED ──────────────► REVOKED
                  └───────────────── révocation ──────────────────┘
```

| Endpoint | Accès | Rôle |
|---|---|---|
| `POST /api/releases` (multipart : `file`, `channel`, `releaseNotes`, `mandatory`) | ADMIN | envoi d'un APK, créé en `DRAFT` |
| `GET /api/releases` | ADMIN | liste complète, avec le nombre de téléchargements |
| `PATCH /api/releases/{id}/publish` / `…/revoke` | ADMIN | publier / retirer |
| `GET /api/releases/latest?channel=STABLE` | USER, ADMIN | dernière version publiée |
| `GET /api/releases/{id}/download` | USER (version publiée), ADMIN (aussi les brouillons) | le fichier APK, avec l'en-tête `X-Checksum-SHA256` |
| `GET /api/releases/check-update?versionCode=N&channel=STABLE` | **public** | `{updateAvailable, mandatory, latest}` |

### 9.3 Les contrôles à l'envoi

Dans `apk/ApkInspector.java`, **rien n'est lu dans le nom du fichier ou son `Content-Type`** : tout vient du fichier lui-même.

1. Le fichier commence par la signature ZIP `PK\3\4`.
2. Le **manifeste binaire Android** est lu :
   - le package doit être `com.neobank.mobile` ;
   - `versionCode` doit être supérieur à 0 ;
   - l'APK ne doit **pas** être `debuggable`.
3. La **signature** est vérifiée avec **apksig**, la bibliothèque officielle d'Android :
   - schéma v2 au minimum ;
   - le certificat signataire doit avoir une empreinte SHA-256 présente dans `RELEASE_TRUSTED_SIGNER_SHA256`. En production, c'est la clé de signature de l'équipe : `2D:1A:AB:…:A9:EE`.
   - Un APK modifié après signature, ou signé par quelqu'un d'autre, est refusé : `422 INVALID_APK`.
   - Une liste de signataires vide refuse **tout** envoi.
4. Le `versionCode` doit être **strictement supérieur à toutes les versions déjà envoyées**, révoquées comprises : `409` sinon. Android refuse de toute façon de remplacer une application par une version de code inférieur ou égal.
5. Le SHA-256 du fichier est calculé et enregistré. L'application mobile le vérifiera après téléchargement.

### 9.4 Les canaux et les mises à jour obligatoires

- **Canal `STABLE`** : versions stables seulement. **Canal `BETA`** : versions bêta et stables.
- `check-update` indique `mandatory = true` si **au moins une** version publiée plus récente que celle installée est obligatoire. On ne peut donc pas sauter une mise à jour obligatoire en attendant la suivante.
- Chaque téléchargement est enregistré dans `release_download` : version, utilisateur, IP, navigateur, date.

---

## 10. Comment tout est relié : les parcours de bout en bout

### 10.1 Carte des communications

**Appels synchrones (HTTP, réseau interne) :**

| Appelant | Appelé | Pourquoi | Authentification |
|---|---|---|---|
| Tous les services | Identity `/.well-known/jwks.json` | télécharger la clé publique | aucune |
| Gateway | tous les services | relayer les requêtes des clients | JWT du client |
| Gateway (dashboard) | Core Banking, Notification | agréger solde, opérations et notifications | JWT du client |
| Payments | Core Banking `GET /api/v1/accounts/by-number/{iban}` | compte source : existe, appartient au client, devise | JWT du client |
| Payments | Core Banking `POST /api/v2/transfers/by-account-number` | exécuter le virement | JWT du client |
| Payments (job SEPA) | Core Banking (même route) | rembourser un SEPA rejeté | HTTP Basic `payment-service` |
| Core Banking | Identity `GET /users/admin/{id}` | statut KYC avant ouverture de compte | JWT de l'administrateur |
| Coach | Core Banking `GET /api/v1/internal/users/{id}/inflows` | entrées d'argent pour détecter le salaire | JWT du client |

**Événements asynchrones (Kafka)** : `user.registered` (Identity → Notification), `payment.completed` et `payment.failed` (Payments → Notification).

**Pare-feu interne** : en Kubernetes, ces flux sont **les seuls autorisés** (section 15.8). Un service qui tenterait d'en joindre un autre hors de cette liste serait bloqué.

### 10.2 Parcours complet d'un nouveau client

| # | Action | Services impliqués | Résultat |
|---|---|---|---|
| 1 | Le client s'inscrit | Gateway → Identity → Kafka → Notification | compte `PENDING_KYC`, notification de bienvenue |
| 2 | Il se connecte | Gateway → Identity | JWT de 15 min, avec `status: PENDING_KYC` |
| 3 | Le site le redirige vers la page KYC | Frontend | il ne peut ni virer ni ajouter de bénéficiaire |
| 4 | Il envoie sa pièce d'identité | Gateway → Identity | fichier et numéro chiffrés, statut du document `PENDING` |
| 5 | L'administrateur consulte et valide | Gateway → Identity | document `VERIFIED`, utilisateur **`ACTIVE`** |
| 6 | L'administrateur ouvre un compte | Gateway → Core Banking → Identity (vérification KYC) | compte créé avec un IBAN |
| 7 | L'administrateur fait un dépôt | Gateway → Core Banking | solde crédité, écritures au grand livre |
| 8 | Le client se reconnecte | Gateway → Identity | nouveau JWT avec `status: ACTIVE` |
| 9 | Il ajoute un bénéficiaire et fait un virement | Gateway → Payments → Core Banking → Kafka → Notification | virement `COMPLETED`, soldes à jour, notification |
| 10 | Il consulte son tableau de bord | Gateway (agrégation) → Core Banking + Notification | solde, dernières opérations, notifications |

Ce parcours est rejoué automatiquement sur le serveur après chaque déploiement important (script de test de bout en bout). Les clients de test sont supprimés ensuite.

### 10.3 Que se passe-t-il quand un service tombe ?

| Service en panne | Effet |
|---|---|
| Identity | Connexions et inscriptions impossibles (503). Les jetons déjà émis continuent de fonctionner partout : la clé publique est en cache. |
| Core Banking | Soldes et virements indisponibles (503). Le reste fonctionne. Un virement interrompu se reprend avec la même `Idempotency-Key`. |
| Payments | Virements indisponibles. Consultation des comptes OK. |
| Notification | Les événements s'accumulent dans Kafka et sont traités au redémarrage. Le tableau de bord s'affiche avec `degraded: ["notifications"]`. |
| Coach ou Groq | Fonctions du coach indisponibles. Les opérations bancaires ne sont pas touchées. |
| Kafka | Inscriptions et virements fonctionnent, mais les notifications correspondantes sont perdues. |
| Redis | La limite de débit est désactivée (*fail-open*). Tout le reste fonctionne. |

---

## 11. Le site web (frontend React)

**Dossier** : `frontend/`

### 11.1 Technologies

| Outil | Rôle |
|---|---|
| **React 18** + **TypeScript** | interface |
| **Vite 7** | compilation et serveur de développement |
| **React Router 7** | navigation entre pages |
| **TanStack Query 5** | appels API, cache, rechargement |
| **Axios** | client HTTP (`src/api/client.ts`) |
| **Zod 4** | validation des formulaires et des réponses, en mode `jitless` pour respecter la CSP |
| **Tailwind CSS 3** | styles, thèmes clair et sombre |
| **Vitest** | tests (65) |

### 11.2 Organisation

```
frontend/src/
├── api/          client Axios (ajout du jeton, gestion du 401), format des erreurs
├── auth/         AuthContext, décodage du JWT, routes protégées (Protected, Client, Admin)
├── features/     un dossier par domaine : accounts, admin, auth, coach, kyc,
│                 notifications, payments, releases, settings
├── layouts/      mises en page (client, administrateur, pages publiques)
├── components/   composants réutilisables
├── pages/        page d'accueil, pages génériques (404, accès refusé)
├── theme/        thème clair / sombre
├── zodConfig.ts  z.config({ jitless: true }), importé en premier
└── main.tsx      point d'entrée
```

### 11.3 Les pages

| Espace | Pages |
|---|---|
| Public | `/` (accueil), `/login`, `/register` |
| Client | `/dashboard`, `/accounts`, `/accounts/:id`, `/beneficiaries`, `/transfers`, `/transfers/new`, `/transfers/:id`, `/kyc`, `/coach`, `/notifications`, `/settings`, `/app` (téléchargement de l'application mobile) |
| Administrateur | `/admin`, `/admin/users`, `/admin/accounts`, `/admin/kyc`, `/admin/releases`, `/admin/settings` |

### 11.4 L'authentification côté navigateur

- Le JWT est gardé dans le **`sessionStorage`** : il disparaît à la fermeture de l'onglet et n'est pas partagé entre onglets.
- Un intercepteur Axios ajoute `Authorization: Bearer …` à chaque appel. Sur un `401`, la session est effacée et l'utilisateur renvoyé vers la connexion.
- `auth/jwt.ts` lit le rôle et le statut dans le jeton, **pour l'affichage seulement**. La vraie sécurité est côté serveur.
- **Routes gardées** :
  - `AdminRoute` réserve l'espace administrateur au rôle ADMIN ;
  - `ClientRoute` redirige un client non `ACTIVE` vers `/kyc`, sauf pour `/kyc`, `/settings`, `/notifications` et `/app` ;
  - un administrateur voit « KYC à valider » au lieu de « Ouvrir un compte » pour un client non vérifié.

### 11.5 Le serveur nginx

L'image du frontend contient **nginx sur Alpine 3.24**, sans les droits root. Il :

- sert les fichiers compilés. Les fichiers de `/assets/` ont un nom contenant leur empreinte et sont mis en cache un an (`immutable`) ;
- **relaie `/api/` vers le gateway** (`proxy_pass http://api-gateway:8080`). Le navigateur ne parle donc qu'à une seule origine, ce qui évite le CORS ;
- applique des **en-têtes de sécurité** :

| En-tête | Valeur | Protection |
|---|---|---|
| `Content-Security-Policy` | `default-src 'self'; script-src 'self'; style-src 'self'; frame-ancestors 'none'; …` | injection de script ou de CSS (XSS). **Aucun `unsafe-inline`.** |
| `X-Frame-Options` | `DENY` | affichage dans une iframe (clickjacking) |
| `X-Content-Type-Options` | `nosniff` | mauvaise interprétation du type |
| `Referrer-Policy` | `strict-origin-when-cross-origin` | fuite d'URL |
| `Permissions-Policy` | caméra, micro et position désactivés | accès aux capteurs |
| `Cross-Origin-Opener/Embedder/Resource-Policy` | `same-origin` / `require-corp` / `same-origin` | isolation entre origines |
| `Strict-Transport-Security` (ajouté par Traefik) | 1 an | retour forcé en HTTP |

La CSP stricte a été vérifiée avec un navigateur automatisé (Playwright, Chromium) : **24 pages, 0 violation**.

---

## 12. L'application mobile Android

**Dossier** : `mobile/`

### 12.1 Technologies

| Outil | Rôle |
|---|---|
| **Kotlin** + **Jetpack Compose** (Material 3) | interface déclarative |
| **Hilt** (Dagger) | injection de dépendances |
| **Retrofit** + **OkHttp** + **kotlinx.serialization** | appels à l'API |
| **AndroidX Biometric** | confirmation des virements par empreinte ou visage |
| **AndroidX Lifecycle / ViewModel** | architecture MVVM |
| **MockWebServer**, JUnit | tests |

Android minimum : **8.0** (`minSdk 26`). Cible : **Android 15** (`targetSdk 35`). Version actuelle : **1.0.105** (`versionCode 105`).

### 12.2 Architecture

L'application suit le motif **MVVM** : Écran (Compose) → ViewModel → Repository → ApiService (Retrofit).

```
mobile/src/main/java/com/neobank/mobile/
├── TadbirApplication.kt          point d'entrée Hilt
├── MainActivity.kt               activité unique
├── core/
│   ├── network/                  NetworkModule (OkHttp, Retrofit), AuthInterceptor (jeton),
│   │                             ErrorHandlingInterceptor (erreurs au format commun), ApiError
│   ├── security/                 SessionManager (jeton en mémoire), BiometricHelper
│   └── ui/                       navigation (MainScreen), thème, FlagSecure, OfflineBanner, formats
└── feature/
    ├── auth/                     connexion, inscription, profil
    ├── kyc/                      envoi de la pièce d'identité
    ├── payments/                 bénéficiaires, assistant de virement, historique, détail
    ├── notifications/            liste des notifications
    ├── coach/                    coach financier
    ├── security/                 double authentification (TOTP)
    └── update/                   vérification, téléchargement et installation des mises à jour
```

**Le lien avec le serveur** : l'application appelle **exactement les mêmes routes que le site web**, via le gateway. Il n'existe aucune API dédiée au mobile. L'adresse de base est compilée dans l'application (`BuildConfig.API_BASE_URL`) :

| Build | Adresse | Usage |
|---|---|---|
| debug | `http://127.0.0.1:8080/` | développement : `adb reverse tcp:8080 tcp:8080` relie le téléphone au PC |
| release | `https://tadbir-bank.duckdns.org/` | lue dans la propriété Gradle `apiBaseUrl` (`mobile/gradle.properties`). Le build **refuse** une adresse qui n'est pas en `https://` ou qui ne finit pas par `/`. |

### 12.3 La sécurité de l'application

| Mesure | Détail |
|---|---|
| HTTPS obligatoire | `network_security_config.xml` : `cleartextTrafficPermitted="false"`, HTTP refusé |
| Pas de sauvegarde | `allowBackup="false"` : les données de l'application ne partent pas dans les sauvegardes Google |
| Jeton en mémoire seulement | `SessionManager` garde le JWT en mémoire avec son heure d'expiration ; il ne l'écrit jamais sur le stockage. Une expiration renvoie à l'écran de connexion. |
| Écrans sensibles | `FLAG_SECURE` : pas de capture d'écran, contenu masqué dans les applications récentes |
| Biométrie | un virement doit être confirmé par empreinte ou visage dans l'assistant de virement (`BiometricHelper`) |
| Journal réseau | activé **en debug seulement**. En release, il écrirait mots de passe et réponses dans logcat. |
| Mises à jour vérifiées | double contrôle SHA-256 avant installation (section 12.5) |

### 12.4 Construction et signature de l'APK

L'APK est construit sur le **poste Windows, dans Android Studio**.

1. **Clé de signature** (une seule fois) : un keystore `.jks` est créé avec `keytool`. Il reste **uniquement sur le poste** du développeur, avec ses mots de passe. Il n'est jamais versionné ni transmis.
2. **Configuration** : `mobile/keystore.properties` (non versionné) indique le fichier et les mots de passe. Le bloc `signingConfigs.release` de `build.gradle.kts` le lit et active les signatures **v2 et v3**.
3. **Empreinte du certificat** : `keytool -list -v` donne l'empreinte SHA-256. Elle est déclarée côté serveur dans `RELEASE_TRUSTED_SIGNER_SHA256` (`k8s/25-release-service.yaml`). Seuls les APK signés par cette clé sont acceptés.
4. **Version** : avant chaque publication, `versionCode` (+1) et `versionName` sont augmentés dans `mobile/build.gradle.kts`.
5. **Build** : `Build > Generate Signed App Bundle / APK > APK > release`, ou `gradlew assembleRelease`.
6. **Publication** : l'administrateur se connecte sur le site, ouvre **Admin > Versions** et envoie l'APK. Release Service le contrôle (section 9.3), puis l'administrateur clique sur « Publier ».

> **Important** : si la clé de signature est perdue, les utilisateurs ne pourront plus mettre à jour l'application. Android exige la même signature, et il faudrait désinstaller puis réinstaller. Le keystore doit être sauvegardé en lieu sûr.

### 12.5 La mise à jour automatique dans l'application

```mermaid
sequenceDiagram
    participant App as Application installée
    participant GW as Gateway
    participant REL as Release
    App->>GW: GET /api/releases/check-update?versionCode=105 (public)
    GW->>REL: /releases/check-update
    REL-->>App: {updateAvailable, mandatory, latest{id, sha256, ...}}
    App->>App: affiche la fenêtre de mise à jour (bloquante si obligatoire)
    App->>GW: GET /api/releases/{id}/download (JWT)
    REL-->>App: APK + en-tête X-Checksum-SHA256
    App->>App: SHA-256 calculé = celui de la version ET celui de l'en-tête ?
    App->>App: sinon : refus (SecurityException)
    App->>App: installation par FileProvider + installateur Android
```

`ApkInstaller` refuse d'installer si l'empreinte calculée ne correspond pas à **la fiche de la version** et à **l'en-tête du téléchargement**. Android vérifie ensuite lui-même que la signature est identique à celle de l'application installée. Il faut la permission `REQUEST_INSTALL_PACKAGES`, que l'utilisateur accorde.

---

## 13. Conteneurs et environnement local (Docker Compose)

### 13.1 Les images Docker

Chaque service a un **Dockerfile multi-étapes** :

1. **Étape de build** : une image Maven avec le JDK 21 compile le JAR.
2. **Étape d'exécution** : une image **JRE seule**, plus petite, sans compilateur ni Maven.

| Image | Base d'exécution |
|---|---|
| api-gateway, identity | `eclipse-temurin:21-jre-alpine` |
| core-banking, release | `eclipse-temurin:21-jre-noble` (Ubuntu 24.04) |
| payment, notification, coach | `eclipse-temurin:21-jre` (Ubuntu) |
| frontend | build `node:24-alpine`, puis `alpine:3.24` + nginx |

Durcissement commun :

- utilisateur **non root** ;
- paquets système mis à jour au build (`apk upgrade` ou `apt-get upgrade`) ;
- `HEALTHCHECK` intégré ;
- options JVM adaptées aux conteneurs : `MaxRAMPercentage`, `ExitOnOutOfMemoryError`.

### 13.2 Docker Compose (développement local)

`docker-compose.yml` lance **toute la pile** sur un réseau interne `backend` : PostgreSQL, Kafka, Redis, les 7 services, le frontend. Seuls deux ports sont publiés sur l'hôte : le gateway (`8080`) et le frontend (`3000`). Des outils de développement (Kafka UI, RedisInsight) sont publiés sur `127.0.0.1` seulement. Pour chaque service :

- système de fichiers en lecture seule, avec un `tmpfs` pour `/tmp` ;
- `cap_drop: [ALL]` et `no-new-privileges` ;
- ordre de démarrage par `depends_on: condition: service_healthy` ; par exemple, Payments attend que Core Banking soit en bonne santé ;
- secrets lus dans un fichier **`.env`** non versionné. Le modèle est `.env.example` : mots de passe des bases, admin initial, clé TOTP, clé Groq, clés KYC…

**Démarrage local :**

```bash
cp .env.example .env              # puis remplir chaque valeur (openssl rand -hex 16 / -base64 32)
sh infra/generate-keys.sh         # paire RSA des JWT dans infra/keys/
docker compose up -d --build
# site : http://localhost:3000 · API directe : http://localhost:8080
```

Un service lancé sans une variable obligatoire **s'arrête avec un message clair** (`${VAR:?…}`), au lieu de démarrer avec une configuration faible.

---

## 14. Intégration continue DevSecOps (Jenkins)

### 14.1 L'installation

Un **Jenkins local** tourne dans Docker (`ci/docker-compose.ci.yml`), joignable seulement sur `127.0.0.1:8088`. Son image (`ci/jenkins/Dockerfile`) contient le JDK 21, Maven, le client Docker, Trivy et Gitleaks. Au démarrage, des scripts Groovy créent le compte administrateur (aucun accès anonyme), le nœud `local-ci` et le job `neobank`, avec les paramètres `BRANCH`, `RUN_TESTS` et `RUN_DAST`. Le pipeline peut aussi tourner sur l'agent Jenkins AWS (`agent-1`).

### 14.2 Les étapes du pipeline (`Jenkinsfile`)

| # | Étape | Outil | Ce qui est vérifié |
|---|---|---|---|
| 1 | Checkout, Environment Check | git | branche, versions des outils |
| 2 | **Secrets** | **Gitleaks** | aucun mot de passe ni clé dans **tout l'historique** Git |
| 3 | Compile | Maven | les 7 services compilent |
| 4 | **Unit Tests** | JUnit, Mockito, Spring Test | tests unitaires et d'intégration, avec un **PostgreSQL jetable** par service |
| 5 | **Frontend** | ESLint, Vitest, `npm audit`, Vite | lint, tests, failles des dépendances npm, build |
| 6 | Package | Maven | JAR exécutables |
| 7 | **SAST** | **Semgrep** | analyse statique du code Java et TypeScript (injections, crypto faible…) |
| 8 | **SCA dépendances** | **Trivy** | failles connues (CVE) dans les **JAR construits**, analysés hors ligne, et dans `package-lock.json` |
| 9 | Images Docker | Docker Compose | construction des 8 images avec `--pull` |
| 10 | **SCA images** | **Trivy** | CVE des paquets système et bibliothèques de chaque image |
| 11 | **DAST** | **OWASP ZAP** | attaque passive de la pile complète démarrée (en-têtes, cookies, fuites…) |
| 12 | Archive | Jenkins | rapports conservés, pile de test arrêtée, secrets et clés supprimés |

Pour l'étape DAST, `ci/gen-test-env.sh` génère des secrets jetables et des clés JWT. `ci/docker-compose.dast.yml` démarre la pile **sans aucun port publié**, et ZAP la scanne depuis le réseau interne. `ci/zap-rules.tsv` liste les avertissements volontairement ignorés, chacun avec sa justification.

### 14.3 Les résultats obtenus

- Premier build complet : **5 CRITICAL et 84 HIGH**.
- Après corrections : nginx et paquets mis à jour, `lz4-java` et `snappy-java` forcés, en-têtes COOP/COEP/CORP, `robots.txt`… Le résultat est **0 CRITICAL, 0 HIGH**, 0 faille dans les dépendances et 0 échec ZAP.
- Chaque image reconstruite depuis est repassée dans Trivy avant d'être envoyée sur AWS.

Le détail est dans `docs/securite/RAPPORT-VULNERABILITES.md`.

### 14.4 Les tests automatiques

Le dépôt contient environ **480 tests** :

| Suite | Tests |
|---|---|
| identity | 81 |
| core-banking | 69 |
| payment | 48 |
| frontend | 65 |
| gateway, notification, coach, release | le reste |

Les tests de sécurité vérifient notamment :

- refus sans jeton et avec un mauvais rôle ;
- en-têtes d'identité usurpés ignorés ;
- un client ne peut pas lire les données d'un autre ;
- règle KYC ;
- idempotence ;
- chiffrement KYC (altération, mauvaise clé) ;
- limite de débit ;
- contrôles des APK.

---

## 15. Déploiement sur AWS

### 15.1 Vue d'ensemble

```mermaid
flowchart LR
    Dev[Poste développeur] -- docker push --> ECR[(Amazon ECR<br/>9 dépôts neobank/*)]
    Dev -- deploy.sh via SSM --> EC2
    subgraph EC2["EC2 m7i-flex.large (Ubuntu 24.04)"]
        K3S[K3s v1.37.3<br/>Traefik, local-path]
        VOL[(EBS 20 Go chiffré<br/>/mnt/neobank-data)]
    end
    ECR -- rôle IAM de l'instance --> K3S
    EIP[Elastic IP fixe<br/>46.137.25.37] --- EC2
    DNS[DuckDNS<br/>tadbir-bank.duckdns.org] -. pointe vers .-> EIP
    LE[Let's Encrypt] -. certificat .-> K3S
    Users[Utilisateurs] -- HTTPS 443 --> EC2
```

**Pourquoi ces choix :**

| Choix | Raison |
|---|---|
| **Un seul serveur EC2** | budget étudiant (crédits AWS) ; un cluster managé EKS coûte environ 73 $/mois pour le seul plan de contrôle |
| **K3s** | Kubernetes complet mais léger, adapté à 8 Go de mémoire. Mêmes manifests que sur un vrai cluster. |
| **Traefik** | intégré à K3s. ingress-nginx n'est plus maintenu depuis mars 2026. Gère Let's Encrypt seul. |
| **SSM au lieu de SSH** | **aucun port d'administration ouvert**. L'accès passe par l'API AWS, quelle que soit l'IP de l'opérateur. |
| **Elastic IP** (ajoutée le 15/12/2026) | l'adresse ne change plus au redémarrage : le domaine reste valide sans script de mise à jour. Coût : ~3,65 $/mois, même serveur arrêté. |
| **Monitoring dans le cluster** | Prometheus, Alertmanager et Grafana légers (~350 Mio au total) plutôt qu'un service payant (CloudWatch, Grafana Cloud) |
| **ECR + rôle IAM** | images privées. Le serveur les télécharge avec son rôle, sans mot de passe stocké. |

### 15.2 L'infrastructure en code : Terraform

Tout est décrit dans `infra/terraform/`, en trois couches indépendantes, chacune avec un état local hors de Git :

**`stage1/` : le serveur**

| Ressource | Détail |
|---|---|
| Security group `neobank-app-host` | entrées **80 et 443 seulement**, depuis Internet. Aucun port 22, 6443 (API Kubernetes) ou 10250 (kubelet). |
| Paire de clés ed25519 | utilisable à travers SSM |
| Rôle IAM + profil d'instance | `AmazonSSMManagedInstanceCore` (agent SSM) + politique `neobank-ecr-pull-only` (lecture ECR seulement, aucun envoi) |
| Elastic IP `46.137.25.37` | associée au serveur ; **`prevent_destroy`** : Terraform refuse de la libérer |
| EC2 `i-0c8cdfd659693b01a` | **m7i-flex.large** (2 vCPU, 8 Gio), Ubuntu 24.04, eu-west-1a, disque de 30 Go gp3 **chiffré**, **IMDSv2 obligatoire avec 1 saut** : les pods ne peuvent pas lire les identifiants du rôle |
| Script de premier démarrage | 4 Go de swap, mises à jour, Docker, AWS CLI |

**`stage2/` : les données et les images**

| Ressource | Détail |
|---|---|
| Volume EBS `neobank-data` | 20 Go gp3 **chiffré**, monté sur `/mnt/neobank-data`. **`prevent_destroy`** : Terraform refuse de le supprimer. Il survit à la recréation du serveur. |
| Dépôts ECR `neobank/*` (dont `neobank/grafana`) | **IMMUTABLE** (une étiquette = toujours la même image), scan à l'envoi, chiffrement AES256, nettoyage automatique (images sans étiquette supprimées après 7 jours, 10 versions gardées) |

**`budget/` : l'alerte de coûts**

Budget AWS `neobank-mensuel` de **20 USD par mois**, avec trois alertes par email : 50 % dépensés, 100 % dépensés, 100 % prévus en fin de mois. L'adresse email est dans un `terraform.tfvars` non versionné.

### 15.3 L'installation de K3s

Script `infra/k3s/install-k3s.sh`, exécuté via SSM. On peut le relancer sans risque.

| Réglage | Raison |
|---|---|
| Version figée v1.37.3+k3s1 | installation reproductible |
| Stockage `local-path` sur `/mnt/neobank-data/k3s-storage` | les volumes persistants sont sur le disque EBS de données |
| `ecr-credential-provider` (somme SHA-256 vérifiée) | kubelet obtient les jetons ECR avec le rôle IAM, renouvelés automatiquement |
| Mémoire réservée au système (512 Mio) et à Kubernetes (768 Mio), éviction sous 300 Mio | le serveur reste stable si une application consomme trop |
| `secrets-encryption: true` | **Secrets Kubernetes chiffrés au repos** |
| kubeconfig en `0600` | accès au cluster réservé à root |

### 15.4 Les manifests Kubernetes (`k8s/`)

| Fichier | Contenu |
|---|---|
| `00-namespace.yaml` | namespace `neobank`, niveau de sécurité des pods « baseline » imposé, « restricted » en avertissement |
| `10-postgres.yaml` | PostgreSQL 16, volume de 5 Go, script de création des 6 bases |
| `11-redis.yaml` | Redis, sans persistance (simples compteurs) |
| `12-kafka.yaml` | Kafka 3.8 en mode KRaft (sans ZooKeeper), volume de 5 Go |
| `20-…` à `26-…` | les 7 services Java : Deployment + Service, mêmes variables que Docker Compose, secrets lus dans les Secrets |
| `30-frontend.yaml` | nginx + **Ingress Traefik** (seule entrée publique) + Middleware HSTS |
| `40-network-policies.yaml` | pare-feu interne (section 15.8) |
| `50-postgres-backup.yaml` | sauvegarde nocturne (section 15.10) |
| `cluster/traefik-config.yaml` | configuration de Traefik : HTTPS, Let's Encrypt, IP réelle |
| `kustomization.yaml` | liste des fichiers et des images. `ECR_REGISTRY` et `IMAGE_TAG` sont remplacés au déploiement : aucun numéro de compte AWS dans Git. |
| `create-secrets.sh` | génère les Secrets **sur le serveur** |
| `set-groq-key.sh` | remplace la clé Groq sans l'afficher |
| `deploy.sh` | déploie une version depuis le poste |

**Chaque pod applicatif** :

- utilisateur non root, système de fichiers en **lecture seule**, `/tmp` en mémoire limitée à 64 Mo ;
- **toutes les capacités Linux retirées**, aucune élévation de privilèges, profil seccomp `RuntimeDefault` ;
- aucun jeton de compte de service Kubernetes monté ;
- mémoire : 384 Mio demandés, 640 Mio au maximum par service Java ;
- sondes :
  - `startupProbe` : jusqu'à 5 min, car les JVM démarrent ensemble sur 2 vCPU ;
  - `readinessProbe` : le pod reçoit du trafic seulement s'il est prêt ;
  - `livenessProbe` : redémarrage automatique s'il se bloque.

Au repos, la pile consomme environ **3,9 Gio sur 7,6**.

### 15.5 Le chemin d'une requête en production

```
Utilisateur ──HTTPS:443──► Traefik (certificat Let's Encrypt, HSTS)
                             │  Ingress : hôte tadbir-bank.duckdns.org uniquement
                             ▼
                           nginx (frontend) ── fichiers du site
                             │  /api/** relayé
                             ▼
                           api-gateway ── JWT, rôles, débit, circuits
                             │
                             ▼
                           service concerné ── PostgreSQL / Kafka
```

- Traefik a `externalTrafficPolicy: Local`, pour conserver la **vraie IP du visiteur**, indispensable à la limite de débit par IP.
- `http://` est redirigé de façon permanente (301) vers `https://`.
- Un accès par l'adresse IP directe ne sert rien (404) : seul le nom de domaine est servi.

### 15.6 Les secrets

`k8s/create-secrets.sh` s'exécute **sur le serveur** à chaque déploiement. Il **ne remplace jamais** un Secret existant, sinon les mots de passe ne correspondraient plus aux bases déjà créées.

| Secret | Contenu |
|---|---|
| `neobank-secrets` | mots de passe aléatoires des 6 bases et du superutilisateur PostgreSQL, comptes techniques de Core Banking, clé TOTP, admin initial (`admin@neobank.ma` + mot de passe aléatoire), clé Groq |
| `neobank-jwt-keys` | paire RSA **3072 bits** de signature des JWT |
| `neobank-kyc-keys` | clés AES-256 et HMAC des données KYC |

Pourquoi les générer sur le serveur : **aucun secret ne passe par Git, par le poste ou par les journaux AWS**. Les Secrets sont chiffrés au repos par K3s. Pour lire une valeur, il faut une session SSM avec les droits root. Exemple pour le mot de passe administrateur :

```bash
sudo k3s kubectl -n neobank get secret neobank-secrets -o jsonpath='{.data.INITIAL_ADMIN_PASSWORD}' | base64 -d; echo
```

### 15.7 HTTPS et nom de domaine

| Élément | Fonctionnement |
|---|---|
| **DuckDNS** | domaine gratuit `tadbir-bank.duckdns.org`, qui pointe vers l'Elastic IP (réglée une fois sur duckdns.org). Avant l'Elastic IP, `infra/duckdns/setup-duckdns.sh` installait sur le serveur un timer systemd qui, **au démarrage puis toutes les 10 min**, lit l'IP publique dans les métadonnées de l'instance (IMDSv2) et met à jour DuckDNS. Le token est saisi sans écho et stocké dans `/etc/duckdns/token` (root, 0600). |
| **Let's Encrypt** | Traefik obtient et **renouvelle seul** le certificat, par le défi **HTTP-01** sur le port 80. Le certificat est stocké sur un volume persistant (`/data/acme.json`), pour ne pas en redemander un à chaque redémarrage. |
| **TLS** | versions 1.2 et 1.3 acceptées, 1.1 refusée |
| **HSTS** | Middleware Traefik `hsts` : 1 an, sous-domaines inclus |

### 15.8 Le pare-feu interne (NetworkPolicies)

Règle de base : **tout trafic entrant est refusé** (`default-deny-ingress`). Seuls les flux suivants sont ensuite ouverts :

| Destination | Sources autorisées |
|---|---|
| frontend | Traefik |
| api-gateway | frontend |
| identity | gateway, services backend (JWKS, statut KYC) |
| core-banking | gateway, payment, coach |
| payment, notification, coach, release | gateway |
| postgres | services backend, job de sauvegarde |
| kafka | identity, payment, notification |
| redis | gateway |

Vérifié en production : un pod non autorisé ne peut joindre ni PostgreSQL, ni Kafka, ni Identity, ni le frontend. Un attaquant qui prendrait le contrôle d'un service ne pourrait donc pas atteindre directement les autres.

### 15.9 Le déploiement d'une version : `deploy.sh`

```mermaid
sequenceDiagram
    participant Dev as Poste
    participant ECR
    participant SSM as AWS SSM
    participant EC2 as Serveur (K3s)
    Dev->>Dev: docker build --pull, Trivy (0 HIGH/CRITICAL)
    Dev->>ECR: docker push neobank/<service>:<commit>
    Dev->>ECR: deploy.sh vérifie que les 8 images existent avec cette étiquette
    Dev->>SSM: envoie les manifests (archive) + commandes
    SSM->>EC2: remplace ECR_REGISTRY et IMAGE_TAG
    EC2->>EC2: applique la config Traefik
    EC2->>EC2: create-secrets.sh (crée seulement ce qui manque)
    EC2->>EC2: kubectl apply -k . (migrations Flyway au démarrage des pods)
    EC2->>ECR: télécharge les images (rôle IAM)
    EC2->>EC2: attend chaque rollout (600 s max)
    SSM-->>Dev: état des pods
```

- **L'étiquette est le SHA du commit** (par exemple `dc628a8`). On sait toujours exactement quel code tourne.
- Les dépôts ECR sont immuables. Quand une image n'a pas changé, on lui ajoute la nouvelle étiquette sans la reconstruire (`docker buildx imagetools create`). Son empreinte reste identique.
- Les mises à jour se font en **rolling update** : l'ancien pod continue de servir tant que le nouveau n'est pas prêt.
- **Revenir en arrière** : `k8s/deploy.sh <ancien commit>`. Les anciennes images sont toujours dans ECR.

### 15.10 Les sauvegardes

| Élément | Détail |
|---|---|
| CronJob `postgres-backup` | **chaque nuit à 02:00 UTC** : `pg_dumpall` compressé, sur un volume de 2 Go dédié. **7 jours** conservés. |
| Contrôles | `pipefail` : un échec de `pg_dumpall` fait échouer la tâche. L'archive doit être lisible et se terminer par « database cluster dump complete ». |
| Copie sur le poste | `infra/backup/fetch-latest-backup.sh` rapatrie la dernière sauvegarde dans `~/neobank-backups` (droits 700/600), par SSH à travers SSM |
| Restauration testée | dans un PostgreSQL jetable : les 6 bases sont recréées avec leurs données |

Commandes :

```bash
# sauvegarde immédiate (session SSM)
sudo k3s kubectl -n neobank create job backup-$(date +%s) --from=cronjob/postgres-backup
# copie sur le poste
infra/backup/fetch-latest-backup.sh
# restauration sur une base vide
gzip -dc neobank-AAAAMMJJ-HHMMSS.sql.gz | psql -U postgres -d postgres
```

> Les fichiers KYC (volume `identity-uploads`) et les APK ne font pas partie de cette sauvegarde. Les fichiers KYC sont chiffrés ; sans les clés `neobank-kyc-keys`, ils sont illisibles. Sauvegarder les clés est donc indispensable.


### 15.11 Le monitoring : Prometheus, Alertmanager, Grafana

**Dossier** : `k8s/monitoring/`, namespace Kubernetes `monitoring`, déployé par `deploy.sh` avec le reste.

```mermaid
flowchart LR
    subgraph neobank
        S[6 services<br/>/actuator/prometheus]
        GW[gateway<br/>:9090/metrics]
    end
    subgraph monitoring
        P[(Prometheus<br/>15 j, 3 Go max)]
        A[Alertmanager]
        G[Grafana<br/>3 tableaux]
        KSM[kube-state-metrics]
        NE[node-exporter]
    end
    T[Traefik] --> P
    K[kubelet / cAdvisor] --> P
    S --> P
    GW --> P
    KSM --> P
    NE --> P
    P -- règles d'alerte --> A -- email --> Mail[(Boîte mail)]
    G -- requêtes --> P
    Admin[Admin, tunnel SSM] --> G
```

**Ce qui est collecté** (toutes les 30 s) :

| Source | Métriques | Pourquoi |
|---|---|---|
| Les 6 services Spring Boot (`/actuator/prometheus`) et le gateway (`:9090/metrics`) | requêtes HTTP par route et code, temps de réponse, tas Java, threads, GC, connexions à la base (HikariCP) | santé et performance de l'application |
| **cAdvisor** (dans le kubelet) | CPU, mémoire, OOM de chaque conteneur | repérer un service qui approche de sa limite mémoire |
| **kube-state-metrics** | état des pods, redémarrages, déploiements, tâches de sauvegarde | savoir si Kubernetes arrive à faire tourner ce qui est demandé |
| **node-exporter** | mémoire, CPU, charge, disques `/` et `/mnt/neobank-data` du serveur | anticiper la saturation du serveur ou du disque de données |
| **Traefik** | trafic entrant par code, **date d'expiration du certificat** | vue depuis l'extérieur, renouvellement HTTPS |

**Les 15 règles d'alerte** (`k8s/monitoring/config/rules.yml`) :

| Groupe | Alerte | Déclenchement |
|---|---|---|
| Disponibilité | `ServiceInjoignable` | un service ne répond plus depuis 2 min |
| | `PodRedemarreEnBoucle` | 3 redémarrages en 15 min |
| | `PodPasPret` | pod en attente ou en échec depuis 10 min |
| | `DeploiementIncomplet` | aucun exemplaire disponible depuis 10 min |
| | `TauxErreurs5xx` | plus de 5 % de réponses 5xx pendant 10 min |
| | `CertificatHttpsExpireBientot` | certificat valable moins de 14 jours |
| Ressources | `ConteneurProcheLimiteMemoire` | plus de 90 % de la limite pendant 10 min |
| | `ConteneurTueParManqueDeMemoire` | conteneur tué (OOMKilled) |
| | `TasJavaSature` | tas Java rempli à plus de 90 % pendant 15 min |
| | `MemoireServeurFaible` | moins de 10 % de mémoire disponible |
| | `DisquePresquePlein` | moins de 15 % d'espace libre sur `/` ou le disque de données |
| | `ProcesseurSature` | CPU à plus de 90 % pendant 15 min |
| Sauvegardes | `SauvegardeEchouee` | une tâche `postgres-backup` a échoué |
| | `PasDeSauvegardeRecente` | aucune sauvegarde réussie depuis 30 h |
| Monitoring | `CibleMonitoringInjoignable` | un composant du monitoring ne répond plus |

**Les tableaux de bord Grafana** :
- **NeoBank : vue d'ensemble** (page d'accueil) : état des 7 services, alertes en cours, redémarrages, requêtes, erreurs 4xx/5xx, temps de réponse, mémoire et CPU par pod, tas Java, connexions à la base, serveur, disques, dernière sauvegarde, expiration du certificat, trafic entrant.
- **JVM (Micrometer)** : détail d'un service Java (choisi en haut de la page).
- **Node Exporter Full** : détail du serveur.

**Sécurité du monitoring** :
- **Grafana n'est pas exposé sur Internet** : pas d'Ingress. Son port (NodePort 30300) n'est pas ouvert dans le groupe de sécurité AWS. On y accède par un **tunnel SSM**, comme pour l'administration du serveur. Il demande en plus un mot de passe (Secret `grafana-admin`, généré sur le serveur). Inscription et accès anonyme désactivés, aucune donnée envoyée à Grafana Labs, aucun plugin téléchargé.
- **Pare-feu interne** : dans `monitoring`, tout est refusé sauf Grafana → Prometheus → Alertmanager et Prometheus → exporters. Dans `neobank`, Prometheus n'atteint que les ports des services, jamais PostgreSQL, Kafka ni Redis. Vérifié : un pod de `neobank` ne peut pas joindre Prometheus.
- **Droits Kubernetes** en lecture seule, limités aux objets utiles.
- **Conteneurs** : non root, lecture seule, capacités retirées. Seul node-exporter lit le système de fichiers de l'hôte, en lecture seule. C'est pour lui que le namespace est au niveau « privileged » (les autres pods respectent « restricted »).
- **Images** analysées par Trivy :
  - Prometheus, node-exporter, kube-state-metrics : 0 vulnérabilité HIGH ou CRITICAL.
  - Grafana : **reconstruit** (`k8s/monitoring/grafana/Dockerfile`, dépôt ECR `neobank/grafana`) avec les paquets Alpine à jour, qui corrige 9 HIGH (openssl, busybox). Restent 2 HIGH dans le code de Tempo (traçage), fonctionnalité non utilisée.
  - Alertmanager : 1 HIGH dans `golang.org/x/net/html` (déni de service), sans correctif publié dans l'image. Service interne, joignable seulement par Prometheus et Grafana.

**Mémoire mesurée** : Prometheus ~60 Mio, Grafana ~220 Mio, les trois autres ~15 Mio chacun.

**Utilisation** :

```bash
# 1. Mot de passe de Grafana (dans une session SSM, s'affiche seulement dans votre terminal)
sudo k3s kubectl -n monitoring get secret grafana-admin -o jsonpath='{.data.password}' | base64 -d; echo

# 2. Tunnel depuis le poste (laisser ouvert), puis ouvrir http://localhost:3300 (utilisateur : admin)
aws ssm start-session --target i-0c8cdfd659693b01a --document-name AWS-StartPortForwardingSession \
  --parameters '{"portNumber":["30300"],"localPortNumber":["3300"]}'

# 3. Recevoir les alertes par email (une fois, dans une session SSM)
sudo bash /root/neobank-k8s/monitoring/set-alert-email.sh   # adresse, serveur SMTP, mot de passe d'application
sudo bash /root/neobank-k8s/monitoring/test-alert.sh        # email de test
```

Sans l'étape 3, les alertes restent visibles dans Grafana (source « alertmanager ») mais ne partent pas par email. Avec Gmail, il faut un **mot de passe d'application** (validation en deux étapes activée), jamais le mot de passe du compte.

---

## 16. La sécurité, couche par couche

| Couche | Mesures |
|---|---|
| **Réseau AWS** | seuls les ports 80 et 443 sont ouverts ; administration par SSM sans port 22 ; IMDSv2 avec 1 saut |
| **Transport** | HTTPS Let's Encrypt, TLS 1.2+, HSTS, redirection HTTP → HTTPS ; l'application mobile refuse le HTTP |
| **Navigateur** | CSP stricte sans `unsafe-inline`, X-Frame-Options, COOP/COEP/CORP, jeton en `sessionStorage` |
| **Entrée de l'API** | gateway unique, limite de débit par IP et par utilisateur, validation de taille et de type, chemins internes bloqués |
| **Identité** | BCrypt, JWT RS256 de 15 min, clé de 3072 bits, algorithmes faibles refusés, rôles inconnus sans droits |
| **Autorisation** | vérification du jeton **dans chaque service**, contrôles de propriété (404 plutôt que 403 pour ne rien révéler), en-têtes d'identité usurpés supprimés |
| **Métier** | KYC obligatoire avant compte et virement ; argent déplacé uniquement par Payments ; idempotence ; grand livre équilibré ; plafonds ; double authentification pour les coffres |
| **Données** | une base par service ; pièces KYC et numéros chiffrés (AES-256-GCM) ; secrets TOTP chiffrés ; disques EBS chiffrés ; Secrets Kubernetes chiffrés au repos |
| **Conteneurs** | non root, lecture seule, capacités retirées, seccomp, pas de jeton de compte de service, images à jour (0 HIGH/CRITICAL) |
| **Réseau interne** | NetworkPolicies : tout refusé sauf les flux nécessaires |
| **Distribution mobile** | APK signé par une clé de confiance (apksig), pas de debug, SHA-256 vérifié par l'application |
| **Chaîne de livraison** | Gitleaks, Semgrep, Trivy (dépendances et images), ZAP ; images immuables étiquetées par commit |
| **Secrets** | jamais dans Git ; générés sur le serveur ; saisis sans écho |
| **Supervision** | Prometheus + 15 règles d'alerte (pannes, redémarrages, mémoire, disque, 5xx, certificat, sauvegardes) ; Grafana sans accès Internet ; alertes par email |
| **Coûts** | alerte budgétaire à 20 USD par mois |

---

## 17. Exploitation au quotidien

### 17.1 Préparation du poste (une fois)

```bash
export AWS_PROFILE=devsecops
export AWS_REGION=eu-west-1
export PATH=$HOME/.local/bin:$PATH     # terraform, session-manager-plugin
```

### 17.2 Démarrer et arrêter le serveur

```bash
infra/app-host.sh status   # état, IP, adresse de l'application
infra/app-host.sh start    # démarre, attend que l'application réponde
infra/app-host.sh stop     # arrête (on ne paie plus le calcul, seulement les disques ~4 $/mois)
```

L'IP reste **46.137.25.37** (Elastic IP) : rien à mettre à jour. Toutes les données sont conservées sur le volume EBS, y compris l'historique du monitoring.

### 17.3 Se connecter au serveur

```bash
aws ssm start-session --target i-0c8cdfd659693b01a
sudo k3s kubectl -n neobank get pods          # état des services
sudo k3s kubectl -n neobank logs deploy/identity-service --tail=50
```

### 17.4 Publier une nouvelle version

1. Committer les changements.
2. Construire et analyser les images modifiées, puis les envoyer dans ECR avec l'étiquette du commit.
3. Ajouter cette étiquette aux images inchangées.
4. Lancer `k8s/deploy.sh <commit>`.
5. Vérifier les pods et faire un test de bout en bout.

### 17.5 Opérations courantes

| Besoin | Commande ou action |
|---|---|
| Mot de passe de l'admin | section 15.6 |
| Changer la clé Groq | `sudo bash /root/neobank-k8s/set-groq-key.sh` |
| Promouvoir un administrateur | `infra/make-admin.sh <email>`, puis reconnexion de la personne |
| Sauvegarde immédiate | section 15.10 |
| Sauvegarder les clés KYC | `sudo k3s kubectl -n neobank get secret neobank-kyc-keys -o jsonpath='{.data}'`, à copier dans un gestionnaire de mots de passe |
| Publier l'APK | Admin > Versions > envoyer, puis Publier |
| Vérifier Terraform | `cd infra/terraform/stage1 && terraform plan` (doit afficher « No changes ») |

### 17.6 Coûts

| Élément | Serveur allumé | Serveur arrêté |
|---|---|---|
| EC2 m7i-flex.large | à l'heure | 0 |
| Elastic IP | ~0,005 $/h | ~0,005 $/h (~3,65 $/mois) |
| Disques (30 + 20 Go) | ~4 $/mois | ~4 $/mois |
| **Total serveur arrêté** | | **~7,6 $/mois** |
| ECR | quelques centimes par Go | idem |

Une alerte email part à 50 % et à 100 % du budget de 20 $.

---

## 18. Limites connues et pistes

| Sujet | Situation | Piste |
|---|---|---|
| SEPA et instantané | simulés (`SimulatedBank`) | intégration avec un réseau interbancaire réel |
| Change de devises | non géré (`409 CURRENCY_MISMATCH`) | service de change, ou contrôle préalable dans le formulaire |
| Kafka sans *outbox* | une notification peut être perdue si Kafka est en panne | motif *transactional outbox* |
| Statut KYC dans le JWT | pris en compte à la reconnexion (15 min au plus) | jetons plus courts, ou vérification en ligne |
| Un seul serveur | pas de haute disponibilité ; pas de load balancer (inutile avec un seul nœud) | plusieurs nœuds K3s derrière un NLB, ou EKS |
| Monitoring | pas de métriques PostgreSQL ni Kafka ; pas de trafic réseau de l'hôte ; pas de traces distribuées | postgres-exporter, kafka-exporter, OpenTelemetry |
| Sauvegardes | base seulement, sur le même volume, avec une copie manuelle sur le poste | copie automatique chiffrée vers S3, incluant les fichiers KYC |
| Identifiants AWS | compte root utilisé | utilisateur IAM dédié avec droits minimaux |
| Ouverture de compte | manuelle par l'administrateur | ouverture automatique après validation du KYC |
| Jeton du site | `sessionStorage` (exposé en cas de XSS, atténué par la CSP stricte) | cookie `HttpOnly` + protection CSRF |

---

## 19. Glossaire

| Terme | Définition |
|---|---|
| **API Gateway** | point d'entrée unique qui reçoit toutes les requêtes et les transmet au bon service |
| **JWT** | *JSON Web Token* : jeton signé qui prouve l'identité de l'utilisateur et contient son rôle |
| **RS256 / JWKS** | signature par clé RSA privée, vérifiée avec la clé publique publiée au format JWKS |
| **KYC** | *Know Your Customer* : vérification obligatoire de l'identité d'un client bancaire |
| **IBAN** | identifiant international d'un compte bancaire |
| **SEPA** | espace européen de virements en euros (règlement en différé) |
| **Idempotence** | propriété d'une opération qui, répétée, produit le même effet qu'une seule fois |
| **Grand livre en partie double** | comptabilité où chaque mouvement est un débit et un crédit de même montant |
| **Kafka** | système de messagerie : les services publient des événements que d'autres consomment |
| **Circuit breaker** | coupe-circuit qui arrête d'appeler un service en panne pendant un moment |
| **AES-256-GCM** | chiffrement symétrique moderne qui garantit confidentialité et intégrité |
| **HMAC** | empreinte calculée avec une clé secrète : comparable, mais impossible à recalculer sans la clé |
| **TOTP / SCA** | code à 6 chiffres qui change toutes les 30 s / authentification forte exigée pour les opérations sensibles |
| **Kubernetes / K3s** | orchestrateur de conteneurs / sa distribution légère |
| **Pod, Deployment, Service, Ingress** | conteneur(s) en cours d'exécution, gestion des versions, adresse interne stable, entrée HTTP(S) publique |
| **NetworkPolicy** | règle de pare-feu entre pods |
| **Terraform** | outil qui décrit l'infrastructure en code et la crée à l'identique |
| **ECR** | registre privé d'images Docker d'AWS |
| **SSM** | service AWS d'administration à distance sans port SSH ouvert |
| **SAST / SCA / DAST** | analyse du code source / des dépendances / de l'application en fonctionnement |
| **APK** | fichier d'installation d'une application Android |
| **apksig** | bibliothèque officielle d'Android qui vérifie la signature d'un APK |
