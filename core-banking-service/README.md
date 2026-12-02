# Core Banking Service — V2

API bancaire interne construite avec **Java 17**, **Spring Boot 3**, **PostgreSQL** et **Flyway**.

> **Périmètre V2** : virements entre comptes, idempotence des opérations, historique paginé, consultation du ledger, authentification HTTP Basic et cycle de vie des comptes.

---

## Table des matières

1. [Architecture](#architecture)
2. [Variables d'environnement](#variables-denvironnement)
3. [Lancement](#lancement)
4. [Authentification](#authentification)
5. [Routes API V1](#routes-api-v1)
6. [Routes API V2](#routes-api-v2)
7. [Idempotence](#idempotence)
8. [Cycle de vie des comptes](#cycle-de-vie-des-comptes)
9. [Migration V1 → V2](#migration-v1--v2)
10. [Tests](#tests)
11. [Swagger](#swagger)

---

## Architecture

```
src/main/java/com/banking/corebanking/
├── account/          AccountController, AccountService, AccountRepository, Account, AccountStatus…
├── transaction/      TransactionController (V1), TransactionControllerV2, TransactionServiceV2…
├── transfer/         TransferController, TransferService, TransferRepository, Transfer…
├── ledger/           LedgerService, LedgerQueryService, LedgerControllerV2, LedgerTransaction…
├── idempotency/      IdempotencyService, IdempotencyRepository, IdempotencyRecord
├── config/           SecurityConfig, OpenApiConfig
└── exception/        GlobalExceptionHandler + exceptions métier
```

---

## Variables d'environnement

| Variable | Obligatoire | Défaut | Description |
|---|---|---|---|
| `BANKING_ADMIN_USERNAME` | Non | `admin` | Nom d'utilisateur ADMIN |
| `BANKING_ADMIN_PASSWORD` | **Oui** | — | Mot de passe ADMIN |
| `BANKING_OPERATOR_USERNAME` | Non | `operator` | Nom d'utilisateur OPERATOR |
| `BANKING_OPERATOR_PASSWORD` | **Oui** | — | Mot de passe OPERATOR |
| `SPRING_DATASOURCE_URL` | Non | `jdbc:postgresql://localhost:5432/core_banking` | URL JDBC PostgreSQL |
| `SPRING_DATASOURCE_USERNAME` | Non | `banking` | Utilisateur base de données |
| `SPRING_DATASOURCE_PASSWORD` | **Oui** | aucune (le service refuse de démarrer sans) | Mot de passe base de données |
| `PORT` | Non | `8080` | Port d'écoute du serveur |

> **Sécurité** : ne jamais coder les mots de passe en dur. Définissez toujours `BANKING_ADMIN_PASSWORD` et `BANKING_OPERATOR_PASSWORD`.

### Configuration IntelliJ

1. `Run` → `Edit Configurations…`
2. Sélectionnez la configuration `CoreBankingApplication`
3. Ouvrez **Environment variables** et ajoutez :
   ```
   BANKING_ADMIN_PASSWORD=votre-mot-de-passe-admin;BANKING_OPERATOR_PASSWORD=votre-mot-de-passe-operator
   ```
4. Ajoutez si nécessaire : `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`

---

## Lancement

### Via Maven

```bash
export BANKING_ADMIN_PASSWORD=s3cr3t
export BANKING_OPERATOR_PASSWORD=op3r4t0r

mvn spring-boot:run
```

### Via Docker

```bash
docker build -t core-banking .
docker run -p 8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/core_banking \
  -e SPRING_DATASOURCE_USERNAME=banking \
  -e SPRING_DATASOURCE_PASSWORD=banking \
  -e BANKING_ADMIN_PASSWORD=s3cr3t \
  -e BANKING_OPERATOR_PASSWORD=op3r4t0r \
  core-banking
```

---

## Authentification

L'API utilise **HTTP Basic Authentication**. Tous les appels doivent inclure un en-tête `Authorization`.

```bash
# Exemple avec curl (rôle ADMIN)
curl -u admin:s3cr3t http://localhost:8080/api/v1/accounts

# Exemple avec curl (rôle OPERATOR)
curl -u operator:op3r4t0r http://localhost:8080/api/v2/transfers
```

### Droits par rôle

| Route | ADMIN | OPERATOR |
|---|---|---|
| Créer un compte (`POST /api/v1/accounts`) | ✅ | ✅ |
| Consulter des comptes | ✅ | ✅ |
| **Modifier le statut** (`PATCH /api/v1/accounts/{id}/status`) | ✅ | ❌ |
| Dépôt / Retrait | ✅ | ✅ |
| Virement V2 | ✅ | ✅ |
| Consulter l'historique | ✅ | ✅ |
| Consulter le ledger | ✅ | ✅ |
| Swagger UI | ✅ | ✅ |

> **Note V2** : Cette API est destinée aux opérateurs et administrateurs internes. Elle ne fournit pas encore d'authentification client individuelle (OAuth2, JWT, etc.).

> **Changement V2** : Spring Security protège désormais toutes les routes, y compris Swagger. Les appels V1 sans en-tête `Authorization` retournent `401 Unauthorized`.

---

## Routes API V1

Les routes V1 sont préservées. L'`Idempotency-Key` est désormais optionnel sur les dépôts et retraits.

### Comptes

```
POST   /api/v1/accounts                    Créer un compte
GET    /api/v1/accounts                    Lister tous les comptes
GET    /api/v1/accounts/{id}               Détails d'un compte
GET    /api/v1/accounts/customer/{cid}     Comptes d'un client
GET    /api/v1/accounts/{id}/balance       Solde d'un compte
PATCH  /api/v1/accounts/{id}/status        Modifier le statut (ADMIN seulement)
POST   /api/v1/accounts/{id}/deposit       Dépôt
POST   /api/v1/accounts/{id}/withdraw      Retrait
GET    /api/v1/accounts/{id}/transactions  Historique V1 (non paginé)
```

### Exemple — Créer un compte

```json
POST /api/v1/accounts
Authorization: Basic YWRtaW46czNjcjN0

{
  "accountNumber": "MA001234567890",
  "customerId": "550e8400-e29b-41d4-a716-446655440000",
  "accountType": "CHECKING",
  "currency": "MAD"
}
```

### Exemple — Dépôt avec idempotence

```bash
POST /api/v1/accounts/{id}/deposit
Authorization: Basic b3BlcmF0b3I6b3AzcjR0MHI=
Idempotency-Key: dep-2026-001

{
  "amount": 1000.00,
  "description": "Dépôt initial"
}
```

---

## Routes API V2

### Virements

```
POST /api/v2/transfers        Effectuer un virement (Idempotency-Key obligatoire)
GET  /api/v2/transfers/{id}   Consulter un virement
```

#### Exemple — Virement

```bash
POST /api/v2/transfers
Authorization: Basic b3BlcmF0b3I6b3AzcjR0MHI=
Idempotency-Key: vir-2026-001-uuid

{
  "sourceAccountId": "550e8400-e29b-41d4-a716-446655440001",
  "destinationAccountId": "550e8400-e29b-41d4-a716-446655440002",
  "amount": 250.00,
  "description": "Virement loyer novembre"
}
```

**Réponse 201 Created :**

```json
{
  "id": "a1b2c3d4-...",
  "sourceAccountId": "550e8400-...",
  "destinationAccountId": "550e8400-...",
  "amount": 250.00,
  "currency": "MAD",
  "description": "Virement loyer novembre",
  "status": "COMPLETED",
  "createdAt": "2026-11-10T16:30:00Z"
}
```

**Codes d'erreur :**

| Code | Cause |
|---|---|
| 400 | Requête invalide (montant négatif, champs manquants, etc.) |
| 400 | `Idempotency-Key` absent |
| 401 | Non authentifié |
| 404 | Compte source ou destination introuvable |
| 409 | Compte inactif, devises différentes, même source/destination, solde insuffisant, clé d'idempotence réutilisée avec un autre corps |

### Historique paginé

```
GET /api/v2/transactions
GET /api/v2/accounts/{id}/transactions
```

**Paramètres de requête :**

| Paramètre | Type | Description |
|---|---|---|
| `accountId` | UUID | Filtrer par compte (pour `/api/v2/transactions`) |
| `type` | String | `DEPOSIT`, `WITHDRAWAL`, `TRANSFER_DEBIT`, `TRANSFER_CREDIT` |
| `from` | ISO 8601 | Date/heure de début |
| `to` | ISO 8601 | Date/heure de fin |
| `page` | int | Numéro de page (défaut : 0) |
| `size` | int | Taille de page (défaut : 20, max : 100) |

**Exemple :**

```bash
GET /api/v2/accounts/550e8400-.../transactions?type=TRANSFER_DEBIT&from=2026-01-01T00:00:00Z&page=0&size=10
Authorization: Basic YWRtaW46czNjcjN0
```

### Ledger (lecture seule)

```
GET /api/v2/ledger/transactions/{id}      Transaction ledger et ses écritures
GET /api/v2/accounts/{id}/ledger-entries  Écritures ledger d'un compte (paginé)
```

**Paramètres de pagination :** `page` (défaut : 0), `size` (défaut : 20, max : 100)

---

## Idempotence

| Cas | Comportement |
|---|---|
| Première utilisation de la clé | Exécute l'opération et enregistre le résultat |
| Même clé + même requête | Retourne le résultat initial sans rejouer |
| Même clé + requête différente | `409 Conflict` |
| Opération qui échoue | La clé n'est pas enregistrée (rollback) |
| Appel V1 sans clé | Comportement V1 inchangé (pas d'idempotence) |

La clé d'idempotence est **obligatoire** pour les virements V2 et **optionnelle** pour les dépôts et retraits V1/V2.

---

## Cycle de vie des comptes

```
ACTIVE ──→ BLOCKED ──→ ACTIVE
       ↘            ↗
        ──→ CLOSED (terminal)
```

**Règles :**
- `ACTIVE` → `BLOCKED` ou `CLOSED`
- `BLOCKED` → `ACTIVE` ou `CLOSED`
- `CLOSED` → aucune transition possible
- Fermeture impossible si le solde est non nul
- Toute opération financière (dépôt, retrait, virement) est refusée sur un compte `BLOCKED` ou `CLOSED`
- Les transitions invalides retournent `409 Conflict`

> **Réservé à ADMIN** : la modification de statut (`PATCH /api/v1/accounts/{id}/status`) n'est accessible qu'aux administrateurs.

---

## Migration V1 → V2

La migration V2 (`V2__v2_features.sql`) est additive et non destructive :

1. **Extension des contraintes CHECK** sur `ledger_transaction` et `bank_transaction` pour inclure les nouveaux types (`TRANSFER`, `TRANSFER_DEBIT`, `TRANSFER_CREDIT`).
2. **Nouvelle colonne** `transfer_reference` sur `bank_transaction` (nullable, ne casse pas les lignes existantes).
3. **Nouvelle table** `transfer` pour les virements.
4. **Nouvelle table** `idempotency_record` pour la gestion des clés d'idempotence.
5. **Nouveaux index** pour les recherches paginées.

Flyway applique automatiquement cette migration au démarrage. Les données V1 sont conservées intactes.

```bash
# Vérifier l'état des migrations
mvn flyway:info -DSPRING_DATASOURCE_URL=... -DSPRING_DATASOURCE_USERNAME=... -DSPRING_DATASOURCE_PASSWORD=...
```

---

## Tests

### Tests unitaires (sans base de données)

```bash
# Exécuter tous les tests unitaires
mvn test -Dtest="!TransferIntegrationTest" \
         -DBANKING_ADMIN_PASSWORD=test-admin \
         -DBANKING_OPERATOR_PASSWORD=test-op
```

**Résultats attendus :** 31 tests, 0 échec.

| Classe de test | Tests | Description |
|---|---|---|
| `AccountServiceTest` | 14 | Création, dépôt, retrait, historique, transitions de statut |
| `LedgerServiceTest` | 2 | Équilibre comptable (dépôts/retraits + virements) |
| `TransactionServiceV2Test` | 4 | Pagination, filtres, limite de taille |
| `TransferServiceTest` | 11 | Virements, idempotence, cas d'erreur |

### Tests d'intégration PostgreSQL

> ⚠️ **Prérequis** : une base PostgreSQL dédiée aux tests doit être disponible.

```bash
# Créer la base de test
psql -U postgres -c "CREATE DATABASE core_banking_test;"
psql -U postgres -c "CREATE USER banking WITH PASSWORD 'banking';"
psql -U postgres -c "GRANT ALL PRIVILEGES ON DATABASE core_banking_test TO banking;"

# Exécuter les tests d'intégration
mvn test -Dspring.profiles.active=integration \
         -DSPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/core_banking_test \
         -DSPRING_DATASOURCE_USERNAME=banking \
         -DSPRING_DATASOURCE_PASSWORD=banking \
         -DBANKING_ADMIN_PASSWORD=admin-test \
         -DBANKING_OPERATOR_PASSWORD=operator-test
```

Les tests d'intégration vérifient :
- Application de la migration V2 sans perte de données
- Persistance atomique du virement, des transactions et du ledger
- Contrainte d'unicité sur la clé d'idempotence en base

---

## Swagger

L'interface Swagger est accessible à : **http://localhost:8080/swagger-ui.html**

Authentification requise : cliquez sur **Authorize** et entrez vos identifiants HTTP Basic.

---

## Résumé des modifications V2

### Nouveaux fichiers

| Fichier | Description |
|---|---|
| `V2__v2_features.sql` | Migration Flyway V2 |
| `transfer/Transfer.java` | Entité virement |
| `transfer/TransferService.java` | Logique métier des virements |
| `transfer/TransferController.java` | Routes `POST/GET /api/v2/transfers` |
| `idempotency/IdempotencyRecord.java` | Entité idempotence |
| `idempotency/IdempotencyService.java` | Service d'idempotence générique |
| `ledger/LedgerTransactionType.java` | Enum DEPOSIT/WITHDRAWAL/TRANSFER |
| `ledger/LedgerQueryService.java` | Service de lecture ledger V2 |
| `ledger/LedgerControllerV2.java` | Routes ledger V2 |
| `transaction/TransactionServiceV2.java` | Service transactions paginées |
| `transaction/TransactionControllerV2.java` | Routes historique V2 |
| `config/SecurityConfig.java` | Spring Security HTTP Basic |
| `exception/IdempotencyConflictException.java` | Exception idempotence |
| `exception/InvalidAccountStatusTransitionException.java` | Exception cycle de vie |
| `exception/CurrencyMismatchException.java` | Exception devise |

### Fichiers modifiés

| Fichier | Modification |
|---|---|
| `pom.xml` | Ajout Spring Security |
| `AccountService.java` | Idempotence, cycle de vie, refactoring deposit/withdraw |
| `AccountController.java` | Idempotency-Key optionnel sur deposit/withdraw |
| `Transaction.java` | Champ `transferReference` |
| `TransactionType.java` | Ajout `TRANSFER_DEBIT`, `TRANSFER_CREDIT` |
| `TransactionRepository.java` | Query paginée avec filtres |
| `LedgerTransaction.java` | Utilise `LedgerTransactionType` au lieu de `TransactionType` |
| `LedgerService.java` | Ajout `recordTransfer()` |
| `LedgerEntryRepository.java` | Ajout findByAccountId, findByLedgerTransactionId |
| `LedgerTransactionRepository.java` | Étend JpaRepository |
| `GlobalExceptionHandler.java` | Gestion des nouvelles exceptions |
| `OpenApiConfig.java` | Schéma HTTP Basic pour Swagger |
