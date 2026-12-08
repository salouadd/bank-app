cl# Guide de l'application web NeoBank (Tadbir)

Ce guide explique **comment fonctionne l'application web** : ce que fait chaque page, quel microservice se cache derrière, dans quel ordre l'utiliser et comment observer ce qui se passe dans les conteneurs.

> Démarrage de la plateforme : voir [README.md](README.md). Scénario de test en ligne de commande : voir [TESTS-FONCTIONNELS.md](TESTS-FONCTIONNELS.md).

---

## Sommaire

1. [Vue d'ensemble](#1-vue-densemble)
2. [Le parcours d'une requête](#2-le-parcours-dune-requête)
3. [Accéder à l'application](#3-accéder-à-lapplication)
4. [Les deux rôles : client et administrateur](#4-les-deux-rôles--client-et-administrateur)
5. [L'espace client, page par page](#5-lespace-client-page-par-page)
6. [L'espace administrateur, page par page](#6-lespace-administrateur-page-par-page)
7. [Scénario complet pas à pas](#7-scénario-complet-pas-à-pas)
8. [Session et sécurité côté navigateur](#8-session-et-sécurité-côté-navigateur)
9. [Observer l'application dans les conteneurs](#9-observer-lapplication-dans-les-conteneurs)
10. [Limites en environnement local](#10-limites-en-environnement-local)
11. [Glossaire](#11-glossaire)
12. [Annexe : routes API appelées par l'interface](#12-annexe--routes-api-appelées-par-linterface)

---

## 1. Vue d'ensemble

NeoBank est une banque en ligne découpée en **microservices**. L'interface web est **une seule application React** qui couvre tous les services.

| Page de l'interface | Microservice | Rôle du service |
|---|---|---|
| Inscription, connexion, Paramètres, KYC | `identity-service` (8081) | Utilisateurs, mots de passe, émission des JWT, pièces d'identité |
| Tableau de bord, Comptes | `core-banking-service` (8082) | Comptes bancaires, soldes, dépôts, retraits, historique |
| Virements, Bénéficiaires | `payment-service` (8083) | Virements internes, SEPA et instantanés, carnet de bénéficiaires |
| Notifications | `notification-service` (8084) | Alertes créées à partir des événements Kafka |
| Coach financier | `financial-coach-service` (8086) | Budget, coffres d'épargne, recommandations, analyse IA |

Autour de ces services :

| Composant | Rôle |
|---|---|
| `frontend` (port **3000**) | Nginx qui sert l'application React et transmet les appels `/api/...` à la gateway |
| `api-gateway` (port **8080**) | Point d'entrée unique : vérifie le JWT, contrôle les droits admin, limite le débit, route vers le bon service |
| `postgres` | Une base par service (`identity_db`, `core_banking`, `payments`, …) |
| `kafka` | Bus d'événements : un service publie (ex. « virement effectué »), un autre réagit (ex. créer une notification) |
| `redis` | Utilisé par la gateway (limitation du nombre de requêtes) |

Seuls les ports **3000** (interface) et **8080** (gateway, pour Postman) sont accessibles depuis Windows. Les autres services ne sont joignables qu'à l'intérieur du réseau Docker.

---

## 2. Le parcours d'une requête

Exemple : Alice clique sur « Envoyer » pour un virement.

```
 Navigateur (http://localhost:3000)
     │  POST /api/payments/transfers/internal
     │  Authorization: Bearer <JWT>   Idempotency-Key: <uuid>   X-Trace-Id: <uuid>
     ▼
 frontend (Nginx)  ── transmet tout ce qui commence par /api/ ──►
     ▼
 api-gateway
     │  1. vérifie la signature et l'expiration du JWT (clés publiques d'identity-service)
     │  2. vérifie que la route n'est pas réservée aux admins
     │  3. ajoute X-User-Id et X-User-Role à partir du JWT
     ▼
 payment-service
     │  appelle core-banking-service pour débiter Alice et créditer Bob
     │  publie un événement « virement effectué » dans Kafka
     ▼
 notification-service  (écoute Kafka)
     └─ crée une notification pour Alice et pour Bob
```

Points importants :

- **Le navigateur ne parle qu'à la gateway.** Il ne connaît aucune adresse interne (`payment-service:8083`, etc.).
- **L'identité vient du JWT.** Le frontend n'envoie jamais `X-User-Id` lui-même : la gateway le déduit du token, ce qui empêche de se faire passer pour quelqu'un d'autre.
- **`X-Trace-Id`** suit la requête dans tous les services : on le retrouve dans chaque ligne de log.
- **`Idempotency-Key`** protège les opérations d'argent : si le navigateur renvoie deux fois la même requête (double clic, réseau lent), le virement n'est exécuté qu'une fois.

---

## 3. Accéder à l'application

| Quoi | Adresse |
|---|---|
| Interface web | http://localhost:3000 |
| API (Postman, curl) | http://localhost:8080 |
| Santé de la gateway | http://localhost:8080/healthz |

La plateforme doit être démarrée :

```powershell
docker compose up -d
docker compose ps        # tous les services doivent être "running" ou "healthy"
```

---

## 4. Les deux rôles : client et administrateur

| | Client (`ROLE_USER`) | Administrateur (`ROLE_ADMIN`) |
|---|---|---|
| Après connexion | `/dashboard` | `/admin` |
| Peut | Consulter ses comptes, faire des virements, gérer ses bénéficiaires, envoyer ses pièces KYC, utiliser le coach | Voir les clients, ouvrir des comptes, faire des dépôts et retraits, bloquer ou clôturer un compte, valider les KYC |
| Ne peut pas | Ouvrir un compte bancaire lui-même | Accéder à l'espace client (les deux espaces sont séparés) |

### Créer le premier administrateur

Aucune page ne permet de devenir admin : c'est volontaire. On inscrit un compte normal puis on change son rôle dans la base.

1. S'inscrire normalement sur `/register` (ex. `admin@test.com`).
2. Passer ce compte en admin.

   PowerShell :
   ```powershell
   docker compose exec postgres psql -U postgres -d identity_db -c "UPDATE users SET role='ROLE_ADMIN' WHERE email=lower('admin@test.com');"
   ```
   Git Bash / Linux :
   ```sh
   sh infra/make-admin.sh admin@test.com
   ```
   Résultat attendu : `UPDATE 1`. `UPDATE 0` signifie que l'email n'existe pas.
3. **Se déconnecter puis se reconnecter** : le rôle est inscrit dans le JWT au moment du login.

Vérifier :
```powershell
docker compose exec postgres psql -U postgres -d identity_db -c "SELECT email, role FROM users;"
```

---

## 5. L'espace client, page par page

Menu du haut (ou barre du bas sur mobile) : **Tableau de bord · Comptes · Virements · Bénéficiaires · Coach financier**, plus à droite : thème clair/sombre, Paramètres, cloche de notifications (♧) avec compteur, initiales de l'utilisateur et Déconnexion.

### 5.1 Page d'accueil, inscription, connexion

| Page | Adresse | Ce qu'on y fait |
|---|---|---|
| Accueil | `/` | Présentation. Si on est déjà connecté, redirection automatique vers son espace |
| Inscription | `/register` | Email, mot de passe (**8 à 72 caractères**), prénom, nom. Facultatif : date de naissance, adresse, téléphone |
| Connexion | `/login` | Email + mot de passe → la gateway renvoie un JWT valable **15 minutes** |

Service : `identity-service` (`POST /api/users/register`, `POST /api/users/login`).

### 5.2 Tableau de bord — `/dashboard`

Vue de synthèse :
- vos comptes et leurs soldes ;
- l'activité récente (dernières opérations) ;
- des raccourcis (nouveau virement, documents KYC, …).

Les données viennent de la route `/api/dashboard/{accountId}`, **assemblée par la gateway** : elle interroge en parallèle core-banking (solde, opérations) et notification-service. Si l'un d'eux ne répond pas, la page s'affiche quand même avec les données disponibles (champ `degraded` dans la réponse).

> Un nouveau client voit « Bienvenue chez Tadbir » **sans aucun compte** : c'est normal, seul un administrateur peut ouvrir un compte bancaire.

### 5.3 Comptes — `/accounts` et `/accounts/{id}`

- **Liste** : tous vos comptes, avec IBAN, type, devise, solde et statut.
- **Détail** (clic sur un compte) : solde et **historique des opérations**, paginé, filtrable par type d'opération et par période.

| Type de compte | Devises | Statuts |
|---|---|---|
| `CHECKING` (courant), `SAVINGS` (épargne) | `MAD`, `EUR`, `USD` | `ACTIVE`, `BLOCKED`, `CLOSED` |

| Type d'opération | Signification |
|---|---|
| `DEPOSIT` | Dépôt (fait par un admin) |
| `WITHDRAWAL` | Retrait (fait par un admin) |
| `TRANSFER_DEBIT` | Argent sorti par un virement |
| `TRANSFER_CREDIT` | Argent reçu par un virement |

Service : `core-banking-service`.

### 5.4 Bénéficiaires — `/beneficiaries`

C'est le **répertoire de contacts** des virements : on enregistre une fois « Bob → son IBAN », puis on le choisit dans une liste au lieu de retaper 27 caractères.

Champs : **nom**, **IBAN** (vérifié dès la saisie : une faute de frappe est signalée immédiatement), **BIC** (facultatif, peut rester vide en test).

> Un bénéficiaire est **obligatoire** pour les virements SEPA et instantanés. Il n'est pas utilisé pour un virement « Entre comptes », où l'on tape l'IBAN directement.

Service : `payment-service`.

### 5.5 Virements — `/transfers`, `/transfers/new`, `/transfers/{id}`

**Liste** : tous vos virements avec leur statut. **Détail** : montant, comptes, référence, date et, en cas d'échec, le motif.

**Nouveau virement** :

1. Choisir le **type** :

   | Type | Destinataire | Plafond | Usage |
   |---|---|---|---|
   | **Entre comptes** (`INTERNAL`) | IBAN saisi directement | — | Entre deux clients de NeoBank (ex. Alice → Bob) |
   | **SEPA** | Bénéficiaire enregistré | 10 000 € | Vers une autre banque européenne |
   | **Instantané** | Bénéficiaire enregistré | 5 000 € | Vers une autre banque, immédiat |

2. Choisir le **compte à débiter**, le destinataire, le **montant** et une **référence** (facultative).
3. Un **récapitulatif** s'affiche : vérifier puis confirmer.

| Statut | Signification |
|---|---|
| `PENDING` | En cours de traitement |
| `COMPLETED` | Effectué : les soldes sont à jour |
| `FAILED` | Échoué (solde insuffisant, compte bloqué, plafond dépassé, …) — motif dans le détail |

> Les virements SEPA et instantanés simulent un envoi **vers une autre banque** : l'argent est versé sur un compte technique interne (`NEOBANK-SEPA-OUT`). Pour voir le solde du destinataire augmenter, utilisez **Entre comptes**.

Service : `payment-service`, qui appelle `core-banking-service` pour déplacer l'argent et publie un événement Kafka.

### 5.6 Notifications — `/notifications`

Liste des alertes reçues, par exemple après un virement envoyé ou reçu. Le compteur sur l'icône ♧ indique leur nombre.

| Champ | Valeurs |
|---|---|
| Canal | `EMAIL`, `SMS`, `PUSH` |
| Statut | `PENDING`, `SENT`, `FAILED` |

C'est ici qu'on voit **Kafka** en action : `payment-service` publie un événement, `notification-service` l'écoute et crée l'alerte. Il peut y avoir un délai de quelques secondes après le virement.

### 5.7 Mes documents KYC — `/kyc`

KYC = *Know Your Customer* : la banque doit vérifier l'identité de ses clients.

1. Choisir le **type de document** : passeport, carte nationale d'identité ou permis de conduire.
2. Saisir le **numéro du document** (il sera affiché masqué ensuite).
3. Joindre le **fichier** : PDF, JPG ou PNG.

| Statut | Signification |
|---|---|
| `PENDING` | En attente de vérification par un admin |
| `VERIFIED` | Validé |
| `REJECTED` | Refusé (motif donné par l'admin) |

Les fichiers sont stockés dans le volume Docker `kyc_data`. Accès : lien « Mes documents KYC » depuis le tableau de bord. Service : `identity-service`.

### 5.8 Coach financier — `/coach`

La page comporte cinq sections :

| Section | Ce qu'elle fait |
|---|---|
| **Profil budgétaire** | On indique son revenu ; le coach propose une répartition **Besoins / Envies / Épargne** (en %). Il peut aussi tenter de détecter le salaire dans les opérations du compte |
| **Mes coffres** | Cagnottes d'épargne : nom, type, objectif, jour de transfert automatique. Créer, renommer, supprimer. Le **blocage d'argent** dans un coffre exige un code de sécurité à 6 chiffres (SCA) |
| **Recommandations** | Conseils générés à partir de votre activité |
| **Confidentialité** | Consentement au traitement des données, **export** de ses données et **suppression** (RGPD) |
| **Analyse budgétaire IA** | On saisit ses dépenses par catégorie ; un modèle d'IA les analyse et renvoie des conseils (jusqu'à 30 s) |

Service : `financial-coach-service`. Voir les [limites en local](#10-limites-en-environnement-local) pour l'IA et le code SCA.

### 5.9 Paramètres — `/settings`

- **Apparence** : clair, sombre ou « système » (suit le réglage de l'ordinateur).
- **Profil** : nom, email, rôle, statut, date d'inscription, identifiant client (UUID).
- **Sécurité** : informations sur la session en cours.
- **Confidentialité** : rappel sur les données personnelles.

---

## 6. L'espace administrateur, page par page

| Page | Adresse | Ce qu'on y fait |
|---|---|---|
| **Tableau de bord** | `/admin` | Chiffres clés : clients inscrits, clients **sans compte bancaire**, documents KYC en attente, comptes (actifs, bloqués/clôturés) et actions rapides |
| **Clients** | `/admin/users` | Liste de tous les utilisateurs, avec recherche |
| **Gestion des comptes** | `/admin/accounts` | Voir tous les comptes, **en créer**, changer leur statut, faire des **dépôts et retraits** |
| **Vérification KYC** | `/admin/kyc` | Documents en attente : prévisualiser le fichier, **valider** ou **refuser** avec un motif |
| **Paramètres** | `/admin/settings` | Mêmes réglages que côté client |

### Ouvrir un compte bancaire (`/admin/accounts`)

1. Indiquer le **client** dans le champ `customerId` : c'est son identifiant (UUID), pas son email. Le plus simple : dans `/admin/users`, cliquer sur le lien d'ouverture de compte à côté du client, le champ est alors pré-rempli.
2. Cliquer sur le bouton qui **génère un IBAN** : il crée un IBAN français de démonstration avec une clé de contrôle valide (aucune vraie banque derrière). On peut aussi en saisir un, il sera vérifié.
3. Choisir le **type** (courant ou épargne) et la **devise** (MAD, EUR, USD).
4. Créer.

### Dépôt et retrait

Sur la ligne d'un compte, choisir **Dépôt** ou **Retrait**, saisir le montant et une description. C'est la seule façon de mettre de l'argent sur un compte de test.

### Changer le statut d'un compte

| Statut | Effet |
|---|---|
| `ACTIVE` | Compte utilisable |
| `BLOCKED` | Plus aucun mouvement possible (ex. suspicion de fraude) ; réversible |
| `CLOSED` | Compte clôturé |

> Les routes admin (`/api/accounts`, `/api/accounts/*/deposit`, `/api/accounts/*/withdraw`, `/api/accounts/*/status`, `/api/users/admin/**`) sont **bloquées par la gateway** pour tout JWT sans `ROLE_ADMIN`, même si on les appelle directement avec Postman.

---

## 7. Scénario complet pas à pas

L'ordre compte : sans compte bancaire ni argent, un client ne peut rien faire.

| # | Qui | Où | Action | Résultat attendu |
|---|---|---|---|---|
| 1 | — | `/register` | Créer 3 utilisateurs : **Admin**, **Alice**, **Bob** | 3 comptes utilisateurs |
| 2 | — | PowerShell | Passer Admin en `ROLE_ADMIN` ([§4](#créer-le-premier-administrateur)) | `UPDATE 1` |
| 3 | Admin | `/login` | Se connecter | Redirection vers `/admin` |
| 4 | Admin | `/admin/accounts` | Ouvrir un compte courant EUR pour Alice, puis pour Bob (IBAN généré) | 2 comptes `ACTIVE` |
| 5 | Admin | `/admin/accounts` | **Dépôt** de 2 000 € sur le compte d'Alice | Solde d'Alice : 2 000 € |
| 6 | Alice | `/dashboard` | Se connecter | Son compte et son solde apparaissent |
| 7 | Alice | `/transfers/new` | Type **Entre comptes**, IBAN de Bob, 100 € → confirmer | Statut `COMPLETED` |
| 8 | Alice | `/accounts/{id}` | Ouvrir l'historique | Ligne `TRANSFER_DEBIT` de 100 €, solde 1 900 € |
| 9 | Alice | `/notifications` | Regarder les alertes | Une notification pour le virement |
| 10 | Bob | `/dashboard` | Se connecter | Solde 100 €, ligne `TRANSFER_CREDIT`, notification reçue |
| 11 | Alice | `/kyc` | Envoyer une pièce d'identité | Document `PENDING` |
| 12 | Admin | `/admin/kyc` | Prévisualiser puis **valider** | Document `VERIFIED` chez Alice |
| 13 | Alice | `/coach` | Remplir le profil budgétaire, créer un coffre | Répartition affichée, coffre créé |
| 14 | Alice | `/transfers/new` | Virement de 999 999 € | Refusé : solde insuffisant |
| 15 | Admin | `/admin/accounts` | Bloquer le compte d'Alice, puis Alice retente un virement | Refusé : compte bloqué |

Où trouver l'IBAN de Bob : page **Comptes** de Bob, ou liste des comptes dans `/admin/accounts`.

---

## 8. Session et sécurité côté navigateur

| Règle | Détail |
|---|---|
| Durée de session | Le JWT expire après **15 minutes**. Pas de renouvellement automatique |
| Avertissement | Un bandeau jaune « Votre session expire, reconnectez-vous » apparaît 1 minute avant |
| Expiration | Déconnexion automatique et retour à `/login` |
| Stockage du token | En mémoire, avec une copie en `sessionStorage` pour survivre à un rafraîchissement de page. Jamais en `localStorage` : fermer l'onglet ferme la session |
| Changement de rôle | Pris en compte seulement **après une nouvelle connexion** |
| Erreurs | Chaque erreur affichée contient un `traceId` à rechercher dans les logs |
| En-têtes de sécurité | Nginx ajoute une Content-Security-Policy stricte, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, etc. |

---

## 9. Observer l'application dans les conteneurs

Toutes les commandes se lancent depuis la racine du projet.

### État et logs

| Pour… | Commande |
|---|---|
| L'état de tous les services | `docker compose ps` |
| Suivre les logs d'un service | `docker compose logs -f payment-service` |
| Suivre un virement de bout en bout | `docker compose logs -f api-gateway payment-service core-banking-service notification-service` |
| Les 50 dernières lignes | `docker compose logs --tail 50 identity-service` |
| Retrouver une erreur via son traceId | `docker compose logs payment-service \| Select-String <traceId>` |
| CPU / mémoire | `docker stats` |

Astuce : ouvrez un terminal avec la commande « Suivre un virement », faites un virement dans l'interface et regardez la requête passer de service en service.

### Données

```powershell
# Lister les bases
docker compose exec postgres psql -U postgres -l

# Utilisateurs et rôles
docker compose exec postgres psql -U postgres -d identity_db -c "SELECT email, role, status FROM users;"

# Tables de la banque
docker compose exec postgres psql -U postgres -d core_banking -c "\dt"
```

### Événements Kafka

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic <topic> --from-beginning
```
(`Ctrl+C` pour arrêter.)

### Cycle de vie

| Action | Commande |
|---|---|
| Reconstruire un service après une modification du code | `docker compose up -d --build payment-service` |
| Redémarrer un service | `docker compose restart identity-service` |
| Tout arrêter (données conservées) | `docker compose stop` puis `docker compose start` |
| Supprimer les conteneurs (données conservées) | `docker compose down` |
| **Tout remettre à zéro** (base, KYC, comptes) | `docker compose down -v` ⚠️ il faudra recréer l'admin |

---

## 10. Limites en environnement local

| Fonction | Comportement en local | Pour l'activer |
|---|---|---|
| **Analyse budgétaire IA** | Erreur : la clé d'IA par défaut est factice (`mock-key-for-dev`) | Ajouter `GROQ_API_KEY=<votre clé>` dans `.env`, puis `docker compose up -d financial-coach-service` |
| **Bloquer de l'argent dans un coffre** | Erreur « fournisseur indisponible » : le fournisseur de code SCA est désactivé (`services.sca.enabled=false`) | Nécessite un service SCA externe. Créer / renommer / supprimer un coffre fonctionne |
| **Notifications** | Enregistrées et visibles dans l'interface, mais aucun vrai email ni SMS n'est envoyé | — |
| **Virements SEPA / instantanés** | Simulés : l'argent part vers le compte technique `NEOBANK-SEPA-OUT` | — |

---

## 11. Glossaire

| Terme | Définition |
|---|---|
| **IBAN** | Numéro international d'un compte bancaire, ex. `FR76 3000 6000 0112 3456 7890 189` : code pays (`FR`), clé de contrôle (2 chiffres), numéro de compte national. La clé détecte les fautes de frappe : un IBAN inventé au hasard est refusé |
| **BIC** | Code qui identifie la banque elle-même (ex. `BNPAFRPP`). Facultatif ici |
| **SEPA** | Espace européen de paiement : virements en euros entre banques européennes |
| **KYC** | *Know Your Customer* : vérification de l'identité des clients |
| **JWT** | Jeton signé remis à la connexion ; il contient l'identifiant (`userId`), le rôle et la date d'expiration. Envoyé dans chaque requête (`Authorization: Bearer …`) |
| **Gateway** | Point d'entrée unique de l'API ; vérifie le JWT et route vers le bon service |
| **Kafka** | Bus d'événements entre services |
| **SCA** | *Strong Customer Authentication* : code de confirmation à 6 chiffres pour les opérations sensibles |
| **Idempotency-Key** | Identifiant unique d'une opération d'argent ; empêche qu'elle soit exécutée deux fois |
| **traceId** | Identifiant d'une requête, présent dans les logs de tous les services qu'elle traverse |

---

## 12. Annexe : routes API appelées par l'interface

Toutes passent par la gateway (`http://localhost:8080`). 🔒 = réservé aux administrateurs.

| Domaine | Méthode et route | Utilisée par |
|---|---|---|
| Identité | `POST /api/users/register` | Inscription |
| | `POST /api/users/login` | Connexion |
| | `GET /api/users/me` | Paramètres, profil |
| | `GET /api/users/admin` 🔒 | Admin › Clients |
| KYC | `POST /api/kyc/upload` | Envoi d'un document |
| | `GET /api/kyc/documents` | Mes documents |
| | `GET /api/kyc/admin/pending` | Admin › KYC |
| | `GET /api/kyc/admin/documents/{id}/file` | Prévisualisation |
| | `PUT /api/kyc/admin/documents/{id}/verify` · `/reject` | Valider / refuser |
| Comptes | `GET /api/accounts/me` | Comptes, tableau de bord |
| | `GET /api/accounts/{id}/balance` | Solde |
| | `GET /api/v2/accounts/{id}/transactions` | Historique |
| | `GET /api/dashboard/{accountId}` | Tableau de bord (agrégé par la gateway) |
| | `GET /api/accounts` · `POST /api/accounts` 🔒 | Admin › liste et création |
| | `POST /api/accounts/{id}/deposit` · `/withdraw` 🔒 | Admin › dépôt, retrait |
| | `PATCH /api/accounts/{id}/status` 🔒 | Admin › statut |
| Paiements | `GET` · `POST /api/payments/beneficiaries` | Bénéficiaires |
| | `POST /api/payments/transfers/internal` · `/sepa` · `/instant` | Nouveau virement |
| | `GET /api/payments/transfers` · `/{id}` | Liste et détail |
| Notifications | `GET /api/notifications/{userId}` | Notifications |
| Coach | `/api/v1/coach/...` (profil, allocation, salaire, recommandations, coffres, consentement, export, analyse IA) | Coach financier |

Pour les champs exacts de chaque requête et réponse, la référence est [CONTRAT.md](CONTRAT.md).
