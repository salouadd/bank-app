# NeoBank — plateforme de microservices

> 📘 **Présentation complète du projet** (fonctionnalités, chronologies, sécurité en détail, OWASP, STRIDE,
> tests, limites) : **[`README-COMPLET.md`](README-COMPLET.md)**.

Banque en ligne de démonstration : six services Spring Boot 4.1 (Java 21), PostgreSQL, Kafka et Redis,
le tout en conteneurs Docker. Le client ne parle qu'au **gateway** (`http://localhost:8080`).

| Service | Rôle | Port interne |
|---|---|---|
| `api-gateway` | Point d'entrée unique : routage, vérification du JWT, limitation de débit, CORS | 8080 (seul port publié) |
| `identity-service` | Inscription, connexion, émission des JWT (RS256), KYC | 8081 |
| `core-banking-service` | Comptes, soldes, dépôts, retraits, virements, grand livre | 8082 |
| `payment-service` | Bénéficiaires, virements internes, SEPA et instantanés (exécutés par Core Banking) | 8083 |
| `notification-service` | Notifications déclenchées par les événements Kafka | 8084 |
| `financial-coach-service` | Détection du salaire, budget, coffres, analyse IA des dépenses | 8086 |

Le contrat entre services (noms DNS, ports, JWT, routes, événements, format des erreurs) est dans
**[`CONTRAT.md`](CONTRAT.md)**. L'historique des corrections est dans [`ETAPES.md`](ETAPES.md).

## Démarrer

Prérequis : Docker avec Compose v2.

```bash
cp .env.example .env            # puis renseigner chaque mot de passe (lettres et chiffres)
sh infra/generate-keys.sh       # une seule fois : clés RSA qui signent les JWT (infra/keys/, hors Git)
docker compose up -d --build
docker compose ps               # attendre que les services soient "healthy"
```

**Sans Docker** (tout lancé directement sur Windows, avec Kafka et votre PostgreSQL) : suivre
**[`README2.md`](README2.md)**, qui contient toutes les étapes, de l'installation aux tests (détail des scripts : [`infra/local/README.md`](infra/local/README.md)).

Premier administrateur : s'inscrire normalement, puis `sh infra/make-admin.sh <email>`, puis se reconnecter.

### Exemple

```bash
# Inscription puis connexion : la réponse de connexion contient le JWT (champ accessToken)
curl -X POST http://localhost:8080/api/users/register -H 'Content-Type: application/json' \
     -d '{"email":"alice@example.com","password":"<8 caractères ou plus>","firstName":"Alice","lastName":"Martin"}'
curl -X POST http://localhost:8080/api/users/login -H 'Content-Type: application/json' \
     -d '{"email":"alice@example.com","password":"..."}'

# Ensuite, chaque appel porte le JWT
curl http://localhost:8080/api/accounts/me -H "Authorization: Bearer $TOKEN"
```

Le compte bancaire d'un nouvel utilisateur est créé par un administrateur (`POST /api/accounts`,
`customerId` = `userId` du JWT) : voir `CONTRAT.md` §10, point ouvert n°2.

## Règles communes

- **Sécurité** : chaque service vérifie lui-même le JWT (signature, `iss`, `aud`) et prend l'identité dans
  le claim `userId`. Les en-têtes `X-User-*` ne donnent aucun droit. Seul le gateway publie un port.
- **Erreurs** : toujours `{ "code": "...", "message": "...", "traceId": "..." }`.
- **Traçabilité** : le gateway pose un `X-Trace-Id`, retransmis entre services et présent dans chaque
  ligne de log (JSON en conteneur).
- **Santé et métriques** : `/actuator/health/readiness` (healthcheck Docker) et `/actuator/prometheus`
  sur chaque service, joignables uniquement depuis le réseau interne.
- **Secrets** : uniquement dans `.env` (jamais versionné) ; aucun mot de passe par défaut dans le code.

## Tests

**Test de fonctionnement de toute la plateforme** (inscription → connexion → compte → virement → solde →
notification → coach → dashboard) : suivre [`TESTS-FONCTIONNELS.md`](TESTS-FONCTIONNELS.md).

Tests unitaires et d'intégration, dans chaque dossier de service : `./mvnw test` (ou `mvn test`).
Les tests qui démarrent l'application complète ont besoin d'une base PostgreSQL, désignée par
`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` et `SPRING_DATASOURCE_PASSWORD`.
