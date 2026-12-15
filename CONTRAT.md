# CONTRAT — Règles communes des microservices NeoBank

> **Ce fichier fait référence.** Tout port, nom de service, chemin, claim JWT, en-tête, topic ou format d'erreur se choisit **ici**, et nulle part ailleurs. Un service qui s'en écarte a un bug.
> Contexte : tous les services tournent en **conteneurs Docker** sur **un seul réseau** (`backend`). Seul le gateway est publié.
>
> Statut des lignes : ✅ existe déjà dans le code · 🔧 existe mais doit être corrigé · ➕ à créer. Le numéro renvoie à l'étape de `ETAPES.md`.

---

## 1. Services, noms DNS et ports

| Service | Dossier | Nom DNS (Compose) | Port interne | Base PostgreSQL / utilisateur | Publié sur l'hôte | Statut |
|---|---|---|---|---|---|---|
| API Gateway | `api-gateway/` | `api-gateway` | **8080** | — (Redis) | **oui : `8080:8080`** | ✅ |
| Identity | `identity-service/` | `identity-service` | **8081** | `identity_db` / `identity` | non | ✅ |
| Core Banking | `core-banking-service/` | `core-banking-service` | **8082** | `core_banking` / `banking` | non | ✅ (2) |
| Payments | `payment-service/` | `payment-service` | **8083** | `payments` / `payments` | non | ✅ (2) |
| Notification | `notification-service/` | `notification-service` | **8084** | `notification_db` / `notif` | non | ✅ |
| Financial Coach | `financial-coach-service/` | `financial-coach-service` | **8086** | `coach_db` / `coach` | non | ✅ (2) |
| Release (APK mobile) | `release-service/` | `release-service` | **8087** | `release_db` / `release` | non | ✅ (11) |
| PostgreSQL | — | `postgres` | 5432 | une base par service | non | ✅ (2) |
| Kafka | — | `kafka` | 9092 | — | non | ✅ (2) |
| Redis | — | `redis` | 6379 | — | non | ✅ |

Règles :
- Entre conteneurs : `http://<nom-dns>:<port-interne>`. **Interdit** : `localhost`, `127.0.0.1` et `host.docker.internal` dans une URL d'un service vers un autre.
- Un service **ne lit jamais la base d'un autre service** : il passe par son API ou par Kafka.
- Le port interne est fixé par la variable `SERVER_PORT` (ou `PORT` pour Core Banking) **et** par la valeur par défaut dans `application.yml`. Les deux doivent être égales à ce tableau, ainsi que l'`EXPOSE` du Dockerfile.

---

## 2. Authentification : JWT

Émis **uniquement** par Identity, vérifié par **chaque** service (défense en profondeur), pas seulement par le gateway.

| Service | Vérifie le JWT lui-même | Statut |
|---|---|---|
| api-gateway | oui (JWKS, RS256, `iss`, `aud`, `role`) | ✅ (3, 4) |
| identity-service | oui (ses propres clés) | ✅ (3) |
| core-banking-service | oui (+ HTTP Basic pour le back-office) | ✅ (5) |
| financial-coach-service | oui | ✅ (3) |
| payment-service | oui (claim `userId` ; `X-User-Id` ignoré) | ✅ (6) |
| notification-service | oui (claim `userId` ; `X-User-Id` / `X-User-Role` ignorés) | ✅ (7) |
| release-service | oui (claim `userId`, rôle `ROLE_ADMIN` pour la gestion des versions) | ✅ (11) |

Tous les services vérifient le JWT : un appel qui contournerait le gateway n'obtient rien sans JWT valide. Le principe « un seul port publié » reste en place (défense en profondeur).

| Élément | Valeur | Statut |
|---|---|---|
| Algorithme | `RS256` uniquement (refuser `HS256`, `none`) | ✅ |
| En-tête `kid` | `neobank-auth-key-1` | ✅ |
| Clés | paire RSA 2048 fixe, montée en fichier : privée PKCS#8 (`/run/keys/jwt-private.pem`), publique X.509 | ✅ (2) |
| `iss` | `identity-service` | ✅ |
| `aud` | `neobank-api` | ✅ (3) |
| `sub` | email de l'utilisateur. **Informatif seulement, ne sert jamais d'identifiant** | ✅ |
| `userId` | UUID de l'utilisateur (= `users.id` d'Identity). **C'est l'identifiant unique dans tout le système** | ✅ |
| `role` | `ROLE_USER` ou `ROLE_ADMIN` | ✅ |
| `status` | statut du compte utilisateur (informatif) | ✅ |
| Durée de vie | 15 min (`IDENTITY_JWT_EXPIRATION_MS=900000`) | ✅ |
| JWKS | `GET http://identity-service:8081/.well-known/jwks.json` | ✅ |
| Refresh token | **n'existe pas** : le client se reconnecte | — |

