# ETAPES — Corriger le projet pour qu'il fonctionne de façon cohérente en conteneurs

> Complément de `INTEGRATION.md` (qui liste les problèmes). Ici : **quoi corriger, dans quel ordre, et comment**.
> Cible : tous les microservices tournent dans des **conteneurs Docker** sur un **même réseau**, et seul le **gateway** est accessible de l'extérieur.

---

## Principe à garder en tête (conteneurs)

- Chaque conteneur a **son propre espace de ports**. Deux services peuvent écouter sur 8080 sans conflit, **tant qu'on ne publie pas** leurs ports sur la machine. Les conflits listés dans `INTEGRATION.md` (8080, 8085, 5432) viennent uniquement des `ports:` publiés.
- Entre conteneurs, on s'appelle par **nom DNS du service + port interne** : `http://core-banking-service:8082`. **Jamais** `localhost` (= le conteneur lui-même), **jamais** `host.docker.internal` (= sortir du réseau Docker).
- **Un seul port publié** : `8080` du gateway. Tous les autres services sont joignables **uniquement** par le gateway. C'est aussi ce qui protège Payments et Notification, qui font confiance à l'en-tête `X-User-Id`.

Ordre des étapes : **0 → 9**. Chaque étape se termine par un test. Ne passez pas à la suivante tant que le test échoue.

## Avancement (mis à jour le 2026-12-02)

| Étape | Sujet | État | Tests automatiques | Reste à faire |
|---|---|---|---|---|
| 0 | Nettoyage, renommage, dépôt Git unique | ✅ | — | **Vous** : révoquer la clé Groq, décider du sort des pièces KYC, vider `_a_supprimer/`, premier commit |
| 1 | `CONTRAT.md` | ✅ | — | — |
| 2 | `docker-compose.yml` racine, ports | ✅ | — | Premier `docker compose up` (Docker absent de ce poste) |
| 3 | JWT aligné (Identity, gateway, Coach) | ✅ | gateway 36/36, Coach 21/21, Identity 7/7 | — (`SecurityAuthorizationTest` passé avec PostgreSQL) |
| 4 | Gateway (routes, sécurité, dashboard) | ✅ | gateway 134/134 | `RateLimitIntegrationTests` (Redis requis, tourne en CI) ; scripts `api-gateway/tools/` ✅ (9) |
| 5 | Core Banking : JWT + propriété | ✅ | Core Banking 48/48 (53 après l’étape 6) | Swagger Bearer ✅ (9) |
| 6 | Payments via Core Banking | ✅ | Payments 25/25, Core Banking 53/53 | README de Payments ✅ (9) |
| 7 | Producteurs Kafka, JWT dans Notification | ✅ | Identity 40/40, Payments 33/33, Notification 5/5 | point ouvert n°2 (compte créé à l’inscription) |
| 8 | Endpoint `inflows` pour le Coach | ✅ | Core Banking 57/57, Coach 57/57 (hors base) | — |
| 9 | Harmonisation | ✅ | Boot 4.1.2 partout ; tests : Identity 60/60, Core Banking 60/60, Payments 40/40, Coach 61/61, Notification 6/6, gateway 134/134 ; recette gateway E2E 25/25 | `docker compose up` à faire sur un poste avec Docker ; points ouverts n°2 et n°5 |

**Test de bout en bout en local, sans Docker (2026-12-02)** : les 6 services, Kafka 4.4 et PostgreSQL lancés avec `infra/local/start-local.ps1`, puis tout `TESTS-FONCTIONNELS.md` déroulé : **37/37 contrôles réussis**, deux fois (premier démarrage et redémarrage). Le parcours inscription → connexion → compte → virement → solde → notification → coach → dashboard fonctionne en passant uniquement par le gateway. Reste à rejouer ce test avec `docker compose up` (réseau Docker, healthchecks, Redis).

**Tests avec PostgreSQL (2026-12-02)** : tous lancés sur une base PostgreSQL de test temporaire (port 5433, détruite ensuite). Identity 59/59, Core Banking 60/60, Payments 34/34, Coach 61/61, Notification 6/6. Les migrations Flyway de chaque service passent sur une base vide (dont V6 de Payments). Trois tests réparés au passage : `TransferIntegrationTest` de Core Banking (propriétés de test qui se référençaient elles-mêmes, et numéros de compte de 43 caractères pour une colonne de 34), `ExpensiveOperationRateLimitTest` du Coach (étape 8). Restent non lancés : `RateLimitIntegrationTests` du gateway (Redis requis) et le démarrage de bout en bout avec `docker compose up`.

---

## Étape 0 — Nettoyage et sécurité (avant tout)

> ✅ Fait (points 3 à 5). Rien n'a été effacé : `-Method`, les `target/`, les `.idea/` et les `.git` d'Identity et du Coach ont été **déplacés** dans `_a_supprimer/` (ignoré par Git), à vider quand vous voulez. Dossiers renommés comme ci-dessous. Dépôt Git unique initialisé à la racine (branche `main`), **sans commit**. `.gitignore` racine : `.env`, `infra/keys/`, `uploads/`, `target/`, `.idea/`, `_a_supprimer/`. **Restent pour vous** : point 1 (révoquer la clé Groq) et point 2 (pièces KYC de `identity-service/uploads/kyc/`, ignorées par Git mais toujours sur le disque).

1. **Révoquer la clé Groq** présente dans `financial-coach-service/.env`, en générer une nouvelle, et ne la mettre que dans le `.env` racine (étape 2), jamais dans un fichier versionné.
2. Supprimer les pièces KYC de test : `identity-service/uploads/kyc/*`. Ajouter `uploads/` au `.gitignore` d'identity.
3. Supprimer le fichier parasite `identity-service/-Method`, les dossiers `target/`, et les `.idea/` imbriqués (`identity-service/.idea`, `financial-coach-service/.idea`, `payments-main/.idea`).
4. (Recommandé) Renommer les dossiers pour qu'ils correspondent aux noms des services :
   ```
   api-gateway-main                → api-gateway
   core_banking-main               → core-banking-service
   financial-coach-service         → financial-coach-service
   identity-service                → identity-service
   notification-service-perso-main → notification-service
   payments-main                   → payment-service
   ```
   La suite de ce document utilise ces **nouveaux noms**. Si vous gardez les anciens, adaptez les `build.context` de l'étape 2.
