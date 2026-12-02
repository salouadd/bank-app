# Notification Service

![CI](https://github.com/Eti-Hack/notification-service-perso/actions/workflows/devsecops.yml/badge.svg)

Microservice **Notification** de la plateforme bancaire numérique (neobank).
Service **piloté par les événements Kafka** : il consomme les événements publiés par les
autres services (paiement, fraude, carte, crédit, identité) et envoie les notifications
correspondantes (email / SMS / push).

> Partie du projet DevSecOps — architecture microservices : Spring Boot · PostgreSQL · Kafka · Docker · CI/CD DevSecOps.

---

## 1. Rôle du service

Le service informe l'utilisateur lors des événements clés de sa vie bancaire. Il est **consommateur
final** dans l'architecture : il réagit aux événements, ne fait aucun appel bloquant, et ne publie
aucun événement métier. Ainsi, une panne du service Notification ne bloque jamais un virement
(**dégradation gracieuse**).

- **Base de données dédiée** : `notification_db` (principe *database per service*).
- **Seule API publique** : `GET /notifications/{userId}` (historique), appelée via le gateway
  (`/api/notifications/**`). Notification **vérifie lui-même le JWT** d'Identity (RS256, `iss`, `aud`) :
  un utilisateur ne lit que ses notifications (claim `userId`), un `ROLE_ADMIN` lit tout. Les en-têtes
  `X-User-*` ne donnent aucun droit (voir `CONTRAT.md` §2).
- **Règle de sécurité** : aucune donnée sensible en clair dans un message sortant
  (pas de solde, de montant exact, ni de numéro de carte).

## 2. Événements consommés

| Topic Kafka            | Action                                        |
|------------------------|-----------------------------------------------|
| `payment.completed`    | Confirmer le paiement                         |
| `payment.failed`       | Notifier l'échec du paiement                  |
| `fraud.detected`       | Alerter d'une activité suspecte               |
| `card.blocked`         | Alerter du blocage de carte (SMS)             |
| `loan.approved`        | Notifier l'approbation du crédit              |
| `loan.rejected`        | Notifier le rejet du crédit                   |
| `user.registered`      | Message de bienvenue                          |
| `notification.requested` | Point d'entrée générique de notification    |

**Résilience** : chaque message en échec est réessayé (retry avec backoff), puis publié sur un
**dead-letter topic** `<topic>.dlt` pour investigation manuelle.

## 3. Stack technique

| Élément       | Choix                                   |
|---------------|-----------------------------------------|
| Langage       | Java 21 (Temurin LTS)                   |
| Framework     | Spring Boot 4.1.2                       |
| Build         | Maven                                   |
| Persistance   | PostgreSQL 16                           |
| Messagerie    | Apache Kafka (KRaft)                    |
| Migrations    | Flyway                                  |
| Conteneur     | Docker (multi-stage) + healthcheck      |
| Tests         | JUnit 5, Mockito, Spring Security Test  |

## 4. Démarrage

**Plateforme complète** (recommandé) : depuis la racine du dépôt, `docker compose up -d --build`.
Notification y est joignable uniquement par le réseau interne et via le gateway (`http://localhost:8080/api/notifications/...`).

**Notification seul, pour le développement** : le `docker-compose.yml` de ce dossier lance PostgreSQL,
Kafka, l'UI Kafka et le service. Prérequis : **Docker**, et un fichier `notification-service/.env`
(non versionné) avec `NOTIF_DB_PASSWORD=<mot de passe local>`. Aucun mot de passe n'est écrit dans le Compose.

```bash
docker compose up -d --build
curl http://localhost:8084/actuator/health  # -> {"status":"UP"}
```

Pour lancer uniquement l'infra et exécuter l'application depuis le code (variables d'environnement :
`SPRING_DATASOURCE_PASSWORD` obligatoire, `JWKS_URI` vers un Identity qui tourne) :

```bash
docker compose up -d postgres kafka kafka-ui
./mvnw spring-boot:run
```

**Ports** (publiés sur `127.0.0.1` seulement) : app `8084` · Kafka `29092` · UI Kafka `8085`.
PostgreSQL n'est pas publié.

### Image Docker publiée

L'image est publiée sur Docker Hub : **[`et1enne/notification-service`](https://hub.docker.com/r/et1enne/notification-service)**.

```bash
# Récupérer la dernière image
docker pull et1enne/notification-service:latest

# La lancer (nécessite PostgreSQL et Kafka accessibles — voir docker-compose)
docker run -p 127.0.0.1:8084:8084 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://<host>:5432/notification_db \
  -e SPRING_DATASOURCE_USERNAME=notif -e SPRING_DATASOURCE_PASSWORD=<mot de passe> \
  -e KAFKA_BOOTSTRAP=<host>:29092 \
  -e JWKS_URI=http://<identity>:8081/.well-known/jwks.json \
  et1enne/notification-service:latest
```

Tags disponibles : `latest` (dernière version de `main`) et `<sha>` (traçabilité par commit).
L'image est construite et poussée automatiquement par le job `publish-image` du pipeline, après
succès des tests et des scans de sécurité.

### Configuration (variables d'environnement)

Le service ne contient **ni base ni broker** : il s'y connecte. Le mot de passe de la base n'a
**aucune valeur par défaut** : sans lui, le service refuse de démarrer. En production, il vient d'un
secret, jamais d'un fichier versionné.

| Variable                     | Rôle                                   | Défaut                                               |
|------------------------------|----------------------------------------|------------------------------------------------------|
| `SPRING_DATASOURCE_URL`      | URL JDBC de PostgreSQL                 | `jdbc:postgresql://localhost:5432/notification_db`   |
| `SPRING_DATASOURCE_USERNAME` | Utilisateur de la base                 | `notif`                                              |
| `SPRING_DATASOURCE_PASSWORD` | Mot de passe (**obligatoire**)         | aucun                                                |
| `KAFKA_BOOTSTRAP`            | Adresse du broker Kafka                | `localhost:29092`                                    |
| `JWKS_URI`                   | Clés publiques d'Identity              | `http://localhost:8081/.well-known/jwks.json`        |
| `JWT_ISSUER` / `JWT_AUDIENCE`| Valeurs attendues dans le JWT          | `identity-service` / `neobank-api`                   |

Le schéma de la base est créé automatiquement au démarrage par **Flyway** — aucune action manuelle.

## 5. Tester

```bash
./mvnw test      # tests unitaires et web (contrôleur + sécurité JWT) — sans Docker ni base
```

Test manuel de bout en bout (via l'UI Kafka sur http://localhost:8085) :

1. Publier sur `payment.completed` :
   ```json
   { "paymentId": "pay-001", "userId": "user-42", "status": "COMPLETED" }
   ```
2. Logs : « Événement reçu » → « Notification ENVOYÉE ».
3. `GET http://localhost:8080/api/notifications/user-42` (via le gateway, avec le JWT de `user-42` en
   `Authorization: Bearer ...`) → la notification en JSON. Sans JWT : 401 ; avec le JWT d'un autre utilisateur : 403.

Test de résilience : publier un message **invalide** sur `payment.completed` → le service réessaie,
puis le topic `payment.completed.dlt` apparaît avec le message raté.

## 6. Pipeline CI/CD — DevSecOps

Défini dans `.github/workflows/devsecops.yml`, déclenché à chaque push / pull request.
Les jobs suivent le principe **shift-left** (contrôles rapides d'abord) :

| Job            | Outil                | Rôle                                               |
|----------------|----------------------|----------------------------------------------------|
| `secrets-scan` | Gitleaks             | Détection de secrets                               |
| `sast`         | Semgrep              | Analyse statique du code (SAST)                    |
| `build-test`   | Maven                | Build + tests + SBOM                               |
| `sca`          | Trivy (fs)           | Vulnérabilités des dépendances (SCA)              |
| `image-scan`   | Trivy (image)        | Vulnérabilités de l'image Docker                   |
| `dast`         | OWASP ZAP            | Test de l'application en marche (DAST)             |
| `publish-image`| Docker Buildx        | Publication de l'image (sur `main`, après scans)   |

**Durcissement** : toutes les actions GitHub sont **épinglées par SHA de commit** (sécurité de la
chaîne d'approvisionnement), et le `GITHUB_TOKEN` est en **moindre privilège** (`contents: read`).
En local, un hook **pre-commit** (Gitleaks) bloque tout secret avant un commit.

## 7. Structure du projet

```
src/main/java/com/example/notificationservice
├── domain      # Channel, NotificationStatus, Notification
├── repository  # NotificationRepository
├── service     # NotificationService (persistance + envoi)
├── event       # records des événements consommés
├── listener    # @KafkaListener par famille d'événements
├── config      # KafkaErrorHandlingConfig (retry + dead-letter topic)
└── api         # NotificationController (GET /notifications/{userId})

src/main/resources/db/migration   # scripts Flyway
.github/workflows/devsecops.yml   # pipeline CI/CD DevSecOps
Dockerfile · docker-compose.yml   # conteneurisation
```
### Pipeline Jenkins (pour l'équipe)

Un fichier `Jenkinsfile` équivalent est fourni à la racine du dépôt, en syntaxe déclarative,
pour l'intégration au **pipeline Jenkins de l'équipe** (cf. System Design). Il reprend les mêmes
étapes : Gitleaks, Semgrep (SAST), build + tests, Trivy (SCA + image), OWASP ZAP (DAST).

> La CI **GitHub Actions** ci-dessus est la CI de ce dépôt (validation continue). Le **Jenkinsfile**
> est le pipeline cible côté projet ; il construit et scanne l'image mais ne la publie pas (la
> publication vers le registre de l'organisation est gérée par l'infrastructure d'équipe).