Variables communes à **tous** les services qui vérifient le JWT :

```dotenv
JWKS_URI=http://identity-service:8081/.well-known/jwks.json
JWT_ISSUER=identity-service
JWT_AUDIENCE=neobank-api
```

Rôles → droits :

| Rôle | Droits |
|---|---|
| `ROLE_USER` | ses **propres** données uniquement (comptes, virements, notifications, coach) |
| `ROLE_ADMIN` | tout, plus les routes d'administration (statut de compte, dépôt/retrait, KYC) |
| `ROLE_OPERATOR` | **Core Banking uniquement, en HTTP Basic** (compte interne de back-office, jamais via le gateway) : comme ADMIN sur Core Banking, sauf le changement de statut |
| `ROLE_PAYMENT_SERVICE` | **Core Banking uniquement, en HTTP Basic** (compte `payment-service`) : seulement `POST /api/v2/transfers/by-account-number` depuis le compte SEPA sortant (remboursements) |
| aucun / inconnu | authentifié mais **403** partout |

---

## 3. En-têtes HTTP

| En-tête | Qui le pose | Valeur | Règle |
|---|---|---|---|
| `Authorization` | client → gateway → services | `Bearer <JWT>` | transmis tel quel, y compris pour les appels entre services (le service appelant **retransmet le JWT de l'utilisateur**) |
| `X-User-Id` | **gateway uniquement** | claim `userId` | le gateway **supprime** toute valeur envoyée par le client |
| `X-User-Role` | **gateway uniquement** | `ROLE_USER` / `ROLE_ADMIN` | idem |
| `X-Trace-Id` | gateway (créé s'il manque) | identifiant de requête | format `^[A-Za-z0-9-]{8,64}$` (sinon remplacé par un UUID) ; renvoyé dans la réponse, retransmis par les appels HTTP entre services, écrit dans chaque ligne de log ✅ (9). Pas encore dans les messages Kafka. |
| `Idempotency-Key` | client | 1 à 64 caractères, un UUID recommandé | **obligatoire** sur toute création de mouvement d'argent ; même clé + même corps = même réponse, même clé + corps différent = 409 |

Un service qui reçoit à la fois le JWT et `X-User-Id` **prend l'identité dans le JWT**.

---

## 4. Routes exposées aux clients (via `http://localhost:8080`)

Le client n'appelle **que** le gateway. Colonne « Reçu par le service » = chemin après réécriture par le gateway.

### 4.1 Identity — `/api/users/**`, `/api/kyc/**` → retrait de `/api`

| Méthode et chemin client | Reçu par le service | Accès | Statut |
|---|---|---|---|
| `POST /api/users/register` | `/users/register` | public | ✅ |
| `POST /api/users/login` → `{accessToken, tokenType, expiresIn}` | `/users/login` | public | ✅ (4) |
| `GET /api/users/me` → `{id, email, role, status, firstName, lastName, createdAt}` | `/users/me` | USER, ADMIN | ✅ |
| `POST /api/kyc/upload` (multipart, 10 Mo max) | `/kyc/upload` | USER | ✅ |
| `GET /api/kyc/documents` | `/kyc/documents` | USER | ✅ |
| `GET /api/users/admin` → liste de `{id, email, role, status, firstName, lastName, createdAt}`, plus récents d'abord | `/users/admin` | **ADMIN** (gateway et service) | ✅ |
| `GET /api/kyc/admin/pending` | `/kyc/admin/pending` | ADMIN | ✅ |
| `PUT /api/kyc/admin/documents/{id}/verify` | idem sans `/api` | ADMIN | ✅ |
| `PUT /api/kyc/admin/documents/{id}/reject` | idem sans `/api` | ADMIN | ✅ |
| `GET /api/kyc/admin/documents/{id}/file` | idem sans `/api` | ADMIN | ✅ |
| `GET /.well-known/jwks.json` | identique | public | ✅ |

Supprimés du gateway : `/api/auth/**`, `/users/**` et `/kyc/**` (routes directes sans `/api`) ✅ (4).

**Règle KYC** (obligatoire, vérifiée côté serveur) : un client `PENDING_KYC` ne peut ni avoir de compte bancaire ni engager d'argent.
- Core Banking `POST /api/v1/accounts` : demande le statut à Identity (`GET /users/admin/{id}`, avec le JWT de l'admin) ; `409 KYC_REQUIRED` si le statut n'est pas `ACTIVE`, `503` si Identity ne répond pas.
- Payments (virements internes, SEPA, instantanés, ajout de bénéficiaire) : `403 KYC_REQUIRED` si le claim `status` du JWT n'est pas `ACTIVE`. Après validation du KYC, le nouveau statut est pris en compte à la connexion suivante (JWT de 15 min).
- Front : un client non `ACTIVE` est redirigé vers `/kyc` ; le bouton « Ouvrir un compte » de l'admin est désactivé.

### 4.2 Core Banking — `/api/accounts/**` → `/api/v1/accounts/**` ; `/api/v2/...` → identique

| Méthode et chemin client | Reçu par le service | Accès | Statut |
|---|---|---|---|
| `GET /api/accounts/me` | `/api/v1/accounts/me` | USER | ✅ (5) |
| `GET /api/accounts/{id}` | `/api/v1/accounts/{id}` | propriétaire, ADMIN | ✅ (5) |
| `GET /api/accounts/{id}/balance` | `/api/v1/accounts/{id}/balance` | propriétaire, ADMIN | ✅ (5) |
| `GET /api/accounts/customer/{customerId}` | `/api/v1/accounts/customer/{customerId}` | `customerId = userId`, ADMIN | ✅ (5) |
| `GET /api/v2/accounts/{id}/transactions?page&size&type&from&to` | identique | propriétaire, ADMIN | ✅ (5) |
| `GET /api/v2/accounts/{id}/ledger-entries` | identique | propriétaire, ADMIN | ✅ (5) |
| `GET /api/v2/transactions?accountId=...` | identique | propriétaire, ADMIN | ✅ (5) |
| `GET /api/v2/ledger/transactions/{id}` | identique | propriétaire, ADMIN | ✅ (5) |
| `GET /api/accounts` (tous les comptes) | `/api/v1/accounts` | **ADMIN** | ✅ (4, 5) |
| `POST /api/accounts` | `/api/v1/accounts` | **ADMIN** | ✅ (4, 5) |
| `PATCH /api/accounts/{id}/status` | `/api/v1/accounts/{id}/status` | **ADMIN** | ✅ (4, 5) |
| `POST /api/accounts/{id}/deposit`, `/withdraw` | `/api/v1/accounts/{id}/...` | **ADMIN** | ✅ (4, 5) |

L'historique V1 `GET /api/accounts/{id}/transactions` (→ `/api/v1/accounts/{id}/transactions`) est **déprécié** au profit de la V2 paginée ; il reste joignable via la réécriture `/api/accounts/**`, avec contrôle de propriété ✅ (5). `/api/v1/transactions` (toutes les transactions) n'est pas routé par le gateway et reste réservé au back-office ADMIN/OPERATOR ✅ (5).

### 4.3 Payments — `/api/payments/**` → retrait de `/api`

| Méthode et chemin client | Reçu par le service | Accès | Statut |
|---|---|---|---|
| `POST /api/payments/beneficiaries` `{name, iban, bic?}` | `/payments/beneficiaries` | USER | ✅ |
| `GET /api/payments/beneficiaries` | `/payments/beneficiaries` | USER | ✅ |
| `POST /api/payments/transfers/internal` `{sourceIban, destinationIban, amount, reference?}` + `Idempotency-Key` | `/payments/transfers/internal` | USER | ✅ exécuté par Core Banking (6) |
| `POST /api/payments/transfers/sepa` `{sourceIban, beneficiaryId, amount, reference?}` + `Idempotency-Key`, ≤ 10 000 € | `/payments/transfers/sepa` | USER | ✅ débit vers le compte SEPA sortant, `PENDING` jusqu'au règlement (6) |
| `POST /api/payments/transfers/instant` (mêmes champs), ≤ 5 000 € | `/payments/transfers/instant` | USER | ✅ (6) |
| `GET /api/payments/transfers/{id}` | `/payments/transfers/{id}` | propriétaire | ✅ (6) |
| `GET /api/payments/transfers` | `/payments/transfers` | USER (les siens) | ✅ |

Réponses des créations de virement : `201` avec l'ordre ; `404` compte source (ou bénéficiaire) inexistant ou pas à l'appelant ; `409` fonds insuffisants ou compte inactif ; `422` plafond SEPA / instantané dépassé ; `503` Core Banking indisponible : **renvoyer la même requête avec la même `Idempotency-Key`**, l'ordre est repris sans double débit.

### 4.4 Notification — `/api/notifications/**` → retrait de `/api`

| Méthode et chemin client | Reçu par le service | Accès | Statut |
|---|---|---|---|
| `GET /api/notifications/{userId}` | `/notifications/{userId}` | `userId` = le sien, ADMIN (sinon 403) | ✅ identité tirée du JWT (7) |

### 4.5 Financial Coach — `/api/v1/coach/**` → chemin identique

| Méthode et chemin client | Accès | Statut |
|---|---|---|
| `GET`/`PUT /api/v1/coach/profile` | USER | ✅ |
| `POST /api/v1/coach/allocate` | USER | ✅ |
| `POST /api/v1/coach/analyze-budget` (IA, consentement requis) | USER | ✅ |
| `GET /api/v1/coach/salary/detect` | USER | ✅ entrées d'argent lues dans Core Banking (8) |
| `GET /api/v1/coach/recommendations` | USER | ✅ |
| `POST`/`GET /api/v1/coach/vaults`, `PATCH`/`DELETE /api/v1/coach/vaults/{vaultId}` | USER | ✅ |
| `POST /api/v1/coach/vaults/{vaultId}/lock-intent`, `/lock-confirm` | USER | ✅ |
| `GET /api/v1/coach/sca/totp`, `POST …/enroll`, `…/confirm`, `…/disable` (double authentification TOTP) | USER | ✅ |
| `GET`/`PUT /api/v1/coach/me/consent`, `GET /api/v1/coach/me/export`, `DELETE /api/v1/coach/me/data` | USER | ✅ |

### 4.6 Gateway lui-même

| Méthode et chemin | Accès | Statut |
|---|---|---|
| `GET /healthz` | public | ✅ |
| `GET /api/dashboard/{accountId}` → `{accountId, balance, transactions, notifications, degraded[]}` ; **404** si le compte n'existe pas ou n'est pas à l'appelant (réponse de Core Banking reprise telle quelle, aucune partie renvoyée) | propriétaire | ✅ (4, 5) |

### 4.7 Bloqués au gateway pour tout le monde (403)

`/api/v2/transfers/**`, `/api/v1/internal/**`, `/actuator/**` (ce dernier est réservé à ADMIN), et tout chemin non listé ci-dessus.

**Règle métier** : un client ne déplace de l'argent **que par Payments**. Core Banking est la **seule source de vérité des soldes**.

### 4.8 Release (APK de l'app mobile) — `/api/releases/**` → retrait de `/api`

| Méthode et chemin client | Reçu par le service | Accès | Statut |
|---|---|---|---|
| `POST /api/releases` (multipart : `file` = APK, 150 Mo max ; `channel` = `STABLE`/`BETA`, défaut `STABLE` ; `releaseNotes` ≤ 5000 car. ; `mandatory` = booléen) → 201 `Release` en `DRAFT` | `/releases` | **ADMIN** | ✅ (11) |
| `GET /api/releases` → liste de `Release` (champs d'admin compris), `versionCode` décroissant | `/releases` | **ADMIN** | ✅ (11) |
| `PATCH /api/releases/{id}/publish` (`DRAFT` → `PUBLISHED`) | idem sans `/api` | **ADMIN** | ✅ (11) |
| `PATCH /api/releases/{id}/revoke` (`DRAFT`/`PUBLISHED` → `REVOKED`) | idem sans `/api` | **ADMIN** | ✅ (11) |
| `GET /api/releases/latest?channel=STABLE` → `Release` publiée la plus récente (404 s'il n'y en a pas) | `/releases/latest` | USER, ADMIN | ✅ (11) |
| `GET /api/releases/{id}/download` → fichier APK (`application/vnd.android.package-archive`, `Content-Disposition: attachment`, `X-Checksum-SHA256`) | idem sans `/api` | USER (version `PUBLISHED` seulement, sinon 404), ADMIN (aussi `DRAFT`) | ✅ (11) |
| `GET /api/releases/check-update?versionCode=N&channel=STABLE` → `{updateAvailable, mandatory, latest}` | `/releases/check-update` | **public** (l'app vérifie avant connexion) | ✅ (11) |

`Release` = `{id, packageName, versionName, versionCode, channel, minSdkVersion, sizeBytes, sha256, signerCertSha256, releaseNotes, mandatory, createdAt, publishedAt}`, plus `{status, uploadedBy, downloadCount}` pour un ADMIN uniquement.

Règles :
- **Contrôles à l'envoi** (tout est lu dans le fichier, jamais dans son nom ni son `Content-Type`) : ZIP valide, package = `RELEASE_PACKAGE_NAME` (`com.neobank.mobile`), pas `debuggable`, signature **v2 ou plus** valide (apksig) par un certificat dont l'empreinte SHA-256 figure dans `RELEASE_TRUSTED_SIGNER_SHA256`. Liste vide = **tout envoi refusé**. Refus → 422 `INVALID_APK`.
- `versionCode` strictement supérieur à **tous** ceux déjà envoyés, révoqués compris (Android refuse de remplacer une version par un code inférieur ou égal) ; sinon 409 `CONFLICT`.
- Canal `BETA` = versions `BETA` **et** `STABLE` ; canal `STABLE` = `STABLE` seulement.
- `mandatory` de `check-update` = au moins une version publiée **plus récente que celle installée** est obligatoire (on ne saute pas une version obligatoire).
- Chaque téléchargement est journalisé (`release_download` : version, `userId`, IP, user-agent, date).
- **Gateway** : `GET /api/releases/check-update` est la seule route publique ; les routes ADMIN (`GET`/`POST /api/releases`, `PATCH .../publish`, `.../revoke`) sont fixées dans `SecurityConfig` (et pas dans `ADMIN_PATHS`, pour qu'une variable incomplète ne puisse pas les ouvrir). Seul `POST /api/releases` accepte du multipart jusqu'à **151 Mio** (`RELEASE_MAX_BODY_BYTES`). Circuit `release` à part, délai **10 min** (`RESILIENCE_RELEASE_TIMEOUT_MS`) : le délai couvre le transfert complet de l'APK.

---

## 5. Appels entre services (réseau interne uniquement)

| Appelant | Appelé | Méthode et chemin | Authentification | Statut |
|---|---|---|---|---|
| tous | identity | `GET /.well-known/jwks.json` | aucune | ✅ |
| gateway (dashboard) | core-banking | `GET /api/v1/accounts/{id}/balance`, `GET /api/v2/accounts/{id}/transactions?size=5&page=0` | JWT de l'utilisateur | ✅ côté gateway (4) |
| gateway (dashboard) | notification | `GET /notifications/{userId}` | JWT de l'utilisateur | ✅ côté gateway (4) |
| payment | core-banking | `GET /api/v1/accounts/by-number/{iban}` (compte source : existence, propriété, devise) | JWT de l'utilisateur | ✅ (5, 6) |
| payment | core-banking | `POST /api/v2/transfers/by-account-number` `{sourceAccountNumber, destinationAccountNumber, amount, description}` + `Idempotency-Key: payment-<id de l'ordre Payments>` | JWT de l'utilisateur (propriétaire du compte source) | ✅ (6) |
| payment (job de règlement SEPA) | core-banking | même route, du compte SEPA sortant vers le compte du client, `Idempotency-Key: refund-<id de l'ordre>` | HTTP Basic `payment-service` (`PAYMENT_SERVICE_PASSWORD`) : **seule** source autorisée = compte SEPA sortant | ✅ (6) |
| financial-coach | core-banking | `GET /api/v1/internal/users/{userId}/inflows?since=YYYY-MM-DD` (au plus 400 jours, 1000 lignes) → `[{transactionId, amount, counterpartyName, label, executionDate, type}]` : dépôts et virements reçus sur tous les comptes du client, `type` = `CREDIT`, `counterpartyName` = IBAN émetteur pour un virement (libellé pour un dépôt), `executionDate` = date UTC | JWT de l'utilisateur (`userId` du chemin = celui du JWT, sinon 404) | ✅ (8) |

---

## 6. Événements Kafka

- Broker : `kafka:9092` (variable `SPRING_KAFKA_BOOTSTRAP_SERVERS` ; `KAFKA_BOOTSTRAP` pour Notification).
- Clé du message : `userId` (sous forme de chaîne). Valeur : **JSON sérialisé en chaîne** (`StringSerializer`).
- Un événement est publié **après le commit** de la transaction en base (`@TransactionalEventListener(phase = AFTER_COMMIT)`).
- Kafka indisponible : l'opération métier (inscription, paiement) **n'échoue pas** ; l'échec d'envoi est journalisé et la notification est perdue (pas de boîte d'envoi / outbox à ce stade). Producteurs réglés pour échouer en 2 s au lieu de bloquer 60 s (`max.block.ms`).
- `payment.completed` / `payment.failed` ne concernent que les ordres **enregistrés** : interne ou instantané terminé, instantané rejeté par la banque destinataire, SEPA réglé ou remboursé. Un virement refusé tout de suite (404, 409...) n'a pas d'ordre et pas d'événement : le client a déjà la réponse d'erreur.
- Consommateur : groupe `notification-service`, avec un `DefaultErrorHandler` déjà configuré.

| Topic | Producteur | Valeur JSON | Statut |
|---|---|---|---|
| `user.registered` | identity (`messaging/UserEventsPublisher`) | `{"userId":"<uuid>","email":"..."}` | ✅ (7) |
| `payment.completed` | payment (`events/PaymentEventsPublisher`) | `{"paymentId":"<uuid>","userId":"<uuid>","status":"COMPLETED"}` | ✅ (7) |
| `payment.failed` | payment (`events/PaymentEventsPublisher`) | `{"paymentId":"<uuid>","userId":"<uuid>","reason":"..."}` (ex. `REJECTED_BY_BANK`) | ✅ (7) |
| `notification.requested` | n'importe quel service | `{"userId":"<uuid>","template":"...","data":{...}}` | consommateur seul |
| `card.blocked`, `fraud.detected`, `loan.approved`, `loan.rejected` | **aucun service existant** | voir `notification-service/.../event/` | réservés pour des services futurs |

---

## 7. Format des données

| Donnée | Format |
|---|---|
| Identifiants | UUID v4, en chaîne |
| Montants | nombre décimal JSON, 2 décimales, toujours positif (le sens vient de `type`) |
| Devise | code ISO 4217 en majuscules (`EUR`) |
| IBAN | majuscules, **sans espaces** ; c'est aussi le `accountNumber` de Core Banking |
| Dates et heures | ISO 8601 en UTC (`2026-12-02T10:15:30Z`) ; dates seules : `YYYY-MM-DD` |
| Noms de champs JSON | `camelCase` |

---

## 8. Erreurs

Toutes les réponses d'erreur, **gateway et services**, ont la même forme ✅ (9) :

```json
{ "code": "INSUFFICIENT_FUNDS", "message": "Solde insuffisant", "traceId": "..." }
```

- `traceId` = la valeur de `X-Trace-Id` de la requête (renvoyée aussi dans l'en-tête de réponse).
- Erreurs de validation : propriété supplémentaire `fields` (champ → message), par exemple
  `{ "code": "VALIDATION_ERROR", "message": "...", "traceId": "...", "fields": { "amount": "doit être positif" } }`.
- Jamais de trace de pile ni de détail technique (SQL, classes) dans `message` ; les erreurs inattendues sont
  journalisées avec le `traceId` et renvoyées en 500 `INTERNAL_ERROR`.
- Mise en œuvre : chaque service a un paquet `web/` (`ApiError`, `TraceIdFilter`, `CommonErrorHandler`,
  `SecurityErrors`) ; le gestionnaire métier du service passe en premier, `CommonErrorHandler` traite le reste.

| HTTP | `code` | Cas |
|---|---|---|
| 400 | `BAD_REQUEST` / `VALIDATION_ERROR` | corps illisible, paramètre ou en-tête manquant (`Idempotency-Key`...), champs invalides (`fields`) |
| 401 | `UNAUTHORIZED` | JWT absent, invalide ou expiré (en-tête `WWW-Authenticate: Bearer`), identifiants de connexion faux |
| 403 | `FORBIDDEN` / `AI_CONSENT_REQUIRED` | rôle insuffisant ; consentement IA absent (Coach) |
| 404 | `NOT_FOUND` | ressource inexistante **ou appartenant à un autre utilisateur** (ne jamais révéler qu'elle existe) |
| 405 / 413 / 415 | `METHOD_NOT_ALLOWED` / `PAYLOAD_TOO_LARGE` / `UNSUPPORTED_MEDIA_TYPE` | méthode, taille ou type de contenu refusés |
| 409 | `CONFLICT` / `IDEMPOTENCY_CONFLICT` / `INSUFFICIENT_FUNDS` / `ACCOUNT_NOT_ACTIVE` / `CURRENCY_MISMATCH` / `EMAIL_ALREADY_EXISTS` | conflit d'état, clé réutilisée avec un autre corps, solde insuffisant, compte bloqué ou fermé, devises différentes, e-mail déjà inscrit |
| 410 | `SCA_CHALLENGE_EXPIRED` | défi SCA expiré (Coach) |
| 422 | `BUSINESS_RULE` | règle métier violée (plafond de virement...) |
| 429 | `TOO_MANY_REQUESTS` | limite de débit (gateway, Coach) |
| 500 | `INTERNAL_ERROR` | erreur inattendue (détail dans les logs, retrouvable par le `traceId`) |
| 502 / 503 | `BAD_GATEWAY` / `SERVICE_UNAVAILABLE` | service aval en erreur ou indisponible (circuit ouvert, délai dépassé : **3 s** au gateway, sauf l'analyse IA `POST /api/v1/coach/analyze-budget` : **30 s**, `RESILIENCE_AI_TIMEOUT_MS`, et les APK `/api/releases/**` : **10 min**, `RESILIENCE_RELEASE_TIMEOUT_MS`) |

Le **code HTTP** donne la famille, le **`code`** le cas précis : un client teste `code`, jamais `message`.
Codes propres au Coach, en plus : `SCA_VERIFICATION_FAILED`, `SCA_ATTEMPTS_EXCEEDED`, `DATA_ERASURE_BLOCKED`, `SCA_ENROLLMENT_REQUIRED` (409, double authentification non activée), `SCA_LOCKED` (429, 10 codes TOTP faux : blocage 15 min).

« Fonds insuffisants » = **409** partout ✅ (Payments renvoyait 422 avant l'étape 6). Payments reconnaît
`INSUFFICIENT_FUNDS` au champ `code` de la réponse de Core Banking, plus au texte du message.

---

## 9. Exploitation

| Sujet | Règle | Statut |
|---|---|---|
| Santé | `GET /actuator/health/liveness` et `/readiness` sur chaque service (readiness = application prête **et** base joignable) ; `/healthz` sur le gateway | ✅ (9) : `HEALTHCHECK` dans chaque Dockerfile ; Compose démarre Payments et le Coach quand Core Banking est *healthy*, le gateway quand Identity l'est |
| Métriques | `GET /actuator/prometheus` sur chaque service, jamais routé par le gateway (`/actuator/**` = ADMIN au gateway) | ✅ (9) : Micrometer Prometheus dans les 6 services |
| Logs | JSON sur la sortie standard (format ECS), avec `traceId` | ✅ (9) : `LOGGING_STRUCTURED_FORMAT_CONSOLE: ecs` dans le Compose racine ; en local, texte avec `[traceId]` |
| Secrets | uniquement via `.env` (non versionné) ou secrets Docker ; jamais dans un `application.yml`, un Dockerfile ou un README | ✅ (9) : plus aucun mot de passe par défaut (`SPRING_DATASOURCE_PASSWORD` obligatoire partout) ; reste à **révoquer la clé Groq** (0) |
| Arrêt | `server.shutdown: graceful` | ✅ tous les services (7) |
| Image | utilisateur non root, JRE 21 | ✅ (9) : Notification passe en utilisateur non root |
| Build | Spring Boot 4.1.2, Java 21, `groupId` `com.neobank`, wrapper Maven `./mvnw` dans chaque service | ✅ (9) |
| CI | `.github/workflows/ci.yml` à la racine : tests (PostgreSQL jetable), image, Trivy, pour les 6 services ; gitleaks | ✅ (9) — les workflows des sous-dossiers ne sont pas exécutés par GitHub |
| Swarm | `docker-stack.yml` : mêmes noms DNS et ports que le Compose, overlay externe commun `neobank-backend` | ✅ (9) gateway, Identity, Coach ; Core Banking, Payments, Notification n'ont pas encore de pile |

---

## 10. Points ouverts (à trancher par l'équipe)

| # | Sujet | Statut | Bloque |
|---|---|---|---|
| 1 | **Premier ADMIN en conteneur.** | ✅ Réglé : au démarrage, `AdminBootstrapRunner` d'Identity crée le compte `INITIAL_ADMIN_EMAIL` / `INITIAL_ADMIN_PASSWORD` en `ROLE_ADMIN` (`ACTIVE`, mot de passe ≥ 12 caractères), ou promeut le compte inscrit de même email, **seulement si la base ne contient aucun ADMIN** : changer ces variables plus tard ne donne aucun droit. Secrets : `.env` (Compose) ou Secret Kubernetes. Administrateurs suivants : `sh infra/make-admin.sh <email>`, puis reconnexion. | — |
| 2 | **Compte bancaire d'un nouvel utilisateur** : créé à la main par un ADMIN (`POST /api/accounts`, `customerId` = `userId`), ou automatiquement par Core Banking à la réception de `user.registered` ? | ⏳ À trancher. En attendant : création manuelle par un ADMIN. | 7 (si automatique) |
| 3 | **SEPA sortant** : quel compte Core Banking reçoit l'argent qui sort de la banque ? | ✅ Réglé (6) : compte technique `NEOBANK-SEPA-OUT` (`SEPA_OUTGOING_ACCOUNT_NUMBER`), créé par Core Banking au démarrage, propriétaire `00000000-0000-0000-0000-000000000000` (aucun client). Un virement SEPA/instantané = virement du client vers ce compte ; un rejet = remboursement depuis ce compte. L'argent reste visible dans le grand livre. | — |
| 4 | **Version cible de Spring Boot** commune : 3.5.x ou 4.x ? | ✅ Réglé (9, 2026-12-02) : **Spring Boot 4.1.2 et Java 21 pour les 6 services**, car la branche 3.5 ne reçoit plus de correctifs open source. Le Coach passe à Spring AI 2.1.0. Son `AI_BASE_URL` doit maintenant contenir `/v1` (`https://api.groq.com/openai/v1`). | — |
| 5 | **Émetteur JWT en production pour le Coach** : son `ProductionConfigurationValidator` (profil `prod`) exige un `JWT_ISSUER` en `https://`, alors que le contrat fixe `iss = identity-service`. Choisir : un émetteur en URL HTTPS partout en production, ou retirer cette règle (la sécurité repose sur `JWKS_URI`, qui reste en HTTPS). | ⏳ À trancher. Sans effet en Compose (pas de profil `prod`). | mise en production |

## Variables d'environnement par service (récapitulatif)

| Service | Variables |
|---|---|
| api-gateway | `IDENTITY_SERVICE_URL`, `CORE_BANKING_SERVICE_URL`, `PAYMENT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `FINANCIAL_COACH_SERVICE_URL`, `RELEASE_SERVICE_URL`, `REDIS_HOST`, `ADMIN_PATHS`, `RELEASE_MAX_BODY_BYTES`, `RESILIENCE_RELEASE_TIMEOUT_MS`, + JWT |
| identity-service | `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `IDENTITY_JWT_ISSUER`, `IDENTITY_JWT_AUDIENCE`, `IDENTITY_JWT_ALLOW_EPHEMERAL_KEYS=false`, `IDENTITY_JWT_PRIVATE_KEY_LOCATION`, `IDENTITY_JWT_PUBLIC_KEY_LOCATION`, `IDENTITY_KYC_STORAGE_ROOT`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `INITIAL_ADMIN_EMAIL`, `INITIAL_ADMIN_PASSWORD` (facultatifs) |
| core-banking-service | `PORT=8082`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `BANKING_ADMIN_PASSWORD`, `BANKING_OPERATOR_PASSWORD`, `PAYMENT_SERVICE_PASSWORD`, `SEPA_OUTGOING_ACCOUNT_NUMBER`, + JWT |
| payment-service | `SERVER_PORT=8083`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORE_BANKING_URL`, `CORE_BANKING_SERVICE_PASSWORD` (= `PAYMENT_SERVICE_PASSWORD` du `.env`), `SEPA_OUTGOING_ACCOUNT_NUMBER`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, + JWT |
| notification-service | `DB_URL`, `DB_USER`, `DB_PASSWORD` (obligatoire, plus de valeur par défaut), `KAFKA_BOOTSTRAP`, + JWT |
| financial-coach-service | `SERVER_PORT=8086`, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `SERVICES_TRANSACTION_SERVICE_BASE_URL`, `GROQ_API_KEY`, `SCA_TOTP_ENABLED` + `SCA_TOTP_ENCRYPTION_KEY` (ou `SCA_PROVIDER_ENABLED` + prestataire), + JWT |
| release-service | `SERVER_PORT=8087`, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `RELEASE_STORAGE_ROOT`, `RELEASE_UPLOAD_TMP`, `RELEASE_PACKAGE_NAME`, `RELEASE_TRUSTED_SIGNER_SHA256`, `RELEASE_ALLOW_DEBUGGABLE` (`false`), `RELEASE_MIN_SIGNATURE_SCHEME` (`2`), `RELEASE_MAX_APK_SIZE` (`150MB`), + JWT |

« + JWT » = `JWKS_URI`, `JWT_ISSUER`, `JWT_AUDIENCE` (section 2).
