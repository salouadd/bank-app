# NeoBank en local, sans Docker

Ces scripts lancent toute la plateforme directement sur Windows : Kafka et les 6 services Spring Boot, avec
**les mêmes variables que `docker-compose.yml`** (sauf `localhost` à la place des noms de conteneurs).
Le guide [`TESTS-FONCTIONNELS.md`](../../TESTS-FONCTIONNELS.md) s'applique ensuite tel quel.

| Script | Rôle | Quand |
|---|---|---|
| `setup-local.ps1` | vérifie `.env`, génère les clés JWT, crée les 5 bases et leurs utilisateurs dans votre PostgreSQL | une fois (relançable sans risque) |
| `start-local.ps1` | démarre Kafka et Redis, construit et démarre les 6 services dans l'ordre, attend qu'ils soient prêts | à chaque séance |
| `status-local.ps1` | affiche l'état de Kafka, de Redis et de chaque service | à tout moment |
| `kafka-ui-local.ps1` | démarre Kafbat UI, l'interface web de Kafka, sur <http://localhost:8090> (facultatif) | quand on veut voir les messages Kafka |
| `make-admin-local.ps1` | donne le rôle ADMIN à un utilisateur inscrit (remplace `infra/make-admin.sh`) | une fois par admin |
| `stop-local.ps1` | arrête tout ce que `start-local.ps1` a lancé | en fin de séance |

## Prérequis (une seule fois)

1. **Java 21** (déjà installé : Temurin).
2. **PostgreSQL** démarré (le vôtre, dans `C:\pgsql`) :
   ```powershell
   C:\pgsql\bin\pg_ctl -D C:\pgsql\data start
   ```
3. **Kafka** : télécharger le binaire `kafka_2.13-4.x.tgz` (pas le `-src`) sur <https://kafka.apache.org/downloads>,
   puis le décompresser pour obtenir `C:\kafka\libs`, `C:\kafka\config`... :
   ```powershell
   cd $HOME\Downloads
   tar -xzf kafka_2.13-4.4.0.tgz
   Move-Item kafka_2.13-4.4.0 C:\kafka
   ```
   (Autre dossier possible : passer `-KafkaHome <dossier>` à `start-local.ps1`.)
4. **Redis** (facultatif, pour la limite de débit du gateway) : télécharger
   `Redis-<version>-Windows-x64-msys2.zip` sur <https://github.com/redis-windows/redis-windows/releases>
   et le décompresser pour obtenir `C:\redis\redis-server.exe` (installé ici : Redis 8.12.0).
   Sans Redis, la plateforme démarre quand même, sans limite de débit.
   (Autre dossier possible : passer `-RedisHome <dossier>` à `start-local.ps1`.)
5. **Kafbat UI** (facultatif, interface web de Kafka) : télécharger `api-v<version>.jar` sur
   <https://github.com/kafbat/kafka-ui/releases> et l'enregistrer sous `C:\kafka-ui\kafka-ui.jar` (installé ici : v1.5.1).
   Cette version exige **Java 25** : décompresser un JRE Temurin 25 (zip, <https://adoptium.net>) dans
   `C:\kafka-ui\jre` ; le script l'utilise, et le Java 21 des services reste inchangé.
6. **`.env`** rempli à la racine (le même que pour Docker : `Copy-Item .env.example .env`, puis les mots de passe).
7. **Git for Windows** (pour générer les clés JWT si elles n'existent pas encore).

## Utilisation

Depuis la racine du projet (`C:\Users\bnsal\Downloads\devsecops`) :

```powershell
# Une seule fois : demande le mot de passe du superutilisateur "postgres"
powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1

# À chaque séance (1re fois : quelques minutes de construction ; ensuite -SkipBuild pour aller plus vite)
powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1
powershell -ExecutionPolicy Bypass -File infra\local\status-local.ps1

# ... tests : TESTS-FONCTIONNELS.md ...

powershell -ExecutionPolicy Bypass -File infra\local\stop-local.ps1
```

Options utiles de `start-local.ps1` :

| Option | Effet |
|---|---|
| `-SkipBuild` | réutilise les jars déjà construits (à éviter si vous avez modifié du code) |
| `-KafkaHome D:\outils\kafka` | Kafka ailleurs que dans `C:\kafka` |
| `-NoKafka` | sans Kafka : tout marche sauf les notifications |
| `-RedisHome D:\outils\redis` | Redis ailleurs que dans `C:\redis` |
| `-NoRedis` | sans Redis : pas de limite de débit dans le gateway |
| `-PgPort 5433` | PostgreSQL sur un autre port (même option pour `setup-local.ps1` et `make-admin-local.ps1`) |

## Différences avec Docker

| | Docker (`docker compose up`) | Local (ces scripts) |
|---|---|---|
| Adresses entre services | `http://identity-service:8081`... | `http://localhost:8081`... |
| Ports des services | seul 8080 publié | **tous** joignables sur la machine (8081 à 8086) : on peut contourner le gateway, à ne faire que pour déboguer |
| Limite de débit du gateway | oui (Redis) | oui si Redis est dans `C:\redis` (sinon `RATE_LIMIT_ENABLED=false`) ; compteurs effacés : `C:\redis\redis-cli.exe FLUSHALL` |
| Logs | JSON | texte, avec `[traceId]`, dans `infra\local\logs\<service>.log` |
| Pièces KYC | volume Docker | `infra\local\data\kyc\` (hors Git) |
| Premier admin | `sh infra/make-admin.sh <email>` | `infra\local\make-admin-local.ps1 -Email <email>` |

Le mode local vérifie donc le fonctionnement de l'application, pas le montage Docker (réseau, healthchecks) :
un `docker compose up` reste à faire sur une machine avec Docker.

## Dans TESTS-FONCTIONNELS.md

- Étape 0 : remplacée par `setup-local.ps1` puis `start-local.ps1`.
- Étape 2, rôle ADMIN : remplacer `bash infra/make-admin.sh $adminEmail` par
  ```powershell
  powershell -ExecutionPolicy Bypass -File infra\local\make-admin-local.ps1 -Email $adminEmail
  ```
- Étape 11, retrouver le `traceId` dans les logs :
  ```powershell
  Select-String -Path infra\local\logs\*.log -Pattern "test-e2e-$run" | Select-Object -First 10
  ```

## En cas de problème

| Symptôme | Solution |
|---|---|
| « PostgreSQL ne répond pas » | `C:\pgsql\bin\pg_ctl -D C:\pgsql\data start` |
| « Ports déjà occupés » | une plateforme tourne déjà : `stop-local.ps1` ; sinon `netstat -ano \| findstr :8081` puis `taskkill /PID <pid> /F` |
| Un service « n'est pas prêt » | le script affiche la fin de son journal ; détail dans `infra\local\logs\<service>.log` |
| Flyway : « aucun schéma n'a été sélectionné » / « must be owner of table », ou `setup-local.ps1` signale « des restes d'anciens essais » | la base existait déjà avec des tables d'un autre utilisateur (ancien essai) : `stop-local.ps1`, puis `setup-local.ps1 -Reinitialiser` (recrée seulement ces bases, après confirmation `OUI`) |
| Kafka ne redémarre pas | arrêter avec `stop-local.ps1`, supprimer `infra\local\data\kafka\` (les notifications déjà enregistrées restent en base), relancer |
| Remettre les données à zéro | `stop-local.ps1`, supprimer les 5 bases en tant que `postgres` et `infra\local\data\`, puis `setup-local.ps1` |