5. Initialiser **un seul dépôt Git à la racine** (les `.git` d'identity et de coach peuvent être retirés ou conservés comme sous-modules ; choisissez une seule approche).

✅ Test : `git status` à la racine ne montre ni `.env`, ni `uploads/`, ni `target/`.

---

## Étape 1 — Figer le contrat commun

Créer `CONTRAT.md` à la racine avec ce tableau. **Toutes les étapes suivantes l'appliquent.**

> ✅ Fait : `CONTRAT.md` existe à la racine et va plus loin que les tableaux ci-dessous (liste complète des routes, appels entre services, formats de données, erreurs, variables par service, points ouverts). En cas de différence, c'est `CONTRAT.md` qui fait foi.

### 1.1 Services, DNS et ports internes

| Service | Nom DNS (Compose) | Port interne | Base de données | Publié sur l'hôte |
|---|---|---|---|---|
| Gateway | `api-gateway` | 8080 | — (Redis) | **oui : 8080** |
| Identity | `identity-service` | 8081 | `identity_db` | non |
| Core Banking | `core-banking-service` | 8082 | `core_banking` | non |
| Payments | `payment-service` | 8083 | `payments` | non |
| Notification | `notification-service` | 8084 | `notification_db` | non |
| Financial Coach | `financial-coach-service` | 8086 | `coach_db` | non |
| PostgreSQL | `postgres` | 5432 | — | non |
| Kafka | `kafka` | 9092 | — | non |
| Redis | `redis` | 6379 | — | non |

> Les ports sont tous différents même si ce n'est pas obligatoire en conteneur : on lit tout de suite à quel service correspond une URL, et on peut lancer un service hors Docker sans conflit.

### 1.2 JWT (émis par Identity, vérifié partout)

| Élément | Valeur |
|---|---|
| Algorithme | RS256 |
| `iss` | `identity-service` |
| `aud` | `neobank-api` (une audience commune, au lieu de `financial-coach-service`) |
| `sub` | email (informatif seulement) |
| `userId` | **UUID de l'utilisateur : c'est LA clé d'identité dans tous les services** |
| `role` | `ROLE_USER` ou `ROLE_ADMIN` |
| JWKS | `http://identity-service:8081/.well-known/jwks.json` |

### 1.3 En-têtes posés par le gateway

| En-tête | Valeur |
|---|---|
| `Authorization` | le JWT, transmis tel quel |
| `X-User-Id` | claim `userId` (UUID) |
| `X-User-Role` | `ROLE_USER` / `ROLE_ADMIN` |
| `X-Trace-Id` | identifiant de requête |

### 1.4 Routes publiques (côté client, via le gateway)

| Préfixe client | Service | Chemin reçu par le service |
|---|---|---|
| `/api/users/**` | identity | `/users/**` |
| `/api/kyc/**` | identity | `/kyc/**` |
| `/.well-known/jwks.json` | identity | identique |
| `/api/accounts/**` | core-banking | `/api/v1/accounts/**` |
| `/api/v2/accounts/**`, `/api/v2/transactions/**`, `/api/v2/ledger/**` | core-banking | identique |
| `/api/payments/**` | payment | `/payments/**` |
| `/api/notifications/**` | notification | `/notifications/**` |
| `/api/v1/coach/**` | financial-coach | identique |
| `/api/dashboard/{accountId}` | gateway (agrégation) | — |

**Règle métier** : les clients ne déplacent de l'argent **que par Payments**. `/api/v2/transfers`, `/deposit`, `/withdraw` de Core Banking ne sont pas accessibles aux clients (ADMIN ou appel interne uniquement).

### 1.5 Événements Kafka

| Topic | Producteur | Corps JSON (clé Kafka = `userId`) |
|---|---|---|
| `user.registered` | identity | `{"userId":"<uuid>","email":"..."}` |
| `payment.completed` | payment | `{"paymentId":"<uuid>","userId":"<uuid>","status":"COMPLETED"}` |
| `payment.failed` | payment | `{"paymentId":"<uuid>","userId":"<uuid>","reason":"..."}` |

Les topics `card.*`, `fraud.*`, `loan.*`, `notification.requested` restent écoutés mais n'ont pas encore de producteur (à documenter comme tels).

✅ Test : l'équipe valide le contrat. Plus aucun port, chemin ou nom de claim ne doit être choisi ailleurs que dans ce fichier.

---

## Étape 2 — Un seul `docker-compose.yml` à la racine

> ✅ Fait. Fichiers créés : `docker-compose.yml`, `.env.example`, `.env` (mots de passe aléatoires, non versionné), `.gitattributes`, `infra/postgres/init.sh`, `infra/generate-keys.sh`, `infra/keys/` (clés générées, non versionnées). Ports alignés dans les `application.yml`, les Dockerfiles et le test `RoutesConfigTests` du gateway. Compose par service : plus de conflit de ports (gateway sans copie d'identity, notification sans 5432, payments sur 8083, coach sur 8086). **Pas encore testé avec Docker** (Docker absent du poste au moment de l'écriture).

### 2.1 Initialisation de PostgreSQL : `infra/postgres/init.sh`

Une instance PostgreSQL, **une base et un utilisateur par service** (chaque service reste isolé de la base des autres). Le script est exécuté une seule fois, au premier démarrage (volume `pgdata` vide) :

```bash
#!/bin/sh
set -e
create() {  # $1 = utilisateur, $2 = base, $3 = mot de passe
  psql -v ON_ERROR_STOP=1 -U postgres -c "CREATE USER $1 WITH PASSWORD '$3';"
  psql -v ON_ERROR_STOP=1 -U postgres -c "CREATE DATABASE $2 OWNER $1;"
}
create identity identity_db     "$IDENTITY_DB_PASSWORD"
create banking  core_banking    "$BANKING_DB_PASSWORD"
create payments payments        "$PAYMENTS_DB_PASSWORD"
create notif    notification_db "$NOTIF_DB_PASSWORD"
create coach    coach_db        "$COACH_DB_PASSWORD"
```
Il faut donc passer ces 5 variables au conteneur `postgres` (voir 2.4). Enregistrer le fichier avec des fins de ligne **LF** (pas CRLF Windows), sinon il échoue dans le conteneur. Si vous changez le script après un premier démarrage : `docker compose down -v` pour repartir d'un volume vide.

### 2.2 Clés RSA d'Identity : `infra/keys/`

Sans clés fixes, Identity génère une clé **éphémère** à chaque redémarrage du conteneur. Les tokens déjà émis deviennent invalides, et le gateway garde l'ancienne clé en cache sous le même `kid`, donc plus aucun token ne passe.

```bash
mkdir -p infra/keys
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out infra/keys/jwt-private.pem   # PKCS#8, attendu par JwtKeyProvider
openssl pkey -in infra/keys/jwt-private.pem -pubout -out infra/keys/jwt-public.pem             # X.509
```
Ajouter `infra/keys/` au `.gitignore`.

### 2.3 `.env` racine (non versionné) et `.env.example` (versionné, valeurs vides)

```dotenv
POSTGRES_PASSWORD=
IDENTITY_DB_PASSWORD=
BANKING_DB_PASSWORD=
PAYMENTS_DB_PASSWORD=
NOTIF_DB_PASSWORD=
COACH_DB_PASSWORD=
BANKING_ADMIN_PASSWORD=
BANKING_OPERATOR_PASSWORD=
GROQ_API_KEY=
```

### 2.4 `docker-compose.yml` racine

```yaml
name: neobank

x-jwt: &jwt
  JWKS_URI: http://identity-service:8081/.well-known/jwks.json
  JWT_ISSUER: identity-service
  JWT_AUDIENCE: neobank-api

services:
  postgres:
    image: postgres:16-alpine
    environment:
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD:?}
      IDENTITY_DB_PASSWORD: ${IDENTITY_DB_PASSWORD:?}
      BANKING_DB_PASSWORD: ${BANKING_DB_PASSWORD:?}
      PAYMENTS_DB_PASSWORD: ${PAYMENTS_DB_PASSWORD:?}
      NOTIF_DB_PASSWORD: ${NOTIF_DB_PASSWORD:?}
      COACH_DB_PASSWORD: ${COACH_DB_PASSWORD:?}
    volumes:
      - pgdata:/var/lib/postgresql/data
      - ./infra/postgres:/docker-entrypoint-initdb.d:ro
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres"]
      interval: 5s
      retries: 10
    networks: [backend]

  redis:
    image: redis:7-alpine
    healthcheck: { test: ["CMD", "redis-cli", "ping"], interval: 5s, retries: 5 }
    networks: [backend]

  kafka:
    image: apache/kafka:3.8.0
    environment:
      KAFKA_NODE_ID: 1
      KAFKA_PROCESS_ROLES: broker,controller
      KAFKA_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
      KAFKA_LISTENERS: INTERNAL://0.0.0.0:9092,CONTROLLER://0.0.0.0:9093
      KAFKA_ADVERTISED_LISTENERS: INTERNAL://kafka:9092
      KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: CONTROLLER:PLAINTEXT,INTERNAL:PLAINTEXT
      KAFKA_INTER_BROKER_LISTENER_NAME: INTERNAL
      KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
      KAFKA_AUTO_CREATE_TOPICS_ENABLE: "true"
    networks: [backend]

  identity-service:
    build: ./identity-service
    environment:
      SPRING_PROFILES_ACTIVE: local
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/identity_db
      SPRING_DATASOURCE_USERNAME: identity
      SPRING_DATASOURCE_PASSWORD: ${IDENTITY_DB_PASSWORD:?}
      IDENTITY_JWT_ISSUER: identity-service
      IDENTITY_JWT_AUDIENCE: neobank-api
      IDENTITY_JWT_ALLOW_EPHEMERAL_KEYS: "false"
      IDENTITY_JWT_PRIVATE_KEY_LOCATION: file:/run/keys/jwt-private.pem
      IDENTITY_JWT_PUBLIC_KEY_LOCATION: file:/run/keys/jwt-public.pem
      IDENTITY_KYC_STORAGE_ROOT: /app/uploads/kyc
      SPRING_KAFKA_BOOTSTRAP_SERVERS: kafka:9092            # étape 7
    volumes:
      - ./infra/keys:/run/keys:ro
      - kyc_data:/app/uploads
    depends_on:
      postgres: { condition: service_healthy }
      kafka: { condition: service_started }
    networks: [backend]

  core-banking-service:
    build: ./core-banking-service
    environment:
      <<: *jwt
      PORT: "8082"
      DB_URL: jdbc:postgresql://postgres:5432/core_banking
      DB_USERNAME: banking
      DB_PASSWORD: ${BANKING_DB_PASSWORD:?}
      BANKING_ADMIN_PASSWORD: ${BANKING_ADMIN_PASSWORD:?}
      BANKING_OPERATOR_PASSWORD: ${BANKING_OPERATOR_PASSWORD:?}
    depends_on:
      postgres: { condition: service_healthy }
    networks: [backend]

  payment-service:
    build: ./payment-service
    environment:
      <<: *jwt
      SERVER_PORT: "8083"
      DB_URL: jdbc:postgresql://postgres:5432/payments
      DB_USER: payments
      DB_PASSWORD: ${PAYMENTS_DB_PASSWORD:?}
      CORE_BANKING_URL: http://core-banking-service:8082      # étape 6
      SPRING_KAFKA_BOOTSTRAP_SERVERS: kafka:9092               # étape 7
    depends_on:
      postgres: { condition: service_healthy }
      kafka: { condition: service_started }
    networks: [backend]

  notification-service:
    build: ./notification-service
    environment:
      <<: *jwt
      DB_URL: jdbc:postgresql://postgres:5432/notification_db
      DB_USER: notif
      DB_PASSWORD: ${NOTIF_DB_PASSWORD:?}
      KAFKA_BOOTSTRAP: kafka:9092
    depends_on:
      postgres: { condition: service_healthy }
      kafka: { condition: service_started }
    networks: [backend]

  financial-coach-service:
    build: ./financial-coach-service
    environment:
      <<: *jwt
      SERVER_PORT: "8086"
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/coach_db
      SPRING_DATASOURCE_USERNAME: coach
      SPRING_DATASOURCE_PASSWORD: ${COACH_DB_PASSWORD:?}
      SERVICES_TRANSACTION_SERVICE_BASE_URL: http://core-banking-service:8082   # étape 8
      GROQ_API_KEY: ${GROQ_API_KEY:-mock-key-for-dev}
      SCA_PROVIDER_ENABLED: "false"
    depends_on:
      postgres: { condition: service_healthy }
    networks: [backend]

  api-gateway:
    build: ./api-gateway
    ports:
      - "8080:8080"                       # LE SEUL port publié
    environment:
      <<: *jwt
      IDENTITY_SERVICE_URL: http://identity-service:8081
      CORE_BANKING_SERVICE_URL: http://core-banking-service:8082
      PAYMENT_SERVICE_URL: http://payment-service:8083
      NOTIFICATION_SERVICE_URL: http://notification-service:8084
      FINANCIAL_COACH_SERVICE_URL: http://financial-coach-service:8086
      REDIS_HOST: redis
      ADMIN_PATHS: /api/accounts,/api/accounts/*/status,/api/accounts/*/deposit,/api/accounts/*/withdraw   # étape 4
    depends_on:
      redis: { condition: service_healthy }
      identity-service: { condition: service_started }
    networks: [backend]

volumes:
  pgdata:
  kyc_data:

networks:
  backend:
    driver: bridge
```

Puis :
- **Supprimer `SPRING_PROFILES_ACTIVE=local`** pour Financial Coach (le profil `local` n'existe pas chez lui) et `dev` pour Payments (pas de profil `dev`).
- Mettre à jour les `EXPOSE` des Dockerfiles : Payments `8083`, Core Banking `8082`, Coach `8086` (documentaire, mais doit rester cohérent).
- Aligner les valeurs par défaut dans les `application.yml` : `core-banking` `PORT:8082`, `payments` `server.port: ${SERVER_PORT:8083}`, coach `server.port: ${SERVER_PORT:8086}`, et dans le gateway les URL par défaut (`localhost:8082` banking, `localhost:8083` payment, `localhost:8086` coach).
- Les `docker-compose.yml` de chaque service peuvent rester pour le développement isolé, mais **retirer tous leurs `ports:` publiés vers 5432 / 8085** et la copie d'`identity-service` dans le Compose du gateway (chemin `C:/Users/lenovo/...`).
- Optionnel : ajouter `spring-boot-starter-actuator` à Core Banking pour pouvoir lui mettre un healthcheck.

✅ Test :
```bash
docker compose up -d --build
docker compose ps                     # tous "running"
curl -s localhost:8080/healthz        # 200
curl -s localhost:8080/.well-known/jwks.json   # JSON avec la clé, toujours la même après "docker compose restart identity-service"
```

---

## Étape 3 — Aligner le JWT (Identity, Gateway, Coach)

> ✅ Fait. Audience `neobank-api` dans Identity (`JwtKeyProperties`, `application.yml`, Compose, Swarm, Jenkinsfiles), le gateway (`application.yml`, Compose, Swarm, `.env.example`) et le Coach (`application.yml` avec valeurs par défaut, `.env`, `.env.example`, Compose, CI GitHub). Émetteur du Coach corrigé : `identity-service`. Le Coach ne lit plus `sub` (l'email) comme identifiant : seul `userId` compte (`JwtPrincipalUtils`). Tests mis à jour et passés : gateway 36/36, Coach 21/21 (JWT, isolation, sécurité), Identity `JwtKeyProviderTest` 7/7. `SecurityAuthorizationTest` d'Identity n'a pas pu tourner (il lui faut PostgreSQL sur `localhost:5432`). Point ouvert ajouté : `CONTRAT.md` §10.5.

1. **Identity** : rien à coder ; l'audience passe à `neobank-api` par variable (étape 2). Vérifier que `role` vaut `ROLE_USER`/`ROLE_ADMIN` et que `userId` est bien présent (c'est déjà le cas dans `JwtService.generateToken`).
2. **Gateway** : `JWT_AUDIENCE=neobank-api` (étape 2). Changer aussi la valeur par défaut dans `application.yml`.
3. **Financial Coach** :
   - `JWT_ISSUER=identity-service` (au lieu de `https://identity.example.test` dans son ancien `.env`) ;
   - `JWT_AUDIENCE=neobank-api` ;
   - donner des valeurs par défaut dans `application.yml` pour ne plus planter au démarrage hors Docker :
     ```yaml
     security:
       jwt:
         issuer: ${JWT_ISSUER:identity-service}
         audience: ${JWT_AUDIENCE:neobank-api}
     ```
4. Mettre à jour `docker-stack.yml` d'identity, du gateway et du coach avec la même audience.

✅ Test :
```bash
curl -s -X POST localhost:8080/api/users/register -H 'Content-Type: application/json' -d '{...}'
TOKEN=$(curl -s -X POST localhost:8080/api/users/login -H 'Content-Type: application/json' -d '{...}' | jq -r .token)
curl -s localhost:8080/api/users/me -H "Authorization: Bearer $TOKEN"          # 200
curl -s localhost:8080/api/v1/coach/profile -H "Authorization: Bearer $TOKEN"  # 200 (et plus 401)
```
> La connexion par `/api/users/login` via le gateway marche depuis l'étape 4 (elle n'était pas publique avant).

---

## Étape 4 — Corriger le Gateway

> ✅ Fait (gateway). Routes : `identity-direct` et `/api/auth/**` supprimés ; `/api/accounts/**` réécrit en `/api/v1/accounts/**` ; nouvelle route `banking-v2` (`/api/v2/accounts/**`, `/api/v2/transactions/**`, `/api/v2/ledger/**`). Sécurité : seules `POST /api/users/register` et `POST /api/users/login` sont publiques ; `/api/v2/transfers/**` et `/api/v1/internal/**` sont refusées à tous ; routes ADMIN par défaut = liste/création de comptes, statut, dépôt, retrait (`application.yml`, Compose, Swarm, `.env.example`). Limitation de débit : la vraie route de connexion `/api/users/login` est maintenant protégée contre le brute force (elle ne l'était pas). Dashboard : identité tirée de `userId`, rôle normalisé, chemins `/api/v1/accounts/{id}/balance` et `/api/v2/accounts/{id}/transactions?page=0&size=5`, 401 si `userId` manque. Tests du gateway : 134/134 (seul `RateLimitIntegrationTests`, qui exige Redis via Docker, n'a pas été lancé). Les scripts manuels `api-gateway/tools/` (E2E, LoadTest, verifier*.ps1, MockServices) utilisent encore les anciennes routes : à reprendre (étape 9).

Fichiers : `config/RoutesConfig.java`, `security/SecurityConfig.java`, `web/DashboardController.java`, `application.yml`.

### 4.1 Routes (`RoutesConfig.java`)
```java
// Core Banking v1 : /api/accounts/** -> /api/v1/accounts/**
.route("banking", r -> r
        .path("/api/accounts", "/api/accounts/**")
        .filters(f -> standardFilters(f, "banking", false)
                .rewritePath("^/api/accounts(?<rest>/.*)?$", "/api/v1/accounts${rest}"))   // code réel
        .uri(services.banking().toString()))
// Core Banking v2 en lecture : chemins identiques (PAS /api/v2/transfers)
.route("banking-v2", r -> r
        .path("/api/v2/accounts/**", "/api/v2/transactions/**", "/api/v2/ledger/**")
        .filters(f -> standardFilters(f, "banking", false))
        .uri(services.banking().toString()))
```
> `standardFilters(...)` retourne déjà un `UriSpec` : appliquez `rewritePath` sur le `GatewayFilterSpec` **avant** l'appel à `standardFilters` (ou ajoutez un paramètre `rewrite` à la méthode).

- Supprimer les routes `identity-direct` (`/users/**`, `/kyc/**`) : un seul préfixe public, `/api/...`.
- Supprimer `/api/auth/**` de la route `identity` (n'existe pas dans Identity).

### 4.2 Sécurité (`SecurityConfig.java`)
```java
exchanges.pathMatchers(HttpMethod.POST, "/api/users/register", "/api/users/login").permitAll();
```
(Aujourd'hui `/api/users/login` **n'est pas public** → impossible de se connecter via le gateway.) Retirer `/api/auth/login`, `/api/auth/refresh`, `/users/register`, `/users/login`.

`INTERNAL_PATHS` : remplacer `debit/credit` (inexistants) par les chemins qu'aucun client ne doit atteindre :
```java
private static final String[] INTERNAL_PATHS = {"/api/v2/transfers/**", "/api/v1/internal/**"};
```
`ADMIN_PATHS` (étape 2) : création/liste de tous les comptes, statut, dépôt, retrait.

### 4.3 Dashboard (`DashboardController.java`)
- Identité : `jwt.getToken().getClaimAsString("userId")` au lieu de `getSubject()` (l'email).
- Rôle : `SecurityConfig.authorityForRole(role)` comme dans `UserHeadersFilter`.
- Chemins :
  ```java
  services.banking() + "/api/v1/accounts/" + accountId + "/balance"
  services.banking() + "/api/v2/accounts/" + accountId + "/transactions?size=5&page=0"
  services.notification() + "/notifications/" + userId
  ```

✅ Test :
```bash
curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/v2/transfers -H "Authorization: Bearer $TOKEN"   # 403
curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/accounts -H "Authorization: Bearer $TOKEN"        # 403 (USER)
```

---

## Étape 5 — Core Banking : accepter le JWT et contrôler la propriété

> ✅ Fait. Core Banking 48/48 tests (31 existants + 17 nouveaux : `AccessControlWebTest`, `JwtRulesTest`) ; `TransferIntegrationTest` n'a pas tourné (PostgreSQL requis). Ce qui suit décrit **ce qui a été codé**.

Avant : Core Banking ne connaissait que HTTP Basic (ADMIN/OPERATOR) et n'importe quel compte authentifié lisait tous les comptes.

1. `pom.xml` : `spring-boot-starter-oauth2-resource-server` et `spring-boot-starter-actuator`.
2. `application.yml` :
   ```yaml
   server:
     port: ${PORT:8082}
     shutdown: graceful
   security:
     jwt:
       jwks-uri: ${JWKS_URI:http://localhost:8081/.well-known/jwks.json}
       issuer: ${JWT_ISSUER:identity-service}
       audience: ${JWT_AUDIENCE:neobank-api}
   management:            # /actuator/health/liveness et /readiness
   ```
3. `config/SecurityConfig.java` : JWT d'Identity (RS256, `iss`, `aud`, rôle `ROLE_USER`/`ROLE_ADMIN`, même conversion que le gateway) **et** HTTP Basic conservé pour les comptes internes ADMIN/OPERATOR (back-office, jamais via le gateway).

   | Route | Qui |
   |---|---|
   | `/actuator/health/**` | public |
   | `PATCH /api/v1/accounts/*/status` | ADMIN |
   | `GET`/`POST /api/v1/accounts`, `POST .../deposit`, `.../withdraw`, `GET /api/v1/transactions` | ADMIN, OPERATOR |
   | tout autre `/api/**` | USER, ADMIN, OPERATOR, **avec contrôle de propriété** pour USER |
   | le reste | refusé |

   Un JWT sans rôle reconnu : 403.
4. **Contrôle de propriété** : `security/AccessGuard.java`, appelé dans les contrôleurs (comptes, soldes, historiques v1/v2, ledger, virements). Un ROLE_USER n'accède qu'aux comptes dont `customerId` = son `userId` ; sinon **404 avec le même message** qu'un compte inexistant. `/customer/{customerId}` exige `customerId = userId`. `GET /api/v2/transactions` exige `accountId` pour un client (400 sinon). Un virement (`POST /api/v2/transfers`) ne peut partir que d'un compte de l'appelant.
5. Nouveaux endpoints : `GET /api/v1/accounts/me` (comptes de l'utilisateur connecté) et `GET /api/v1/accounts/by-number/{iban}` (pour Payments, étape 6, avec contrôle de propriété).
6. Convention de données : `customerId` = `userId` d'Identity ; `accountNumber` = IBAN, **enregistré et cherché en majuscules sans espaces**.
7. Premier ADMIN (point ouvert n°1) : `sh infra/make-admin.sh <email>` passe un utilisateur déjà inscrit en `ROLE_ADMIN` dans `identity_db`, puis il se reconnecte.

✅ Test (à faire une fois Docker disponible) :
```bash
sh infra/make-admin.sh admin@example.com      # après avoir inscrit ce compte, puis se reconnecter -> $ADMIN_TOKEN
curl -s -X POST localhost:8080/api/accounts -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
     -d '{"accountNumber":"FR7630006000011234567890189","customerId":"<userId>","accountType":"CHECKING","currency":"EUR"}'
curl -s localhost:8080/api/accounts/me -H "Authorization: Bearer $TOKEN"                        # ses comptes
curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/accounts/<id-d-un-autre>/balance -H "Authorization: Bearer $TOKEN"   # 404
curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/accounts -H "Authorization: Bearer $TOKEN"                          # 403
```

---

## Étape 6 — Payments : arrêter les soldes en double

> ✅ Fait. Payments 25/25 tests (`CoreBankingClientTest`, `TransferFlowTest`, `SepaSettlementServiceTest`, `PaymentsSecurityTest`, `IbanValidatorTest`) ; `PaymentsApplicationTests` n'a pas tourné (PostgreSQL requis). Core Banking 53/53 (5 nouveaux tests). Ce qui suit décrit **ce qui a été codé**.

Avant : Payments avait **sa propre table `accounts`** et débitait/créditait localement ; les soldes de Core Banking ne bougeaient jamais. Maintenant **Core Banking est la seule source de vérité des soldes**.

**Décision prise pour le point ouvert n°3 (SEPA sortant)** : un compte technique `NEOBANK-SEPA-OUT` dans Core Banking. Un virement SEPA ou instantané = virement Core Banking du compte du client vers ce compte ; l'argent reste dans le grand livre. Alternative écartée : `withdraw`, qui ferait sortir l'argent du grand livre sans trace de sa destination et exige les droits ADMIN.

### 6.1 Core Banking
1. `POST /api/v2/transfers/by-account-number` `{sourceAccountNumber, destinationAccountNumber, amount, description}` : Payments ne connaît que des IBAN et ne peut pas lire le compte d'un autre client pour en obtenir l'UUID. Compte source pas à l'appelant → 404 identique à un compte inexistant.
2. `account/TechnicalAccounts` : crée `NEOBANK-SEPA-OUT` au démarrage (propriétaire `00000000-0000-0000-0000-000000000000`, aucun client ne peut le lire ni le débiter).
3. Compte de service HTTP Basic `payment-service` (`PAYMENT_SERVICE_PASSWORD`, rôle `PAYMENT_SERVICE`) : **uniquement** la route ci-dessus et **uniquement** depuis le compte SEPA sortant. Il sert aux remboursements, faits par un job sans utilisateur, donc sans JWT.

### 6.2 Payments
1. Vérifie lui-même le JWT (`security/SecurityConfig`) ; identité = claim `userId` (`security/Caller`) ; l'en-tête `X-User-Id` est ignoré. `server.shutdown: graceful`.
2. `corebanking/CoreBankingClient` (RestClient, délais 2 s / 5 s) : `by-number` et `by-account-number` avec le **JWT de l'utilisateur** ; remboursement avec le compte de service.
3. `transfer/TransferExecutor`, commun aux trois virements : l'ordre est enregistré `PENDING`, puis Core Banking est appelé avec `Idempotency-Key: payment-<id de l'ordre>`.
   - succès : interne et instantané → `COMPLETED` ; SEPA reste `PENDING` jusqu'au règlement ;
   - refus (404, 409, 400) : rien n'a bougé, l'ordre est supprimé, l'erreur est renvoyée ;
   - Core Banking indisponible : **503**, l'ordre reste `PENDING`. Le client renvoie la même requête avec la même clé ; l'ordre est repris avec la même clé Core Banking, donc jamais deux débits.
4. Règlement SEPA (`SepaSettlementService`) : accepté → `COMPLETED` ; rejeté → remboursement `NEOBANK-SEPA-OUT` → client avec `Idempotency-Key: refund-<id>`, puis `FAILED`. Si le remboursement échoue, l'ordre reste `PENDING` et le job réessaie (au plus un remboursement).
5. Migration `V6__core_banking_balances.sql` : suppression de la table `accounts`, ajout de `transfers.core_banking_transfer_id`. `Account.java` et `AccountRepository.java` déplacés dans `_a_supprimer/payment-service/`.
6. Fonds insuffisants : **409** (au lieu de 422). Les plafonds SEPA / instantané restent en 422.
7. Compose : `PAYMENT_SERVICE_PASSWORD` dans `.env` (généré) et `.env.example`, passé à Core Banking et à Payments (`CORE_BANKING_SERVICE_PASSWORD`) ; `SEPA_OUTGOING_ACCOUNT_NUMBER=NEOBANK-SEPA-OUT` pour les deux.

**Limite connue** : un ordre SEPA resté `PENDING` sans confirmation de débit (Core Banking indisponible, puis le client ne renvoie jamais la requête) n'est repris par personne : le job ne peut pas le relancer, faute de JWT utilisateur. Il apparaît `PENDING` dans l'historique ; un ADMIN peut vérifier dans Core Banking si le virement `payment-<id>` existe.

✅ Test (à faire une fois Docker disponible) :
```bash
curl -s -X POST localhost:8080/api/payments/transfers/internal -H "Authorization: Bearer $TOKEN" \
     -H "Idempotency-Key: $(uuidgen)" -H 'Content-Type: application/json' \
     -d '{"sourceIban":"FR76...","destinationIban":"FR76...","amount":10.00,"reference":"test"}'   # 201 COMPLETED
curl -s localhost:8080/api/accounts/<id>/balance -H "Authorization: Bearer $TOKEN"                    # le solde a baissé de 10
# même requête, même Idempotency-Key : même réponse, solde inchangé
# montant supérieur au solde : 409
```

---

## Étape 7 — Kafka : brancher les producteurs sur Notification

> ✅ Fait. Tests : Identity 40/40 (dont `UserEventsPublisherTest`), Payments 33/33 (8 nouveaux), Notification 5/5. N'ont pas tourné : `PaymentEventListenerIT` de Notification (Testcontainers, donc Docker), `SecurityAuthorizationTest` d'Identity et `PaymentsApplicationTests` (PostgreSQL). Ce qui suit décrit **ce qui a été codé**.

Avant : Notification écoutait `user.registered`, `payment.completed` et `payment.failed`, mais aucun service ne les publiait. Notification faisait aussi confiance aux en-têtes `X-User-Id` / `X-User-Role`.

1. **Identity** (`spring-kafka`) : `UserService.register` publie un événement applicatif `UserRegistered` ; `messaging/UserEventsPublisher` l'envoie sur `user.registered` **après le commit** (`@TransactionalEventListener(AFTER_COMMIT)`), clé = `userId`, valeur `{"userId","email"}`.
2. **Payments** (`spring-boot-starter-kafka`) : `events/PaymentEventsPublisher` envoie `payment.completed` `{paymentId, userId, status}` ou `payment.failed` `{paymentId, userId, reason}`. Publié quand un ordre se termine : virement interne ou instantané terminé, instantané rejeté par la banque destinataire, SEPA réglé ou remboursé (après le commit du règlement). Un SEPA encore en attente ou un virement refusé tout de suite (404, 409) ne publie rien.
3. Producteurs : clé et valeur en `StringSerializer`, `acks: all`, `max.block.ms: 2000`. **Kafka absent : l'inscription et le paiement réussissent quand même**, l'échec est journalisé et la notification est perdue. Pas d'outbox pour l'instant : à ajouter si une notification ne doit jamais se perdre.
4. **Notification** : vérifie lui-même le JWT (`security/SecurityConfig`) ; `GET /notifications/{userId}` compare au claim `userId` du JWT (ou rôle ADMIN) et ignore les en-têtes `X-User-*`. `show-sql: false`, `open-in-view: false`, `server.shutdown: graceful`, plus de mot de passe de base par défaut (`notif_pass` retiré de `application.yml`).
5. Compose racine : `SPRING_KAFKA_BOOTSTRAP_SERVERS=kafka:9092` pour Identity et Payments (déjà présent, commentaires mis à jour). Compose de Notification seul : `JWKS_URI` ajouté.

Point ouvert n°2 (compte bancaire créé automatiquement à l'inscription) : non traité. Ce serait un consommateur `user.registered` dans Core Banking ; à décider.

✅ Test (à faire une fois Docker disponible) :
```bash
# inscrire un nouvel utilisateur, se connecter, puis :
curl -s localhost:8080/api/notifications/<userId> -H "Authorization: Bearer $TOKEN"   # notification de bienvenue
# faire un virement interne puis relire : « Votre paiement a été traité avec succès. »
docker compose logs kafka | tail                                                     # pas d'erreur
```

---

## Étape 8 — Financial Coach : lui donner une vraie source de transactions

> ✅ Fait. Tests : Core Banking 57/57 (dont `InflowServiceTest` et 3 cas web), Coach 57/57 hors base de données (dont `TransactionServiceClientTest`). N'ont pas tourné (PostgreSQL requis) : `FinancialCoachServiceApplicationTests`, `PrivacyManagementIntegrationTest`, `VaultLockConcurrencyIntegrationTest` du Coach, `TransferIntegrationTest` de Core Banking. Ce qui suit décrit **ce qui a été codé**.

Avant : le Coach appelait `GET {SERVICES_TRANSACTION_SERVICE_BASE_URL}/api/v1/internal/users/{userId}/inflows?since=...` sur un service qui n'existait pas (`https://transaction-service.internal:8443`), donc `/salary/detect` échouait toujours.

1. **Core Banking**, `internal/InternalController` + `InflowService` : `GET /api/v1/internal/users/{userId}/inflows?since=YYYY-MM-DD`.
   - `userId` du chemin doit être celui du JWT transmis par le Coach (sinon 404, comme `/customer/{customerId}`) ;
   - renvoie les **dépôts et virements reçus** de tous les comptes du client depuis `since`, au format `TransactionFeedItem` du Coach ;
   - `counterpartyName` = numéro de compte émetteur pour un virement (comme sur un relevé : c'est ce qui permet au Coach de reconnaître un salaire qui revient chaque mois), libellé pour un dépôt ;
   - garde-fous : `since` entre aujourd'hui − 400 jours et aujourd'hui (400 sinon), au plus 1000 lignes ; paramètre manquant → 400 (avant : 500).
2. Le Coach appelle `http://core-banking-service:8082` (Compose, déjà en place depuis l'étape 2) ; valeur par défaut hors Docker : `http://localhost:8082` (`application.yml`). L'ancienne valeur par défaut vers un service inexistant est supprimée.
3. `TransactionServiceClient` déplacé dans `client/` (son package était déjà `...client`) ; délais de 2 s (connexion) et 5 s (lecture) : Core Banking indisponible → 503 rapide au lieu de bloquer.
4. `/api/v1/internal/**` reste bloqué au gateway (étape 4) : seul le Coach l'appelle, en interne.
5. Correction annexe : `ExpensiveOperationRateLimitTest` du Coach construisait son JWT avec l'identité dans `sub` ; il échouait depuis l'étape 3 (où le Coach a cessé de lire `sub`) et n'avait pas été relancé. Il met maintenant l'identité dans `userId`.

✅ Test (à faire une fois Docker disponible) :
```bash
curl -s localhost:8080/api/v1/coach/salary/detect -H "Authorization: Bearer $TOKEN"   # 200 (résultat vide sans salaire), plus 5xx
curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/v1/internal/users/<userId>/inflows?since=2026-09-01 \
     -H "Authorization: Bearer $TOKEN"                                              # 403 : bloqué au gateway
```
Pour voir un salaire détecté : au moins deux virements d'au moins 1500 du même compte émetteur, espacés de 25 à 35 jours, avec moins de 10 % d'écart de montant (règle de `SalaryDetectionService`). Le seuil 1500 est commenté « MAD » dans le Coach alors que les comptes sont en EUR : à harmoniser (9).

---

## Étape 9 — Cohérence transverse (après que tout marche)

✅ **Faite le 2026-12-02.** Tests : Identity 60/60, Core Banking 60/60, Payments 40/40, Coach 61/61,
Notification 6/6 (avec PostgreSQL), gateway 134/134 (hors `RateLimitIntegrationTests`, qui exige Docker).
Vérifié en réel : Core Banking démarré (readiness 200, Prometheus 200, erreurs 401/404 au format commun avec le
`X-Trace-Id` reçu) ; gateway + faux services : `E2E.java` 25/25, `verifier.ps1`, `verifier-b6.ps1` et `verifier-b7.ps1` sans échec.

| Sujet | Fait |
|---|---|
| Format d'erreur | ✅ `{code, message, traceId}` (+ `fields` en validation) partout : paquet `web/` par service (`ApiError`, `CommonErrorHandler`, `SecurityErrors`) ; les gestionnaires métier gardent leurs codes précis (`INSUFFICIENT_FUNDS`, `EMAIL_ALREADY_EXISTS`, `AI_CONSENT_REQUIRED`...). Payments lit le `code` renvoyé par Core Banking. Détail : `CONTRAT.md` §8. |
| Traçabilité | ✅ `TraceIdFilter` dans chaque service : `X-Trace-Id` validé, mis dans le MDC, renvoyé dans la réponse et retransmis par Payments et le Coach vers Core Banking. Identity abandonne `X-Correlation-ID`. Reste : le `traceId` n'est pas encore dans les messages Kafka. |
| Healthchecks | ✅ `HEALTHCHECK` sur `/actuator/health/readiness` dans chaque Dockerfile (curl installé) ; readiness = application + base ; Compose : Payments et Coach attendent Core Banking *healthy*, le gateway attend Identity *healthy*. |
| Métriques | ✅ `micrometer-registry-prometheus` partout, `/actuator/prometheus` ouvert sur le réseau interne seulement (le gateway refuse `/actuator/**` sauf ADMIN). |
| Logs | ✅ JSON (ECS) en conteneur via `LOGGING_STRUCTURED_FORMAT_CONSOLE: ecs` (ancre `x-logs` du Compose) ; en local, texte avec `[traceId]`. |
| Versions | ✅ Spring Boot 4.1.2 et Java 21 partout. Changements :<br>• starters renommés (`webmvc`, `flyway`, `kafka`, `security-oauth2-resource-server`, et pour les tests `webmvc-test`, `security-test`) ;<br>• Jackson 3 (`tools.jackson`) dans Identity, Notification et le Coach ;<br>• springdoc 3.0.0 ;<br>• Spring AI 2.1.0 dans le Coach, avec `AI_BASE_URL` = `https://api.groq.com/openai/v1` ;<br>• retirés : les versions forcées pour Boot 3.5 dans Identity, Resilience4j et Testcontainers (inutilisés) ;<br>• image Core Banking en JRE 21, build Docker sans tests (comme les autres). |
| Build | ✅ `mvnw` + `.mvn/` dans les 6 services (ajoutés au gateway et à Core Banking) ; `groupId` `com.neobank` partout ; `.gitattributes` force `mvnw` en LF. |
| Config | ✅ `SPRING_DATASOURCE_*` partout ; tous les fichiers en `.yml`. |
| CI | ✅ `.github/workflows/ci.yml` à la racine, matrice des 6 services : tests avec PostgreSQL jetable, image Docker, Trivy ; job gitleaks. Les workflows et Jenkinsfiles des sous-dossiers restent comme référence (GitHub n'exécute que ceux de la racine). |
| Swarm | ✅ Piles du gateway, d'Identity et du Coach sur un seul overlay externe `neobank-backend`, avec les noms et ports du Compose (Coach : `SERVER_PORT` 8086). Paramètre `GATEWAY_OVERLAY_NETWORK` retiré des Jenkinsfiles d'Identity. Core Banking, Payments et Notification n'ont pas encore de pile Swarm. |
| Docs | ✅ `README.md` racine ; README du Coach unique (les 9 anciens sont dans `_a_supprimer/financial-coach-service/anciens-readme/`, la doc détaillée dans `financial-coach-service/docs/`, marquée comme antérieure à l'intégration). |
| Swagger | ✅ Core Banking : schémas `bearerAuth` (JWT) et `basicAuth`. |
| Secrets par défaut | ✅ Plus aucun mot de passe par défaut : sans `SPRING_DATASOURCE_PASSWORD`, le service ne démarre pas. |
| Scripts gateway | ✅ `api-gateway/tools/` : connexion sur `/api/users/login`, routes internes = `/api/v2/transfers` et `/api/v1/internal/**`, route ADMIN = `/api/accounts/{id}/status`, sonde `/healthz`, rôle transmis `ROLE_USER`. Le faux Identity émet `aud` et `userId` et simule aussi le Coach (8086). |
| README Payments | ✅ Réécrit d'après `CONTRAT.md`. |
| README / Compose Notification | ✅ Compose de développement (ports sur 127.0.0.1, mot de passe obligatoire), README aligné sur le JWT. |

**Reste hors étape 9** : `docker compose up` jamais lancé sur ce poste (pas de Docker) ; points ouverts n°2 et n°5
(`CONTRAT.md` §10) ; `traceId` dans Kafka ; reprise des ordres SEPA restés `PENDING`.

---

## Récapitulatif : test de bout en bout final

```bash
docker compose up -d --build
curl localhost:8080/healthz                                   # 1. gateway OK
POST /api/users/register  -> 201                              # 2. Identity + événement user.registered
POST /api/users/login     -> token                            # 3. JWT iss=identity-service, aud=neobank-api
(ADMIN) POST /api/accounts -> compte avec customerId = userId # 4. Core Banking accepte le JWT
GET  /api/accounts/me                                         # 5. propriété respectée
POST /api/payments/transfers/internal (Idempotency-Key)       # 6. Payments -> Core Banking
GET  /api/accounts/{id}/balance                               # 7. solde mis à jour
GET  /api/notifications/{userId}                              # 8. Kafka -> Notification
GET  /api/v1/coach/salary/detect                              # 9. Coach -> Core Banking
GET  /api/dashboard/{accountId}                               # 10. "degraded": []
```
Quand ces 10 appels passent **uniquement par `localhost:8080`**, le projet est cohérent.
