# Service Payments

Microservice de paiements de NeoBank : bénéficiaires, virements internes, SEPA et instantanés, suivi des statuts.
Contrat commun de la plateforme (ports, JWT, routes, événements) : [`CONTRAT.md`](../CONTRAT.md) à la racine.

## Place dans la plateforme

| | |
|---|---|
| Adresse interne | `payment-service:8083` (réseau Compose interne, port non publié) |
| Accès client | uniquement via le gateway : `http://localhost:8080/api/payments/...` (le gateway retire `/api`) |
| Identité | Payments **vérifie lui-même le JWT** d'Identity (RS256, `iss = identity-service`, `aud = neobank-api`) et prend l'identité dans le claim `userId`. Les en-têtes `X-User-*` ne donnent aucun droit. |
| Soldes | tenus par **Core Banking**. Payments n'a pas de table de soldes : chaque virement est exécuté par Core Banking (`POST /api/v2/transfers/by-account-number`), en retransmettant le JWT de l'utilisateur. |
| Événements | publie `payment.completed` et `payment.failed` sur Kafka après validation en base (consommés par Notification). |
| Base | `payments` (PostgreSQL, migrations Flyway). |

### Exécution d'un virement

1. Payments enregistre l'ordre en `PENDING` (avec la clé d'idempotence).
2. Il appelle Core Banking avec `Idempotency-Key: payment-<id>`. Si l'appel est rejoué, Core Banking ne débite pas deux fois.
3. Selon la réponse : `COMPLETED` (identifiant du virement Core Banking conservé) ou `FAILED` (`failureReason`), puis publication de l'événement.

Un virement **SEPA ou instantané** est un virement du compte du client vers le compte technique
`NEOBANK-SEPA-OUT` de Core Banking. Le SEPA reste `PENDING` jusqu'au règlement par une tâche planifiée.
En cas de rejet, Payments rembourse le client depuis ce compte avec le compte de service `payment-service`
(HTTP Basic, `Idempotency-Key: refund-<id>`).

Limite connue : un ordre resté `PENDING` sans débit confirmé (Core Banking injoignable au mauvais moment)
n'est pas repris automatiquement.

## Endpoints (via le gateway)

| Méthode | Chemin | Rôle |
|---|---|---|
| POST | `/api/payments/beneficiaries` | Ajouter un bénéficiaire (`name`, `iban`, `bic` optionnel) |
| GET | `/api/payments/beneficiaries` | Lister ses bénéficiaires |
| POST | `/api/payments/transfers/internal` | Virement interne (`sourceIban`, `destinationIban`, `amount`, `reference`) |
| POST | `/api/payments/transfers/sepa` | Virement SEPA vers un bénéficiaire (`sourceIban`, `beneficiaryId`, `amount`, `reference`), max 10 000 € |
| POST | `/api/payments/transfers/instant` | Paiement instantané (mêmes champs), max 5 000 € |
| GET | `/api/payments/transfers` | 50 derniers virements |
| GET | `/api/payments/transfers/{id}` | Statut d'un virement |

Toutes les routes exigent `Authorization: Bearer <JWT>` avec `ROLE_USER` ou `ROLE_ADMIN`.
Les trois POST de virement exigent aussi `Idempotency-Key` (8 à 64 caractères : lettres, chiffres, `. _ : -`).
Rejouer la même clé renvoie le même résultat sans refaire le virement.

## Statuts et erreurs

Statuts : `PENDING`, `COMPLETED`, `FAILED` (avec `failureReason`).

| Code | Signification |
|---|---|
| 201 / 200 | Succès |
| 400 | Données invalides (IBAN, clé d'idempotence, devise) |
| 401 | JWT absent ou invalide |
| 404 | Compte, bénéficiaire ou virement introuvable (ou appartenant à un autre client) |
| 409 | Bénéficiaire déjà existant, solde insuffisant ou compte inactif (réponse de Core Banking) |
| 422 | Plafond dépassé (10 000 € SEPA, 5 000 € instantané) |
| 502 / 503 | Core Banking a refusé les identifiants du service, ou ne répond pas |

## Configuration

| Variable | Rôle | Défaut |
|---|---|---|
| `SPRING_DATASOURCE_URL` | URL JDBC PostgreSQL | `jdbc:postgresql://localhost:5432/payments` |
| `SPRING_DATASOURCE_USERNAME` | Utilisateur de la base | `payments` |
| `SPRING_DATASOURCE_PASSWORD` | Mot de passe (**obligatoire**, jamais versionné) | aucun |
| `SERVER_PORT` | Port HTTP | `8083` |
| `JWKS_URI`, `JWT_ISSUER`, `JWT_AUDIENCE` | Vérification du JWT d'Identity | voir `CONTRAT.md` §2 |
| `CORE_BANKING_URL` | Adresse de Core Banking | `http://localhost:8082` |
| `CORE_BANKING_SERVICE_PASSWORD` | Mot de passe du compte de service `payment-service` de Core Banking (remboursements SEPA) | vide : remboursements impossibles |
| `SEPA_OUTGOING_ACCOUNT_NUMBER` | Compte technique SEPA sortant | `NEOBANK-SEPA-OUT` |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Broker Kafka | `localhost:9092` |
| `SPRING_PROFILES_ACTIVE` | `prod` dans l'image : Swagger désactivé | — |

## Lancer

**Plateforme complète** (recommandé), depuis la racine du dépôt :

```bash
cp .env.example .env   # puis renseigner les mots de passe
docker compose up -d --build
```

**Payments seul, pour le développement** : `payment-service/docker-compose.yml` lance la base et le service
(port `127.0.0.1:8083`, Swagger actif). Prérequis : un fichier `payment-service/.env` (non versionné) avec
`PAYMENTS_DB_PASSWORD=...`, et Identity (8081) et Core Banking (8082) lancés sur la machine.
Sans Kafka, les événements ne sont pas publiés (le virement n'est pas bloqué, l'échec est journalisé).

```bash
docker compose up -d --build
curl http://localhost:8083/actuator/health
```

## Tests

```bash
./mvnw test
```

`PaymentsApplicationTests` démarre l'application complète et a besoin d'une base PostgreSQL
(`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`). Les autres tests
(flux de virement, client Core Banking, sécurité, événements) n'ont besoin ni de base ni de Docker.
