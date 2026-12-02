# Financial Coach Service

Coach budgétaire de NeoBank : profil et allocation 50/30/20, détection du salaire, analyse IA des dépenses,
coffres d'épargne avec verrouillage par SCA, historique des recommandations, consentement et droit à l'effacement.

Contrat commun de la plateforme (ports, JWT, routes, erreurs, événements) : [`CONTRAT.md`](../CONTRAT.md).
Ce fichier remplace les anciens `README2.md` à `README20.md` et `HELP.md` (mis de côté dans
`_a_supprimer/financial-coach-service/`). La description détaillée du code est dans
[`docs/DOCUMENTATION_PROJET.md`](docs/DOCUMENTATION_PROJET.md).

## Place dans la plateforme

| | |
|---|---|
| Socle | Java 21, Spring Boot 4.1, Spring Security (resource server JWT), Spring Data JPA, Flyway, Spring AI 2.1 (API compatible OpenAI) |
| Adresse interne | `financial-coach-service:8086` (port non publié) |
| Accès client | via le gateway : `http://localhost:8080/api/v1/coach/...` (chemin transmis tel quel) |
| Identité | JWT d'Identity vérifié par le Coach (RS256, `iss`, `aud`) ; identité = claim `userId` ; routes métier réservées à `ROLE_USER` |
| Dépendances | PostgreSQL (`coach_db`), Core Banking (entrées d'argent pour la détection du salaire), fournisseur IA (Groq) |

## Routes

Toutes exigent `Authorization: Bearer <JWT>`. Les montants sont dans la devise du compte.

| Méthode | Route | Rôle |
|---|---|---|
| GET / PUT | `/api/v1/coach/profile` | Lire / créer ou mettre à jour le profil (revenu net, ratios besoins / envies / épargne totalisant 100) |
| POST | `/api/v1/coach/allocate` | Calculer une allocation (`netMonthlyIncome`, ratios personnalisés facultatifs) |
| GET | `/api/v1/coach/salary/detect` | Détecter un salaire récurrent à partir des entrées d'argent des 90 derniers jours (Core Banking) |
| POST | `/api/v1/coach/analyze-budget` | Analyse IA des dépenses (`categorizedExpenses`, `userFinancialGoal`) ; exige le consentement IA |
| GET | `/api/v1/coach/recommendations?page=0&size=10` | Historique des recommandations (50 par page au plus) |
| POST / GET | `/api/v1/coach/vaults` | Créer / lister ses coffres (`FIXED_EXPENSES`, `SAVINGS`, `GOAL`) |
| PATCH / DELETE | `/api/v1/coach/vaults/{vaultId}` | Renommer / supprimer un coffre vide |
| POST | `/api/v1/coach/vaults/{vaultId}/lock-intent` | Demander le verrouillage d'un montant (défi SCA de 5 minutes) |
| POST | `/api/v1/coach/vaults/{vaultId}/lock-confirm` | Confirmer avec le code SCA ; en-tête `Idempotency-Key` obligatoire |
| GET / PUT | `/api/v1/coach/me/consent` | Lire / modifier le consentement au traitement IA |
| GET | `/api/v1/coach/me/export` | Exporter toutes ses données |
| DELETE | `/api/v1/coach/me/data` | Effacer ses données (refusé tant qu'un coffre contient un solde) |

### Détection du salaire

Le Coach appelle `GET http://core-banking-service:8082/api/v1/internal/users/{userId}/inflows?since=...`
en retransmettant le JWT de l'utilisateur et le `X-Trace-Id`. Core Banking ne renvoie que les entrées
d'argent des comptes de cet utilisateur (dépôts et virements reçus).

## Sécurité

- **Isolation** : aucune route ne prend un `userId` du client ; tout est filtré avec l'identité du JWT.
- **Erreurs** : format commun `{code, message, traceId}`, sans détail interne (codes précis, par exemple
  `AI_CONSENT_REQUIRED`, `SCA_VERIFICATION_FAILED`, `IDEMPOTENCY_CONFLICT`, `TOO_MANY_REQUESTS`).
- **Limitation de débit** par utilisateur : 5 analyses IA et 10 détections de salaire par minute (réglables).
- **IA** : envoi minimal de données, sortie structurée et contrôlée (montants vérifiés par rapport aux dépenses
  fournies), recommandations historisées avec expiration (purge quotidienne à 02:00 UTC).
- **SCA** : code à 6 chiffres, 5 minutes, 5 tentatives ; désactivable seulement en local (`SCA_PROVIDER_ENABLED=false`).
- **Grand livre** des coffres immuable, confirmation strictement idempotente.
- **Profil `prod`** : `ProductionConfigurationValidator` refuse de démarrer avec une configuration dangereuse
  (mot de passe vide, clé IA factice, URL non HTTPS, JWKS sur localhost...). Voir `CONTRAT.md` §10, point n°5.
- **Exploitation** : `/actuator/health/readiness` et `/actuator/prometheus` ouverts sur le réseau interne
  seulement ; les autres routes actuator exigent `ROLE_ADMIN`.

## Configuration

| Variable | Rôle | Défaut |
|---|---|---|
| `SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD` | Base PostgreSQL ; mot de passe **obligatoire** | `jdbc:postgresql://localhost:5432/coach_db` / `postgres` / aucun |
| `SERVER_PORT` | Port HTTP | `8086` dans la plateforme |
| `JWKS_URI`, `JWT_ISSUER`, `JWT_AUDIENCE` | Vérification du JWT | voir `CONTRAT.md` §2 |
| `SERVICES_TRANSACTION_SERVICE_BASE_URL` | Core Banking | `http://localhost:8082` |
| `GROQ_API_KEY` | Clé du fournisseur IA (jamais versionnée) | clé factice : l'analyse IA échoue, le reste marche |
| `AI_BASE_URL`, `AI_MODEL` | Fournisseur et modèle IA. Spring AI 2 : l'URL contient `/v1` | `https://api.groq.com/openai/v1`, `openai/gpt-oss-120b` |
| `SCA_PROVIDER_ENABLED` | Fournisseur SCA réel | `false` en local |

## Lancer et tester

Plateforme complète, depuis la racine : `docker compose up -d --build` (voir le [README racine](../README.md)).

```bash
./mvnw test
```

`FinancialCoachServiceApplicationTests`, `PrivacyManagementIntegrationTest` et
`VaultLockConcurrencyIntegrationTest` démarrent l'application et ont besoin d'une base PostgreSQL
(`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`). Les autres tests n'en ont pas besoin.

## Migrations Flyway

| Migration | Contenu |
|---|---|
| `V1` | Profils budgétaires et journaux d'audit |
| `V2` | Coffres |
| `V3` | Grand livre et intentions de verrouillage |
| `V4` | Consentements, recommandations et index |
| `V5` | Durée des défis SCA et tentatives échouées |
| `V6` | Contraintes transactionnelles du grand livre |
| `V7` | Anonymisation compatible avec les clés étrangères différées |
