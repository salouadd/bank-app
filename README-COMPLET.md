# Tadbir (NeoBank) : dossier de présentation complet

> **Une néobanque marocaine en microservices, conçue « sécurité d'abord » selon une démarche DevSecOps.**
> Comptes en dirhams, en euros et en dollars, virements, vérification d'identité, coach financier assisté par
> l'IA et application mobile Android, sur une architecture de 7 microservices Spring Boot, un frontend React,
> PostgreSQL, Kafka et Redis.

Ce document présente le projet **en entier** :

- **ce que fait l'application** : toutes les fonctionnalités, côté client et côté administrateur ;
- **comment elle fonctionne dans le temps** : chronologie d'un parcours client, d'une requête, du démarrage, du projet ;
- **comment elle est protégée** : chaque mesure de sécurité, couche par couche, avec le fichier qui la met en œuvre ;
- **comment on la vérifie** : tests automatiques, chaîne CI/CD, analyses de sécurité ;
- **ce qu'il reste à faire** : les limites connues, sans les cacher.

Chaque affirmation de ce document a été vérifiée dans le code source. Les références de fichiers permettent de
la retrouver.

---

## Sommaire

1. [En une minute](#1-en-une-minute)
2. [Le problème et notre réponse](#2-le-problème-et-notre-réponse)
3. [Les fonctionnalités](#3-les-fonctionnalités)
4. [L'architecture](#4-larchitecture)
5. [Les technologies et pourquoi nous les avons choisies](#5-les-technologies-et-pourquoi-nous-les-avons-choisies)
6. [Chronologie n°1 : le parcours complet d'un client](#6-chronologie-n1--le-parcours-complet-dun-client)
7. [Chronologie n°2 : la vie d'une requête, filtre par filtre](#7-chronologie-n2--la-vie-dune-requête-filtre-par-filtre)
8. [Chronologie n°3 : le démarrage de la plateforme](#8-chronologie-n3--le-démarrage-de-la-plateforme)
9. [Chronologie n°4 : la construction du projet](#9-chronologie-n4--la-construction-du-projet)
10. [La sécurité, dans le détail](#10-la-sécurité-dans-le-détail)
11. [Correspondance avec l'OWASP Top 10](#11-correspondance-avec-lowasp-top-10)
12. [Analyse des menaces (STRIDE)](#12-analyse-des-menaces-stride)
13. [Qualité : tests et chaîne CI/CD](#13-qualité--tests-et-chaîne-cicd)
14. [Lancer l'application](#14-lancer-lapplication)
15. [Scénario de démonstration (15 minutes)](#15-scénario-de-démonstration-15-minutes)
16. [Limites connues et pistes d'amélioration](#16-limites-connues-et-pistes-damélioration)
17. [Glossaire](#17-glossaire)
18. [Pour aller plus loin : les autres documents](#18-pour-aller-plus-loin--les-autres-documents)

---

## 1. En une minute

| | |
|---|---|
| **Quoi** | Une banque en ligne complète : ouverture de compte, vérification d'identité (KYC), comptes multi-devises, virements internes, SEPA et instantanés, notifications, coach budgétaire avec IA, distribution sécurisée de l'application Android |
| **Pour qui** | Des particuliers au Maroc et des Marocains de l'étranger (comptes MAD, EUR et USD) ; une équipe d'administration de la banque |
| **Comment** | 7 microservices Spring Boot 4.1 (Java 21), un API Gateway réactif, un frontend React 18 en TypeScript, une base PostgreSQL par service, Kafka pour les événements, Redis pour la limitation de débit |
| **Sécurité** | JWT RS256 vérifié par **chaque** service, contrôle de propriété anti-IDOR, idempotence des virements, verrous en base, grand livre en partie double, contrôle du contenu réel des fichiers, IA bridée par listes blanches, conteneurs en lecture seule, analyses SAST, SCA et de secrets dans la CI |
| **Qualité** | **475 tests automatiques** (412 côté serveur, 63 côté interface), CI GitHub Actions et pipeline Jenkins |

Ce qui distingue le projet :

1. **La défense en profondeur réelle.** Le gateway vérifie le jeton, puis chaque service le revérifie lui-même.
   Un attaquant qui atteindrait un service en contournant le gateway n'obtiendrait rien.
2. **L'argent ne peut ni disparaître ni être dupliqué.** Clé d'idempotence obligatoire, verrous pessimistes
   pris dans un ordre fixe (pas d'interblocage), contraintes `CHECK (balance >= 0)` en base, grand livre en
   partie double.
3. **Une IA qu'on ne peut pas faire mentir.** Le modèle ne reçoit que des totaux par catégorie, sans aucune
   donnée personnelle. Sa réponse est revérifiée chiffre par chiffre, et le texte affiché au client est écrit
   par le serveur, jamais par le modèle.
4. **Une application mobile qu'on ne peut pas remplacer par un faux.** Un APK n'est accepté que s'il est signé
   par le certificat de la banque, ce qui est vérifié avec la bibliothèque officielle de Google.

---

## 2. Le problème et notre réponse

### Le constat

- Ouvrir un compte bancaire reste souvent lent : déplacement en agence, papiers, délais.
- Les familles réparties entre le Maroc et l'Europe jonglent entre plusieurs banques et plusieurs devises.
- Peu d'outils aident à **comprendre** son budget, au-delà d'une simple liste d'opérations.
- Une banque en ligne est une cible privilégiée des attaquants : vol de compte, fraude au virement, fuite
  de pièces d'identité, fausse application mobile.

### Notre réponse

| Besoin | Réponse de Tadbir |
|---|---|
| Ouvrir un compte sans se déplacer | Inscription en ligne, envoi de la pièce d'identité, validation par un conseiller |
| Gérer plusieurs devises | Comptes en **MAD, EUR et USD**, courants ou d'épargne |
| Envoyer de l'argent | Virements entre clients (immédiats), SEPA (≤ 10 000 €) et instantanés (≤ 5 000 €) |
| Comprendre son budget | Coach financier : règle 50/30/20, détection du salaire, coffres d'épargne, analyse IA |
| Être prévenu | Notifications à chaque événement (inscription, virement réussi ou échoué) |
| Utiliser son téléphone | Application Android téléchargeable depuis l'espace client, avec vérification d'intégrité |
| Avoir confiance | Une sécurité vérifiable à chaque couche (section 10) |

---

## 3. Les fonctionnalités

L'interface est **une seule application React** avec trois espaces : la vitrine publique, l'espace client
et l'espace administrateur. Les deux espaces connectés sont **séparés** : un administrateur n'accède pas à
l'espace client, et inversement (`AdminRoute.tsx`, `ClientRoute.tsx`).

### 3.1 La vitrine publique (`/`)

| Élément | Détail |
|---|---|
| Carrousel d'accueil | 4 diapositives (comptes, transferts familiaux, budget, carte) qui défilent toutes les 5 s, avec photo nette dans un cadre et la même photo floutée en fond. S'arrête au survol, au focus clavier et quand l'onglet est caché. Flèches, points, clavier, glissement du doigt |
| Bande de services | 6 vignettes illustrées qui défilent en continu (virements, devises, coach, carte, ouverture, notifications) |
| Étapes d'ouverture | « Inscrivez-vous / Photographiez votre CIN / Recevez votre IBAN », qui apparaissent en glissant au défilement |
| Accessibilité | Respect du réglage « réduire les animations », contraste AA vérifié par calcul, anneau de focus visible sur tous les fonds, structure ARIA du carrousel |
| Responsive | Menu burger sous 900 px |

Fichiers : `frontend/src/pages/LandingPage.tsx`, `frontend/src/components/home/`.

### 3.2 L'espace client

| Page | Adresse | Ce que le client peut faire | Service derrière |
|---|---|---|---|
| Inscription | `/register` | E-mail, mot de passe (8 à 72 caractères), prénom, nom ; facultatif : date de naissance, adresse, téléphone | identity |
| Connexion | `/login` | Reçoit un jeton valable 15 minutes | identity |
| Tableau de bord | `/dashboard` | Solde, dernières opérations et notifications, **assemblés en parallèle par le gateway** ; la page reste utilisable si un service est en panne (mode dégradé) | gateway → core-banking + notification |
| Comptes | `/accounts`, `/accounts/{id}` | Liste des comptes (IBAN, type, devise, solde, statut) ; historique **paginé et filtrable** par type et par période | core-banking |
| Bénéficiaires | `/beneficiaries` | Carnet de contacts (nom, IBAN, BIC facultatif) ; l'IBAN est vérifié dès la saisie (clé de contrôle modulo 97) | payment |
| Virements | `/transfers`, `/transfers/new`, `/transfers/{id}` | 3 types, récapitulatif avant confirmation, suivi du statut et motif d'échec | payment → core-banking |
| Notifications | `/notifications` | Alertes créées automatiquement à partir des événements Kafka, compteur dans l'en-tête | notification |
| Documents KYC | `/kyc` | Envoi d'une pièce d'identité (passeport, CNI, permis), en PDF, JPG ou PNG ; numéro affiché masqué | identity |
| Coach financier | `/coach` | Profil budgétaire, coffres d'épargne, recommandations, confidentialité, analyse IA | financial-coach |
| Application mobile | `/app` | Téléchargement de l'APK Android, empreinte SHA-256, QR code pour le téléphone, guide d'installation | release |
| Paramètres | `/settings` | Thème clair, sombre ou système ; profil ; informations de session | identity |

#### Les trois types de virement

| Type | Destinataire | Plafond | Comportement |
|---|---|---|---|
| **Entre comptes** (`INTERNAL`) | IBAN d'un autre client de la banque | — | Exécuté immédiatement : débit et crédit dans la même transaction |
| **SEPA** | Bénéficiaire enregistré | **10 000 €** | Débit immédiat vers le compte technique `NEOBANK-SEPA-OUT`, statut `PENDING`, réglé par une tâche planifiée toutes les 30 s ; remboursé automatiquement si la banque destinataire rejette |
| **Instantané** | Bénéficiaire enregistré | **5 000 €** | Exécuté tout de suite, ou rejeté sans débit si la banque destinataire refuse |

Statuts : `PENDING` (en cours), `COMPLETED` (effectué), `FAILED` (échoué, avec motif, par exemple
`REJECTED_BY_BANK`).

#### Le coach financier en détail

| Fonction | Fonctionnement |
|---|---|
| **Profil budgétaire** | Le client indique son revenu ; le coach propose la répartition **50 % besoins / 30 % envies / 20 % épargne**, ou des ratios personnalisés. Les calculs utilisent l'arrondi bancaire, et le reliquat d'arrondi est affecté aux besoins pour que la somme tombe juste au centime |
| **Détection du salaire** | Le coach lit les entrées d'argent du client dans Core Banking, garde celles d'au moins 1 500 MAD, les regroupe par émetteur et cherche une **récurrence mensuelle** (écart de 25 à 35 jours, variation de 10 % au plus) |
| **Coffres d'épargne** | Trois types : `FIXED_EXPENSES` (charges fixes), `SAVINGS` (épargne), `GOAL` (projet). Nom, objectif, jour de virement automatique |
| **Blocage d'argent dans un coffre** | Protégé par une **authentification forte (SCA)** en deux étapes : intention puis confirmation par code. Plafond de 50 000 MAD par opération, défi valable 5 minutes, 5 essais au maximum |
| **Recommandations** | Historique des conseils, avec date d'expiration et purge automatique |
| **Analyse IA des dépenses** | Le client saisit ses dépenses par catégorie ; un grand modèle de langage repère les gaspillages (abonnements superflus, micro-dépenses) et propose jusqu'à 3 conseils chiffrés. **Consentement explicite obligatoire** |
| **Confidentialité** | Donner ou retirer son consentement, **exporter** toutes ses données (droit à la portabilité), **effacer** ses données (droit à l'oubli, loi marocaine 09-08 et RGPD) |

### 3.3 L'espace administrateur

| Page | Adresse | Ce que l'administrateur peut faire |
|---|---|---|
| Tableau de bord | `/admin` | Chiffres clés : clients inscrits, clients **sans compte bancaire**, pièces KYC en attente, comptes actifs, bloqués ou clôturés, actions rapides |
| Clients | `/admin/users` | Liste de tous les utilisateurs avec recherche ; lien direct « ouvrir un compte » |
| Comptes bancaires | `/admin/accounts` | Créer un compte (avec un **IBAN de démonstration généré** et une clé valide), déposer, retirer, **bloquer**, **clôturer** |
| Vérification KYC | `/admin/kyc` | Prévisualiser la pièce, la **valider** (le client passe en statut actif) ou la **refuser** avec un motif |
| Application mobile | `/admin/releases` | Envoyer un APK (barre de progression, annulation), le publier, le révoquer, le télécharger pour le tester, voir le nombre de téléchargements |
| Paramètres | `/admin/settings` | Mêmes réglages que le client |

> **Aucune page ne permet de devenir administrateur.** C'est volontaire : on s'inscrit comme client, puis un
> script passe le compte en `ROLE_ADMIN` directement en base (`infra/make-admin.sh`). Une faille dans
> l'interface ne peut donc pas créer d'administrateur.

### 3.4 La distribution de l'application mobile

| Étape | Qui | Ce qui se passe |
|---|---|---|
| 1. Envoi | Admin | L'APK est contrôlé (section 10.9). S'il est valide, il est enregistré en **brouillon** (`DRAFT`), invisible des clients |
| 2. Test | Admin | L'admin peut télécharger le brouillon pour l'installer sur un téléphone de test |
| 3. Publication | Admin | `DRAFT` → `PUBLISHED` : la version devient visible des clients |
| 4. Téléchargement | Client | Fichier envoyé avec son empreinte SHA-256 dans l'en-tête `X-Checksum-SHA256` ; chaque téléchargement est journalisé |
| 5. Mise à jour | App mobile | `GET /api/releases/check-update?versionCode=N` (public) indique s'il y a une version plus récente et si elle est **obligatoire** |
| 6. Révocation | Admin | Une version défectueuse passe en `REVOKED` : plus personne ne peut la télécharger |

Deux canaux : `STABLE` (tous les clients) et `BETA` (les testeurs voient aussi les versions stables).

### 3.5 Le confort d'utilisation

- **Thème clair, sombre ou système**, choisi avant l'affichage de la page, sans flash.
- **Responsive** : barre d'onglets en bas de l'écran sur téléphone, menu burger sur les écrans étroits, dans les trois espaces.
- **Messages d'erreur en français** avec une **référence** (`traceId`) copiable : le support retrouve la requête exacte dans les journaux.
- **Avertissement d'expiration de session** une minute avant la fin, puis déconnexion automatique.
- **Accès depuis le téléphone** par l'adresse réseau du PC (`npm run dev:lan`).

---

## 4. L'architecture

### 4.1 Vue d'ensemble

```mermaid
flowchart LR
    U[Navigateur / téléphone] -->|HTTPS en production| F[frontend<br/>Nginx + React<br/>:3000]
    F -->|/api/*| G[api-gateway<br/>Spring Cloud Gateway<br/>:8080]
    G --> I[identity-service<br/>:8081]
    G --> C[core-banking-service<br/>:8082]
    G --> P[payment-service<br/>:8083]
    G --> N[notification-service<br/>:8084]
    G --> FC[financial-coach-service<br/>:8086]
    G --> R[release-service<br/>:8087]
    G -.limitation de débit.-> RD[(Redis)]
    P -->|JWT du client| C
    FC -->|JWT du client| C
    I -->|user.registered| K{{Kafka}}
    P -->|payment.completed<br/>payment.failed| K
    K --> N
    FC -->|IA| LLM[(Modèle de langage<br/>API compatible OpenAI)]
    I --- DB1[(identity_db)]
    C --- DB2[(core_banking)]
    P --- DB3[(payments)]
    N --- DB4[(notification_db)]
    FC --- DB5[(coach_db)]
    R --- DB6[(release_db)]
```

### 4.2 Les services

| Service | Port | Base de données | Responsabilité | Il ne fait **pas** |
|---|---|---|---|---|
| `api-gateway` | 8080 | — (Redis) | Point d'entrée unique : routage, vérification du JWT, contrôle des rôles admin, limitation de débit, validation des entrées, CORS, coupe-circuits, tableau de bord agrégé | de logique métier |
| `identity-service` | 8081 | `identity_db` | Inscription, connexion, **émission** des JWT (RS256), clés publiques JWKS, pièces KYC | de gestion d'argent |
| `core-banking-service` | 8082 | `core_banking` | Comptes, soldes, dépôts, retraits, virements, **grand livre**. **Seule source de vérité des soldes** | d'appel à l'extérieur |
| `payment-service` | 8083 | `payments` | Bénéficiaires, ordres de virement (interne, SEPA, instantané), plafonds, règlement SEPA | de stockage de solde |
| `notification-service` | 8084 | `notification_db` | Écoute Kafka et crée les notifications | d'appel aux autres services |
| `financial-coach-service` | 8086 | `coach_db` | Budget, salaire, coffres, SCA, IA, RGPD | de modification des soldes bancaires |
| `release-service` | 8087 | `release_db` | Contrôle, stockage et distribution des APK Android | — |

### 4.3 Les principes d'architecture

1. **Un service = une base.** Aucun service ne lit la base d'un autre ; il passe par son API ou par Kafka.
   Chaque base a son propre utilisateur PostgreSQL, et `REVOKE ALL ON DATABASE ... FROM PUBLIC` empêche les
   autres utilisateurs de s'y connecter (`infra/postgres/init.sh`).
2. **Un seul point d'entrée.** Le navigateur ne connaît que le gateway. Les services ne publient aucun port.
3. **Core Banking est la seule source de vérité des soldes.** Payments ne stocke pas de solde : il demande
   à Core Banking de déplacer l'argent. Il ne peut donc pas y avoir deux soldes différents pour un même compte.
4. **Communication synchrone pour l'argent, asynchrone pour le reste.** Un virement attend la réponse de
   Core Banking (HTTP). Une notification suit un événement Kafka publié **après validation en base**.
5. **Le contrat avant le code.** Ports, routes, claims du JWT, événements et format d'erreur sont fixés
   dans [`CONTRAT.md`](CONTRAT.md). Un service qui s'en écarte a un bug.
6. **Le même format d'erreur partout** : `{ "code", "message", "traceId", "fields"? }`.

### 4.4 Les événements Kafka

| Topic | Publié par | Contenu | Effet |
|---|---|---|---|
| `user.registered` | identity | `{userId, email}` | Notification de bienvenue |
| `payment.completed` | payment | `{paymentId, userId, status}` | Notification « virement effectué » |
| `payment.failed` | payment | `{paymentId, userId, reason}` | Notification « virement échoué » |
| `notification.requested` | n'importe quel service | `{userId, template, data}` | Notification générique |
| `card.blocked`, `fraud.detected`, `loan.*` | réservés | — | Écouteurs prêts pour des services futurs |

Un message en échec est retenté 2 fois (à 1 s d'intervalle), puis rangé dans un topic `<topic>.dlt`
(*dead letter*) pour analyse, au lieu de bloquer la file (`KafkaErrorHandlingConfig.java`).

---

## 5. Les technologies et pourquoi nous les avons choisies

| Technologie | Version | Rôle | Pourquoi ce choix |
|---|---|---|---|
| Java | 21 (LTS) | Langage des services | Version à support long, *records*, *pattern matching* |
| Spring Boot | 4.1.2 | Cadre des services | La branche 3.5 ne reçoit plus de correctifs open source : nous avons migré les 7 services |
| Spring Security | (Boot 4.1) | Authentification, autorisation | Vérification JWT/JWKS intégrée, règles déclaratives |
| Spring Cloud Gateway | WebFlux | Gateway | Réactif (non bloquant), filtres, coupe-circuits Resilience4j |
| Resilience4j | — | Coupe-circuits, délais | Une panne de service ne fait pas tomber la plateforme |
| PostgreSQL | 16 | Bases de données | Transactions ACID, verrous de ligne, contraintes `CHECK` |
| Flyway | — | Migrations de schéma | Schéma versionné ; Hibernate en mode `validate` (jamais de modification automatique) |
| Apache Kafka | 3.8 (KRaft) | Bus d'événements | Découplage : une notification en panne ne bloque pas un virement |
| Redis | 7 | Compteurs de limitation de débit | Compteurs partagés entre plusieurs instances du gateway |
| Spring AI | 2.1.0 | Appel au modèle de langage | Sortie structurée (JSON → objet Java) |
| apksig (Google) | 9.5.3 | Vérification des APK | La bibliothèque utilisée par Android lui-même |
| React | 18 | Interface | Écosystème, composants |
| TypeScript | 5.9 (strict) | Typage du frontend | Erreurs détectées à la compilation |
| Vite | — | Outil de build et serveur de dev | Rapide, relais `/api` intégré |
| TanStack Query | — | Données serveur | Cache, nouvelles tentatives, états de chargement |
| Tailwind CSS | 3.4 | Styles | Charte (couleurs, polices) déclarée une seule fois |
| Vitest + Testing Library | — | Tests du frontend | Tests du point de vue de l'utilisateur et de l'accessibilité |
| Docker / Compose | v2 | Conteneurs | Même environnement partout ; durcissement déclaratif |
| GitHub Actions + Jenkins | — | CI/CD | Tests, images, analyses de sécurité à chaque modification |
| Trivy, Semgrep, gitleaks, npm audit | — | Analyses de sécurité | Vulnérabilités des images et dépendances, code, secrets |

---

## 6. Chronologie n°1 : le parcours complet d'un client

Ce scénario suit **Salma**, une nouvelle cliente, de sa première visite à son premier virement. Pour chaque
étape : ce qu'elle voit, puis ce qui se passe à l'intérieur.

### Étape 1 : Salma découvre Tadbir

- **Elle voit** la vitrine publique : le carrousel, les services, les étapes d'ouverture.
- **À l'intérieur** : Nginx (Docker) ou Vite (local) sert l'application React. Aucun appel à l'API, aucune donnée.

### Étape 2 : elle s'inscrit

- **Elle voit** le formulaire `/register`, rempli puis envoyé.
- **À l'intérieur** :
  1. Le frontend vérifie les champs, puis envoie `POST /api/users/register`.
  2. Le gateway applique la **limite d'inscription : 10 par minute et par IP** (section 10.4).
  3. Identity valide les champs (`@Email`, mot de passe de 8 à 72 caractères), **normalise l'e-mail** en
     minuscules et sans espaces, puis vérifie qu'il n'est pas déjà utilisé (sinon 409 `EMAIL_ALREADY_EXISTS`).
  4. Le mot de passe est **haché avec BCrypt** ; il n'est jamais stocké en clair.
  5. L'utilisateur est créé avec le rôle `ROLE_USER` et le statut `PENDING_KYC`.
  6. **Après validation en base**, Identity publie `user.registered` dans Kafka.
  7. Notification-service reçoit l'événement et crée une notification de bienvenue.

### Étape 3 : elle se connecte

- **Elle voit** le formulaire `/login`, puis son tableau de bord.
- **À l'intérieur** :
  1. `POST /api/users/login`, limité à **10 tentatives par minute et par IP** contre le *brute force*.
  2. Identity cherche l'utilisateur, refuse un compte `SUSPENDED`, compare le mot de passe au hash BCrypt.
     Tous les échecs renvoient **le même message**, que l'e-mail existe ou non.
  3. Identity signe un **JWT RS256** avec sa clé privée. Il contient `userId` (identifiant unique), `role`,
     `status`, `iss = identity-service`, `aud = neobank-api` et une expiration à **15 minutes**.
  4. Le frontend garde le jeton **en mémoire**, avec une copie en `sessionStorage` pour survivre à un
     rafraîchissement de page. Jamais en `localStorage` : fermer l'onglet ferme la session.
  5. Deux minuteurs démarrent : avertissement à T-1 min, déconnexion à T-0.

### Étape 4 : elle envoie sa pièce d'identité

- **Elle voit** la page `/kyc`, choisit « carte nationale d'identité » et joint une photo.
- **À l'intérieur** :
  1. Le gateway accepte ici un envoi multipart jusqu'à 10 Mio (1 Mio pour les autres routes).
  2. Identity vérifie la taille, l'extension, puis le **contenu réel du fichier** (signature binaire du PDF,
     du PNG ou du JPEG), et la **cohérence** entre l'extension et le contenu.
  3. Le fichier est rangé sous un **nom aléatoire** (UUID), jamais sous le nom fourni.
  4. Le document est enregistré en `PENDING`. Si l'écriture en base échoue, le fichier est supprimé.

### Étape 5 : un conseiller valide son dossier et lui ouvre un compte

- **Le conseiller voit** la pièce dans `/admin/kyc`, la prévisualise, la valide, puis ouvre un compte
  courant en MAD dans `/admin/accounts` et y fait un dépôt.
- **À l'intérieur** :
  1. Les routes admin sont **bloquées au gateway** pour tout jeton sans `ROLE_ADMIN`, puis **revérifiées par
     le service**.
  2. La pièce est envoyée **en pièce jointe** avec `X-Content-Type-Options: nosniff`, et jamais affichée telle
     quelle par le navigateur. Un fichier piégé ne peut donc pas s'exécuter.
  3. Validation : le document passe en `VERIFIED`, et Salma passe de `PENDING_KYC` à `ACTIVE`.
     Seul un document `PENDING` peut changer d'état.
  4. Core Banking crée le compte (IBAN unique, solde à 0), puis enregistre le dépôt : solde, historique
     et **écriture au grand livre**.

### Étape 6 : elle consulte son tableau de bord

- **Elle voit** son compte, son solde et sa notification de bienvenue.
- **À l'intérieur** :
  1. `GET /api/dashboard/{accountId}` : le gateway interroge **en parallèle** Core Banking (solde et
     5 dernières opérations) et Notification, avec le jeton de Salma.
  2. Si l'un des deux ne répond pas, sa partie vaut `null` et son nom est listé dans `degraded`.
     La page s'affiche quand même.
  3. Core Banking vérifie que le compte **appartient à Salma**. Sinon, il répond **404**, et non 403, pour ne
     jamais révéler qu'un compte existe.

### Étape 7 : elle enregistre un bénéficiaire

- **Elle voit** la page `/beneficiaries` et ajoute « Maman » avec son IBAN.
- **À l'intérieur** : l'IBAN est validé avec la clé de contrôle **modulo 97**, côté navigateur puis côté
  serveur, normalisé en majuscules sans espaces, et un même IBAN ne peut pas être enregistré deux fois.

### Étape 8 : elle fait un virement

- **Elle voit** le formulaire, choisit « Entre comptes », saisit le montant, vérifie le récapitulatif et confirme.
- **À l'intérieur** :
  1. Le frontend génère une **clé d'idempotence** (UUID) et l'envoie dans `Idempotency-Key`.
  2. Le gateway vérifie le format de la clé (8 à 128 caractères autorisés), la taille du corps et le type JSON.
  3. Payments valide les IBAN, vérifie que la source et la destination diffèrent, puis demande à Core Banking
     si le compte source existe **et appartient à Salma**, avec le jeton de Salma.
  4. Payments enregistre l'ordre en `PENDING`. Une contrainte d'unicité sur (client, clé) garantit que deux
     clics simultanés ne créent qu'un ordre.
  5. Core Banking :
     - verrouille les **deux comptes** (`SELECT ... FOR UPDATE`), **toujours dans le même ordre**, le plus
       petit UUID d'abord, ce qui rend l'interblocage impossible ;
     - vérifie que les deux comptes sont `ACTIVE`, que les devises sont identiques et que le solde est suffisant ;
     - débite, crédite, écrit l'historique (`TRANSFER_DEBIT` et `TRANSFER_CREDIT`) et le **grand livre**
       (une transaction, une écriture au débit et une au crédit) ;
     - mémorise la clé d'idempotence avec l'empreinte SHA-256 de la requête ;
     - **tout cela dans une seule transaction** : soit tout est écrit, soit rien.
  6. Payments passe l'ordre en `COMPLETED`, puis publie `payment.completed` **après validation en base**.
  7. Notification crée une alerte « virement effectué ».

### Étape 9 : le réseau coupe au mauvais moment

- **Elle voit** une erreur, puis clique à nouveau sur « Envoyer ».
- **À l'intérieur** : la même clé d'idempotence est renvoyée. Payments retrouve l'ordre déjà enregistré et le
  renvoie **sans rien débiter une seconde fois**. Si Core Banking n'avait pas confirmé le débit, Payments le
  reprend avec la **même clé** chez Core Banking (`payment-<id de l'ordre>`), qui garantit lui aussi qu'il
  ne l'exécute qu'une fois. **L'argent ne part jamais deux fois.**

### Étape 10 : elle utilise le coach

- **Elle voit** sa répartition 50/30/20, crée un coffre « Vacances », accepte le traitement IA et lance
  une analyse de ses dépenses.
- **À l'intérieur** (section 10.10) :
  1. Sans consentement actif, la réponse est 403 `AI_CONSENT_REQUIRED`.
  2. 5 analyses par minute au maximum.
  3. Le modèle ne reçoit que des **totaux par catégorie**.
  4. Sa réponse est **revérifiée** avant d'être montrée.

### Étape 11 : elle installe l'application mobile

- **Elle voit** la page `/app` sur son PC et scanne le QR code avec son téléphone.
- **À l'intérieur** : le téléphone ouvre la même page, Salma se connecte et télécharge l'APK. Elle peut
  comparer l'empreinte SHA-256 affichée avec celle du fichier reçu. Le téléchargement est journalisé
  (version, utilisateur, IP, navigateur, date).

### Étape 12 : sa session expire

- **Elle voit** un bandeau « Votre session expire » apparaître une minute avant, puis elle est renvoyée vers
  `/login`.
- **À l'intérieur** : le jeton a 15 minutes de vie et il n'y a **pas de jeton de rafraîchissement**. Un jeton
  volé ne vaut donc que 15 minutes au plus.

---

## 7. Chronologie n°2 : la vie d'une requête, filtre par filtre

Exemple : `POST /api/payments/transfers/internal`. Voici, **dans l'ordre exact d'exécution**, ce qui se passe.
L'ordre des filtres du gateway est fixé par `getOrder()` dans chaque classe.

```
 Navigateur
   │  POST /api/payments/transfers/internal
   │  Authorization: Bearer <JWT>  ·  Idempotency-Key: <uuid>  ·  X-Trace-Id: <uuid>
   ▼
 Nginx (Docker) / Vite (local)
   │  sert l'interface ; relaie /api/* vers le gateway, sans recopier l'en-tête Origin
   ▼
 ┌────────────────────────────── api-gateway ──────────────────────────────┐
 │ 0  TraceIdFilter            garde X-Trace-Id s'il est bien formé,     │
 │                             sinon en crée un ; le renvoie au client   │
 │ +1 AccessLogFilter          journal d'accès (méthode, chemin, statut, │
 │                             durée, traceId)                            │
 │ +1 IsolationHeadersFilter   Cross-Origin-Resource-Policy: same-origin │
 │ +2 GatewayCorsFilter        origines autorisées : liste fixe          │
 │                             (jamais « * »)                             │
 │ +3 RateLimitFilter          seau par IP (20/s, pointe 40) ; seau      │
 │                             login/register (10/min) → 429             │
 │ +4 RequestValidationFilter  taille ≤ 1 Mio → 413 ; JSON obligatoire   │
 │                             → 415 ; format Idempotency-Key → 400       │
 │ -100 Spring Security        JWT : signature RS256 (JWKS), iss, aud,   │
 │                             exp → 401 ; rôle admin si route admin     │
 │                             → 403 ; routes internes → 403             │
 │ -90 UserRateLimitFilter     seau par utilisateur (10/s, pointe 20)    │
 │                             → 429                                      │
 │ UserHeadersFilter           SUPPRIME X-User-Id / X-User-Role envoyés  │
 │                             par le client, puis les recalcule à       │
 │                             partir du JWT                              │
 │ Route + coupe-circuit       réécrit /api/payments/** → /payments/** ; │
 │                             délai 3 s ; circuit ouvert → 503 immédiat │
 └──────────────────────────────────────────────────────────────────────────┘
   ▼
 ┌────────────────────────────── payment-service ──────────────────────────┐
 │ TraceIdFilter → Spring Security : REVÉRIFIE le JWT (RS256, iss, aud)   │
 │ identité = claim userId du JWT (X-User-Id ignoré)                       │
 │ validation des champs → IBAN modulo 97 → appel Core Banking (JWT        │
 │ retransmis)                                                             │
 └──────────────────────────────────────────────────────────────────────────┘
   ▼
 ┌──────────────────────────── core-banking-service ────────────────────────┐
 │ REVÉRIFIE le JWT → AccessGuard : le compte source est-il à l'appelant ?  │
 │ (sinon 404) → idempotence → verrous ordonnés → règles → écritures →      │
 │ COMMIT                                                                   │
 └──────────────────────────────────────────────────────────────────────────┘
   ▼
 payment-service : ordre COMPLETED → COMMIT → publication payment.completed
   ▼
 Kafka → notification-service : création de la notification
   ▼
 Réponse 201 au navigateur, avec le même X-Trace-Id
```

**Pourquoi cet ordre ?**

- **La limitation de débit passe avant la sécurité** : même un flot de requêtes sans jeton, qui finiraient en
  401, est freiné. La vérification de signature RSA coûte cher en calcul ; on ne la fait pas pour un attaquant
  déjà bloqué.
- **La validation de taille passe avant la sécurité** : un corps de 2 Go n'atteint ni le décodeur JWT ni les services.
- **CORS passe avant la limitation de débit** : un 429 porte les en-têtes CORS, sinon le navigateur cacherait
  la vraie erreur au frontend.
- **La limite par utilisateur passe après la sécurité** : l'identité n'est connue qu'une fois le JWT validé.

**Le `traceId` relie tout.** La même valeur se retrouve dans la réponse, dans le message d'erreur affiché à
l'utilisateur et dans **chaque ligne de journal** de chaque service traversé. Le support colle la référence et
retrouve tout le trajet.

---

## 8. Chronologie n°3 : le démarrage de la plateforme

Avec `docker compose up -d --build`, l'ordre de démarrage est piloté par les **sondes de santé**
(`depends_on: condition: service_healthy`) :

| Ordre | Composant | Attend | Prêt quand |
|---|---|---|---|
| 1 | `postgres` | — | `pg_isready` répond ; `init.sh` a créé les 6 bases et leurs utilisateurs |
| 1 | `redis` | — | `redis-cli ping` |
| 1 | `kafka` | — | broker démarré (mode KRaft, sans ZooKeeper) |
| 2 | `identity-service` | postgres *healthy* | migrations Flyway passées, clés RSA chargées depuis `/run/keys` (lecture seule), JWKS publié |
| 2 | `core-banking-service`, `release-service` | postgres *healthy* | `/actuator/health/readiness` = UP (application **et** base) |
| 2 | `notification-service` | postgres *healthy*, kafka démarré | readiness UP |
| 3 | `payment-service`, `financial-coach-service` | postgres *healthy*, core-banking *healthy* (chaque virement et chaque lecture de transactions passe par lui) | readiness UP |
| 3 | `api-gateway` | redis *healthy*, identity *healthy* (clés publiques JWKS disponibles) | `/healthz` |
| 4 | `frontend` | api-gateway *healthy* | Nginx répond |

Les services qui vérifient les jetons n'attendent pas Identity au démarrage : ils téléchargent les clés
publiques JWKS à la première requête, puis les gardent en cache.

Au démarrage, chaque service :

1. **refuse de démarrer sans mot de passe de base** : aucun mot de passe par défaut dans le code ;
2. applique ses **migrations Flyway**, puis Hibernate **valide** que le schéma correspond aux entités
   (`ddl-auto: validate`) ;
3. Identity **refuse de démarrer sans clé RSA fixe** (`IDENTITY_JWT_ALLOW_EPHEMERAL_KEYS=false`) et refuse
   toute clé de moins de 2048 bits ;
4. Core Banking crée le compte technique `NEOBANK-SEPA-OUT` s'il n'existe pas ;
5. le Coach, en profil `prod`, **refuse de démarrer** si une URL n'est pas en HTTPS, pointe vers `localhost`,
   ou si la clé d'IA est la valeur factice de développement (`ProductionConfigurationValidator.java`).

Sans Docker, les scripts PowerShell de `infra/local/` font la même chose sur Windows :
`setup-local.ps1` (une fois), `start-local.ps1`, `status-local.ps1`, `stop-local.ps1`.

---

## 9. Chronologie n°4 : la construction du projet

Le projet a été mené par étapes, chacune validée par des tests avant de passer à la suivante (détail dans
[`ETAPES.md`](ETAPES.md)).

| Étape | Sujet | Ce qui a changé |
|---|---|---|
| 0 | Nettoyage et sécurité | Dépôt Git unique, `.gitignore` (`.env`, clés, pièces KYC, `target/`), secrets retirés des fichiers versionnés |
| 1 | Contrat commun | `CONTRAT.md` : ports, DNS, JWT, en-têtes, routes, événements, format d'erreur |
| 2 | Un seul `docker-compose.yml` | PostgreSQL avec une base par service, clés RSA, `.env` racine |
| 3 | JWT aligné | RS256, `iss`, `aud` et `kid` identiques dans Identity, le gateway et le Coach |
| 4 | Gateway | Routes, sécurité admin, tableau de bord agrégé avec mode dégradé |
| 5 | Core Banking | Vérification du JWT, contrôle de propriété (anti-IDOR) |
| 6 | Payments | Plus de solde en double : l'argent ne bouge que dans Core Banking ; règlement SEPA et remboursement |
| 7 | Kafka | Producteurs branchés (inscription, paiements), JWT vérifié par Notification |
| 8 | Coach | Vraie source de transactions (route interne `inflows` de Core Banking) |
| 9 | Harmonisation | Spring Boot 4.1.2 partout, format d'erreur commun, `traceId`, logs JSON, métriques, CI |
| 10 | Interface | Charte Tadbir, thème sombre, responsive, accessibilité |
| 11 | Application mobile | `release-service`, vérification apksig, pages admin et client, QR code |
| 12 | Vitrine | Carrousel, bande de services, animations accessibles, menu burger |

---

## 10. La sécurité, dans le détail

La sécurité est pensée en **couches indépendantes** : si l'une cède, la suivante tient encore.

```
 1. Chaîne de fabrication (CI/CD)  →  le code vulnérable n'arrive pas en production
 2. Secrets                        →  rien de sensible dans le dépôt
 3. Conteneurs et réseau           →  un service compromis reste enfermé
 4. Gateway                        →  filtrage, limitation, authentification en entrée
 5. Authentification               →  qui êtes-vous ? (JWT RS256)
 6. Autorisation                   →  avez-vous le droit ? (rôles + propriété, dans CHAQUE service)
 7. Intégrité de l'argent          →  ni perte, ni duplication, ni solde négatif
 8. Fichiers (KYC)                 →  un fichier piégé n'entre pas
 9. Application mobile (APK)       →  une fausse application n'est pas distribuée
10. IA                             →  le modèle ne fuit rien et ne peut pas mentir
11. Vie privée                     →  consentement, export, effacement, rétention
12. Navigateur                     →  CSP, en-têtes, session courte
13. Observabilité et résilience    →  on voit ce qui se passe, une panne reste locale
```

### 10.1 La chaîne de fabrication (DevSecOps)

À chaque modification, deux chaînes vérifient automatiquement le code.

**GitHub Actions** (`.github/workflows/ci.yml`), à chaque `push` sur `main` et à chaque *pull request* :

| Job | Étapes | Bloquant si |
|---|---|---|
| `frontend` | `npm ci` → lint → tests → **`npm audit --audit-level=high`** → build → image Docker → **scan Trivy** | lint, test, dépendance vulnérable de gravité haute ou critique, image vulnérable |
| `service` (×7, en parallèle) | tests avec une **PostgreSQL jetable** → image Docker → **scan Trivy** (HIGH et CRITICAL corrigeables) | test en échec, vulnérabilité HIGH ou CRITICAL corrigeable |
| `secrets` | **gitleaks** sur **tout l'historique Git** (`fetch-depth: 0`) | un secret trouvé, même dans un ancien commit |

Bonnes pratiques de la chaîne elle-même :

- **Actions épinglées par empreinte SHA** (`actions/checkout@11d5960a...`), et non par étiquette : une
  étiquette peut être déplacée par un attaquant, une empreinte non. C'est une protection contre les attaques
  de la chaîne d'approvisionnement.
- **Permissions minimales** : `permissions: contents: read`.
- **Aucun secret nécessaire** : la base de test est créée et détruite par le job.
- `concurrency` annule les exécutions obsolètes.

**Jenkins** (`Jenkinsfile`, sur un agent dédié) :

| Étape | Outil | Rôle |
|---|---|---|
| Compile, Unit Tests | Maven, PostgreSQL de test dans un réseau Docker isolé par build | Compilation et tests des 7 services |
| Frontend | npm | Lint, tests, build |
| **SAST** | **Semgrep 1.100** (règles `p/java`, `p/typescript`, `p/react`, `p/secrets`), télémétrie désactivée | Failles dans le code source : injections, mauvaises pratiques, secrets codés en dur |
| **SCA** | **Trivy fs** | Vulnérabilités connues (CVE) des dépendances |
| Archive | — | Jars, rapports de tests, rapports Semgrep et Trivy conservés |

Options : `disableConcurrentBuilds`, délai maximal de 90 min, rotation des builds (15 conservés).

### 10.2 Les secrets

| Règle | Mise en œuvre |
|---|---|
| Aucun secret dans le dépôt | `.env`, `.env.*`, `infra/keys/` et `uploads/` sont dans `.gitignore`. Vérifié : `git ls-files` ne contient aucun `.env` ni `.pem` |
| Aucun mot de passe par défaut | `SPRING_DATASOURCE_PASSWORD` est obligatoire : sans lui, le service ne démarre pas |
| Modèle documenté | `.env.example` est versionné avec des **valeurs vides** |
| Clés de signature hors image | Clés RSA générées localement (`infra/generate-keys.sh`, RSA 2048, PKCS#8), montées **en lecture seule** dans le conteneur d'Identity uniquement |
| Un mot de passe par base | 6 utilisateurs PostgreSQL distincts |
| Détection automatique | gitleaks (CI) et Semgrep `p/secrets` (Jenkins) |
| Clé d'IA | Uniquement dans `.env` ; le Coach refuse de démarrer en production avec la clé factice |

### 10.3 Les conteneurs et le réseau

**Durcissement des conteneurs** (`docker-compose.yml`, bloc `x-hardening`) :

| Mesure | Effet |
|---|---|
| `read_only: true` | Système de fichiers en **lecture seule** : un attaquant ne peut ni déposer d'outil ni modifier le code |
| `tmpfs: /tmp:rw,noexec,nosuid,size=64m` | Seul `/tmp` est inscriptible, **sans exécution possible** et limité en taille |
| `cap_drop: [ALL]` | **Aucune capacité Linux** : pas de modification réseau, pas de changement de propriétaire de fichier, etc. |
| `security_opt: no-new-privileges:true` | Impossible de gagner des privilèges (binaires setuid) |
| `USER app:app` (Dockerfile) | **Jamais root** dans le conteneur |
| Images | Build en plusieurs étapes : Maven pour compiler, **JRE seul** dans l'image finale (moins d'outils, moins de surface d'attaque) ; `nginx-unprivileged` pour le frontend |
| `HEALTHCHECK` | Chaque image déclare sa sonde de santé |
| `server.shutdown: graceful` | Arrêt propre : les requêtes en cours se terminent |

**Réseau** :

| Mesure | Effet |
|---|---|
| Un réseau privé `backend` | Les services ne sont joignables qu'entre eux |
| Ports publiés : **3000** (interface) et **8080** (gateway) | Les 6 services métier, PostgreSQL, Kafka et Redis ne sont **pas exposés** |
| Outils d'administration (Kafka UI, RedisInsight) | Publiés sur `127.0.0.1` uniquement, inaccessibles depuis le réseau |
| `/actuator/**` | Bloqué au gateway (réservé à ADMIN) ; les métriques Prometheus ne sont lues que depuis le réseau interne |

### 10.4 Le gateway : la première ligne de défense

| Protection | Détail | Réponse |
|---|---|---|
| **Limitation par IP** | 20 requêtes/s en moyenne, pointe de 40, compteurs dans Redis | 429 + `Retry-After` |
| **Limitation des routes sensibles** | `login` et `register` : **10 par minute**, par IP **et par route** (l'une ne pénalise pas l'autre) | 429 |
| **Limitation par utilisateur** | 10 requêtes/s, pointe de 20, par utilisateur authentifié : changer d'IP ne contourne pas la limite | 429 |
| **IP réelle infalsifiable** | Par défaut, l'adresse de la connexion TCP. Derrière N proxys de confiance, seules les N dernières entrées de `X-Forwarded-For` sont crues ; sinon un attaquant changerait l'en-tête à chaque requête | — |
| **Taille du corps** | 1 Mio pour le JSON, 10 Mio pour le KYC, 151 Mio pour l'envoi d'APK. Vérifiée **avant lecture** (`Content-Length`), et **pendant la lecture** pour les corps sans taille annoncée (*chunked*) | 413 |
| **Type de contenu** | JSON uniquement ; multipart seulement sur `/api/kyc/**` et `POST /api/releases` | 415 |
| **Format d'`Idempotency-Key`** | `^[A-Za-z0-9._:-]{8,128}$` : empêche l'injection de caractères dans les journaux et les clés | 400 |
| **Vérification du JWT** | RS256 **seul** (`none` et `HS256` refusés), signature vérifiée avec les clés publiques JWKS, `iss`, `aud`, `exp` | 401 |
| **Routes admin** | Liste `ADMIN_PATHS` + règles des APK **codées en dur** (une variable d'environnement incomplète ne peut pas les ouvrir) | 403 |
| **Routes internes** | `/api/v2/transfers/**` (réservé à Payments) et `/api/v1/internal/**` : `denyAll` pour tout le monde | 403 |
| **Route inconnue** | Tout chemin non listé est refusé | 403 / 404 |
| **Usurpation d'identité** | `X-User-Id` et `X-User-Role` envoyés par le client sont **toujours supprimés**, puis recalculés à partir du JWT | — |
| **CORS** | Liste fixe d'origines ; `*` est **interdit** (le gateway refuse de démarrer si on le configure) | — |
| **Isolation** | `Cross-Origin-Resource-Policy: same-origin` sur toutes les réponses (protection contre les attaques de type Spectre) | — |
| **Coupe-circuits** | Un circuit par service ; il s'ouvre à 50 % d'échecs sur 10 appels et reste ouvert 10 s. Délai de 3 s par appel (30 s pour l'IA, 10 min pour les APK) | 503 immédiat |
| **Panne de Redis** | Le gateway laisse passer (*fail-open*) : un cache en panne ne bloque pas toute la banque. Choix assumé et documenté | — |

### 10.5 L'authentification

| Élément | Choix | Pourquoi |
|---|---|---|
| Hachage des mots de passe | **BCrypt** (`BCryptPasswordEncoder`), avec sel aléatoire intégré | Lent par conception : résiste au cassage par force brute |
| Longueur du mot de passe | 8 à **72** caractères (au-delà, refus avant BCrypt) | BCrypt ignore silencieusement les octets au-delà de 72 : on refuse plutôt que de tronquer |
| E-mail | Normalisé (minuscules, espaces retirés) | `Alice@x.com` et `alice@x.com ` désignent le même compte |
| Message d'échec | **Le même** pour un e-mail inconnu, un mauvais mot de passe ou un compte suspendu | Ne pas indiquer quel champ est faux |
| Jeton | **JWT signé RS256** (RSA 2048) | Asymétrique : seul Identity détient la clé privée et peut **signer** ; tous les services **vérifient** avec la clé publique, sans pouvoir fabriquer de jeton |
| `kid` | `neobank-auth-key-1` | Prépare la rotation des clés : plusieurs clés de vérification sont acceptées |
| Distribution de la clé publique | `GET /.well-known/jwks.json` (standard JWKS) | Les services récupèrent la clé eux-mêmes et la gardent en cache |
| Contenu du jeton | `userId` (UUID), `role`, `status`, `sub` (e-mail, informatif), `iss`, `aud`, `iat`, `exp` | `userId` est **le seul identifiant** utilisé : l'e-mail ne sert jamais à identifier |
| Durée de vie | **15 minutes**, sans jeton de rafraîchissement | Un jeton volé expire vite |
| Vérification de l'algorithme | Identity lit l'en-tête et refuse tout ce qui n'est pas `RS256` **avant** de vérifier ; le gateway et les services fixent `jwsAlgorithm(RS256)` | Contre l'attaque classique « `alg: none` » ou la confusion RS256/HS256 |
| Sessions serveur | Aucune (`STATELESS`) ; CSRF désactivé car aucun cookie n'est utilisé | Pas de session à voler côté serveur ; le jeton voyage dans l'en-tête `Authorization` |
| Création d'admin | Uniquement par script en base, jamais par l'API | Pas d'élévation de privilèges par l'interface |

### 10.6 L'autorisation : défense en profondeur

**Chaque service revérifie le JWT lui-même**, en plus du gateway :

| Service | Vérifie le JWT | Prend l'identité dans |
|---|---|---|
| api-gateway | oui (JWKS, RS256, `iss`, `aud`, rôle) | claim `userId` |
| identity-service | oui (ses propres clés) | claim |
| core-banking-service | oui (+ HTTP Basic pour le back-office interne) | claim `userId` |
| payment-service | oui | claim `userId` (**`X-User-Id` ignoré**) |
| notification-service | oui | claim `userId` (**`X-User-Id` et `X-User-Role` ignorés**) |
| financial-coach-service | oui | claim `userId` |
| release-service | oui | claim `userId`, rôle `ROLE_ADMIN` pour la gestion |

**Les rôles**

| Rôle | Où | Droits |
|---|---|---|
| `ROLE_USER` | partout | Ses **propres** données uniquement |
| `ROLE_ADMIN` | partout | Tout, plus les routes d'administration |
| `ROLE_OPERATOR` | Core Banking, HTTP Basic, réseau interne | Back-office : comme ADMIN sur Core Banking, sauf le changement de statut |
| `ROLE_PAYMENT_SERVICE` | Core Banking, HTTP Basic | **Une seule** route : virement **depuis le compte SEPA sortant** (remboursements) |
| aucun ou inconnu | — | Authentifié mais **403** partout |

**Contrôle de propriété (anti-IDOR)**

L'IDOR (*Insecure Direct Object Reference*) consiste à changer un identifiant dans l'URL
(`/accounts/123` → `/accounts/124`) pour lire les données d'un autre. Parade :

- `AccessGuard.java` (Core Banking) vérifie, pour **chaque** compte demandé, qu'il appartient à l'appelant.
- La réponse est **404 avec le même message** que pour un compte inexistant : un attaquant ne peut même
  pas savoir si l'identifiant existe.
- Payments vérifie la propriété du compte source **en appelant Core Banking avec le jeton du client** :
  impossible de débiter le compte d'un autre.
- Notification : `GET /notifications/{userId}` refuse tout `userId` qui n'est pas celui du jeton (sauf admin).
- Coach : chaque coffre est vérifié (« vérification d'appartenance » dans `VaultLockService`).
- La route interne `inflows` refuse un `userId` différent de celui du jeton (404).

**Principe du moindre privilège entre services** : quand Payments appelle Core Banking, il **retransmet le
jeton du client**, pas un super-jeton de service. Core Banking applique donc les droits du client. Le seul
compte de service (`payment-service`, HTTP Basic) ne peut faire **qu'une chose** : rembourser depuis le
compte SEPA sortant.

### 10.7 L'intégrité de l'argent

C'est le cœur d'une banque. Sept mécanismes se complètent :

| # | Mécanisme | Ce qu'il empêche | Où |
|---|---|---|---|
| 1 | **Clé d'idempotence obligatoire** | Un double clic ou une nouvelle tentative réseau qui exécuterait deux fois le virement | Payments (unique par client) et Core Banking (unique par opération) |
| 2 | **Empreinte de la requête** (SHA-256) | La réutilisation d'une clé pour un **autre** virement → 409 `IDEMPOTENCY_CONFLICT` | `TransferService` (Core Banking) |
| 3 | **Verrous pessimistes** (`PESSIMISTIC_WRITE`, `SELECT ... FOR UPDATE`) | Deux virements simultanés qui liraient le même solde et dépenseraient deux fois l'argent | `AccountRepository.findByIdForUpdate` |
| 4 | **Ordre fixe des verrous** (plus petit UUID d'abord) | L'interblocage : A → B et B → A en même temps | `TransferService` |
| 5 | **Transaction unique** | Un débit sans crédit en cas de panne au milieu | `@Transactional` |
| 6 | **Contraintes en base** : `CHECK (balance >= 0)`, `CHECK (amount > 0)`, devises et statuts listés, IBAN et clés uniques | Un solde négatif ou un montant négatif, **même en cas de bug applicatif** | `V1__init.sql`, `V2__v2_features.sql` |
| 7 | **Grand livre en partie double** | Les écarts invisibles : chaque mouvement produit une écriture au débit et une au crédit | `LedgerService` |

Règles métier vérifiées sous verrou : comptes `ACTIVE` des deux côtés, devises identiques, solde suffisant,
source différente de la destination. Montants en `NUMERIC(19,2)` en base et en `BigDecimal` en Java,
**jamais en `double`**, donc sans erreur d'arrondi.

**Le cas difficile : la panne au milieu d'un virement SEPA.** Le débit est confirmé, l'ordre reste `PENDING`,
et la tâche de règlement passe toutes les 30 s :

- chaque ordre est traité dans **sa propre transaction, ligne verrouillée** : deux instances ne peuvent pas le
  régler deux fois ;
- si la banque destinataire rejette, le remboursement utilise la clé `refund-<id>` : même après une panne et
  une nouvelle tentative, Core Banking **rembourse au plus une fois** ;
- si le remboursement échoue, la transaction est annulée, l'ordre reste `PENDING` et il est retenté au passage
  suivant ;
- aucun IBAN n'est écrit dans les journaux.

**Erreur réseau au mauvais moment** : si Core Banking a répondu « refusé » (fonds insuffisants, par exemple),
l'ordre est supprimé, car rien n'a bougé. Si la réponse est perdue (issue inconnue), l'ordre est **conservé**
et sera repris avec la même clé. On ne devine jamais : on rejoue de façon sûre.

### 10.8 Les fichiers KYC

Une pièce d'identité est une donnée très sensible, et un envoi de fichier est une porte d'entrée classique.

| Contrôle | Détail |
|---|---|
| Taille | 10 Mio au maximum, contrôlée au gateway, par Spring et par le service |
| Extension | Liste blanche : `.pdf`, `.jpg`, `.jpeg`, `.png` |
| **Contenu réel** | Signature binaire (« nombres magiques ») : `%PDF-`, `89 50 4E 47 0D 0A 1A 0A` (PNG), `FF D8 FF` (JPEG). Un script renommé en `.jpg` est refusé |
| **Cohérence** | L'extension doit correspondre au contenu : un PDF nommé `.png` est refusé |
| Type stocké | Le type MIME enregistré est celui **détecté**, jamais celui envoyé par le navigateur |
| Nom de fichier | Stocké sous un **UUID aléatoire** : pas de traversée de répertoire (`../../etc/passwd`), pas d'écrasement |
| Chemin | Chemin normalisé, puis contrôlé : il doit rester dans le dossier de stockage, et la clé doit commencer par un UUID valide |
| Nettoyage | Fichier supprimé si l'enregistrement en base échoue, ou si la transaction est annulée |
| Lecture | Réservée à `ROLE_ADMIN` ; envoyée **en pièce jointe** avec `X-Content-Type-Options: nosniff` (le navigateur ne l'interprète jamais comme une page) |
| Numéro du document | **Masqué** dans toutes les réponses de l'API (seuls les 4 derniers caractères restent visibles) |
| Transitions | Seul un document `PENDING` peut être validé ou refusé (sinon 409) |
| Stockage | Volume dédié (`kyc_data`), hors de l'image, hors du dépôt Git |

### 10.9 L'application mobile (APK)

Le risque : un attaquant qui obtiendrait un compte admin pourrait distribuer une **fausse application
bancaire** à tous les clients. Le `release-service` l'en empêche, même dans ce cas.

| Contrôle | Détail |
|---|---|
| Tout est lu **dans le fichier** | Jamais dans son nom ni dans son `Content-Type` |
| Archive valide | Signature ZIP vérifiée |
| Nom de paquet | Doit être `com.neobank.mobile`, sinon refus |
| **Signature cryptographique** | Vérifiée avec **apksig**, la bibliothèque de Google utilisée par Android : schéma **v2 ou plus**, un seul signataire, empreinte SHA-256 du certificat dans la **liste de confiance** (`RELEASE_TRUSTED_SIGNER_SHA256`) |
| Liste vide = refus total | Sans certificat configuré, **aucun** APK n'est accepté (sécurité par défaut) |
| Pas de version de débogage | `debuggable` refusé |
| Version | `versionCode` strictement supérieur à **toutes** les versions envoyées, révoquées comprises (Android refuse de remplacer une version par un code inférieur) |
| Notes de version | ≤ 5000 caractères ; texte mal encodé (caractère `�`) refusé (400) au lieu d'être enregistré abîmé |
| Stockage | Nom aléatoire (`apks/<uuid>.apk`), déplacement atomique, clé contrôlée par expression régulière |
| Cycle de vie | `DRAFT` (invisible des clients) → `PUBLISHED` → `REVOKED` |
| Téléchargement | `Content-Disposition: attachment`, `nosniff`, `no-store`, empreinte `X-Checksum-SHA256` |
| Audit | Chaque téléchargement est journalisé : version, utilisateur, IP, navigateur, date |
| Droits | Gestion ADMIN (codée en dur au gateway **et** dans le service) ; seule la vérification de mise à jour est publique |

Un attaquant devrait donc voler **la clé de signature de la banque**, qui ne se trouve jamais sur le serveur.

### 10.10 L'intelligence artificielle

Les risques d'un modèle de langage : fuite de données personnelles vers un fournisseur externe, **injection
de prompt**, chiffres inventés, contenu malveillant renvoyé à l'utilisateur. Nos parades
(`AiExpenseAuditorService.java`) :

| Risque | Parade |
|---|---|
| Traitement sans accord | **Consentement explicite obligatoire**, révocable, horodaté avec la version de la politique et l'IP. Sans lui : 403 `AI_CONSENT_REQUIRED` |
| Fuite de données personnelles | Le modèle ne reçoit **que des totaux par catégorie**. Aucun nom, aucun IBAN, aucune date, aucun identifiant |
| **Injection de prompt** | Les noms de catégorie sont **réduits aux lettres A-Z et `_`**, puis comparés à une **liste blanche** de 9 catégories ; tout le reste devient `AUTRE`. Un texte comme « ignore tes instructions » ne peut pas atteindre le modèle |
| Montants aberrants | Montants négatifs ou supérieurs à 1 000 000 refusés, avant et après regroupement |
| **Chiffres inventés** (hallucinations) | Chaque conseil est revérifié : catégorie existante, montant cité ≤ dépense réelle, économie ≤ montant cité, une seule fois par catégorie |
| Types de conseil inventés | Liste blanche de 4 types (`REDUCE_SUBSCRIPTION`, `LIMIT_MICRO_SPENDING`, `INCREASE_SAVINGS`, `OPTIMIZE_FIXED_COST`) |
| **Texte malveillant renvoyé** (XSS par l'IA) | **Le texte montré au client est écrit par le serveur** (`buildVerifiedTip`), à partir du type de conseil validé. Le texte libre du modèle n'est jamais affiché |
| Réponse trop longue | Au plus 50 éléments lus, 3 conseils renvoyés |
| Sortie non conforme | Réponse de repli prédéfinie (*fallback*) |
| Fournisseur en panne | Réponse de repli, métrique d'échec incrémentée |
| Créativité du modèle | `temperature: 0.1` |
| Instructions du modèle | Prompt système : aucun outil, aucun chiffre inventé, JSON uniquement, sans HTML ni lien |
| Abus et coût | **5 analyses par minute** et par utilisateur ; délai de 30 s au gateway |
| Traçabilité | Chaque analyse est inscrite au **journal d'audit** (nombre de conseils, économies totales, IP), sans le détail des dépenses |

### 10.11 La vie privée (loi 09-08 et RGPD)

| Droit ou principe | Mise en œuvre |
|---|---|
| Consentement | Donné ou retiré à tout moment, historisé (version de politique, IP, date) |
| **Droit d'accès et portabilité** | `GET /api/v1/coach/me/export` : profil, coffres, recommandations, intentions, écritures, journal d'audit, consentement |
| **Droit à l'effacement** | `DELETE /api/v1/coach/me/data`. Les écritures comptables, que la loi oblige à conserver, sont protégées : l'effacement est alors **bloqué** et expliqué (`DATA_ERASURE_BLOCKED`) au lieu d'être partiel en silence |
| Limitation de conservation | Purge automatique des recommandations expirées, **chaque nuit à 2 h UTC** (`DataRetentionScheduler`) |
| Minimisation | L'IA ne reçoit que des agrégats ; les numéros de pièce sont masqués ; le jeton ne contient que le strict nécessaire |
| Journaux | Pas de mot de passe, pas de jeton, pas d'IBAN dans les journaux ; les identifiants sont réduits au minimum |

### 10.12 Le navigateur

| Protection | Détail |
|---|---|
| **Content-Security-Policy** (Nginx) | `default-src 'self'` ; `script-src 'self'` (**aucun script externe ni en ligne**) ; `connect-src 'self'` ; `frame-ancestors 'none'` ; `base-uri 'self'` ; `form-action 'self'` |
| Anti-clickjacking | `X-Frame-Options: DENY` et `frame-ancestors 'none'` |
| Anti-reniflage | `X-Content-Type-Options: nosniff` |
| Fuite de l'adresse | `Referrer-Policy: strict-origin-when-cross-origin` |
| Fonctions du navigateur | `Permissions-Policy: camera=(), microphone=(), geolocation=()` |
| Polices | **Hébergées par l'application** (pas Google Fonts) : compatibles avec la CSP, et l'IP des visiteurs n'est pas transmise à un tiers |
| Jeton | En mémoire + `sessionStorage` ; jamais `localStorage`, jamais de cookie (donc pas de CSRF) |
| Expiration | Avertissement à T-1 min, déconnexion automatique, retour au login sur toute réponse 401 |
| Rendu | React échappe tout le texte affiché ; aucune insertion HTML brute |
| Identifiants générés | `crypto.getRandomValues` (cryptographique), y compris sur HTTP par l'adresse réseau, où `crypto.randomUUID` n'existe pas |
| Dépendances | `npm audit` bloquant en CI |

### 10.13 L'observabilité et la résilience

| Sujet | Mise en œuvre |
|---|---|
| Traçabilité | `X-Trace-Id` (format contrôlé `^[A-Za-z0-9-]{8,64}$`, sinon remplacé) dans la réponse, l'erreur affichée et chaque ligne de journal |
| Journaux | JSON au format **ECS** en conteneur, prêts pour ELK ou Loki |
| Journal d'accès | Méthode, chemin, statut, durée, `traceId` (gateway) |
| Journal d'audit | Coach : analyses IA, blocages de coffre ; Release : téléchargements |
| Métriques | `/actuator/prometheus` sur chaque service (Micrometer) ; métriques de sécurité dédiées dans le Coach (`SecurityMonitoringMetrics`) |
| Santé | `/actuator/health/liveness` et `/readiness` (application **et** base) |
| Erreurs | Jamais de trace de pile ni de SQL dans la réponse ; 500 `INTERNAL_ERROR` + `traceId`, détail dans les journaux |
| Coupe-circuits | Un service lent ou en panne → 503 immédiat, au lieu de bloquer tous les fils d'exécution |
| Mode dégradé | Le tableau de bord s'affiche même si un service est tombé |
| Kafka | Un échec d'envoi ne fait pas échouer l'opération métier ; le producteur échoue en 2 s au lieu de bloquer 60 s ; côté consommateur, 3 essais puis topic `.dlt` |

---

## 11. Correspondance avec l'OWASP Top 10

| OWASP 2021 | Risque | Nos mesures |
|---|---|---|
| **A01** Contrôle d'accès défaillant | Accès aux données d'autrui, élévation de privilèges | JWT revérifié par chaque service ; `AccessGuard` (404 anti-énumération) ; routes admin au gateway **et** dans le service ; routes internes `denyAll` ; en-têtes d'identité du client supprimés ; pas de création d'admin par l'API |
| **A02** Défaillances cryptographiques | Mots de passe ou jetons cassables | BCrypt ; RS256 avec RSA ≥ 2048 bits ; `alg: none` et HS256 refusés ; SHA-256 pour les empreintes ; `BigDecimal` pour l'argent ; HTTPS imposé en production pour le Coach |
| **A03** Injection | SQL, prompt, journaux | JPA et requêtes paramétrées ; validation Bean Validation ; liste blanche et nettoyage pour l'IA ; format strict d'`Idempotency-Key` et du `traceId` |
| **A04** Conception non sécurisée | Logique métier contournable | Idempotence, verrous ordonnés, grand livre, plafonds de virement, SCA pour les coffres, cycle de vie DRAFT → PUBLISHED des APK |
| **A05** Mauvaise configuration | Valeurs par défaut dangereuses | Aucun mot de passe par défaut ; CORS sans `*` ; démarrage refusé sans clé RSA ; validateur de configuration de production ; conteneurs en lecture seule ; actuator fermé |
| **A06** Composants vulnérables | CVE dans les dépendances ou les images | Trivy (images et système de fichiers), `npm audit`, Spring Boot 4.1.2 maintenu, actions CI épinglées par SHA |
| **A07** Authentification défaillante | Brute force, vol de session | 10 tentatives de connexion par minute et par IP ; message d'échec identique ; jeton de 15 min ; pas de session serveur |
| **A08** Intégrité des données et du logiciel | Mise à jour piégée | Vérification de signature des APK (apksig + liste de confiance) ; empreinte SHA-256 au téléchargement ; actions CI épinglées |
| **A09** Journalisation et surveillance | Attaque invisible | `traceId` de bout en bout, logs JSON ECS, journaux d'audit, métriques Prometheus, 429 journalisés |
| **A10** SSRF | Le serveur appelle une adresse choisie par l'attaquant | Aucune URL fournie par l'utilisateur n'est appelée ; les adresses des services sont fixées par configuration ; HTTPS et pas de `localhost` exigés en production pour le Coach |

---

## 12. Analyse des menaces (STRIDE)

| Menace | Exemple d'attaque | Parade |
|---|---|---|
| **S**poofing (usurpation) | Envoyer `X-User-Id: <id de la victime>` | En-têtes supprimés au gateway ; identité tirée **uniquement** du JWT signé |
| | Fabriquer un faux jeton | Signature RS256 : sans la clé privée d'Identity, impossible |
| | Distribuer une fausse application | Signature APK vérifiée contre le certificat de la banque |
| **T**ampering (altération) | Modifier le montant d'un virement rejoué | Empreinte SHA-256 de la requête liée à la clé d'idempotence → 409 |
| | Rendre un solde négatif | `CHECK (balance >= 0)` en base, même en cas de bug |
| | Déposer un fichier exécutable | Contrôle du contenu réel, nom aléatoire, conteneur en lecture seule |
| **R**epudiation (contestation) | « Je n'ai jamais fait ce virement » | Clé d'idempotence, grand livre, `traceId`, journal d'accès |
| | « Je n'ai pas téléchargé cette version » | Journal des téléchargements |
| **I**nformation disclosure (fuite) | Deviner les comptes d'autrui | 404 identique pour « inexistant » et « pas à vous » |
| | Données personnelles envoyées à l'IA | Agrégats seulement |
| | Trace de pile dans une erreur | Format d'erreur commun, détail uniquement dans les journaux |
| **D**enial of service (déni de service) | Inonder la connexion | Limitation par IP, par route et par utilisateur |
| | Envoyer un corps énorme | Limite de taille avant lecture et pendant le flux |
| | Faire tomber un service | Coupe-circuits, délais, mode dégradé |
| **E**levation of privilege (élévation) | Appeler une route admin avec un jeton client | 403 au gateway et dans le service |
| | Appeler directement Core Banking pour déplacer de l'argent | `/api/v2/transfers/**` bloqué au gateway ; services non exposés ; compte de service limité à une seule route |

---

## 13. Qualité : tests et chaîne CI/CD

### 13.1 Les tests automatiques

| Composant | Tests | Exemples de ce qui est vérifié |
|---|---|---|
| api-gateway | **147** | Routes, règles de sécurité (admin, internes, publiques), validation des entrées, limitation de débit (Redis via Testcontainers), CORS, coupe-circuits, en-têtes d'identité usurpés |
| identity-service | **64** | Inscription, connexion, JWT (algorithme, clés, audience), KYC (contenu réel, extension incohérente, transitions) |
| financial-coach-service | **61** | Allocation au centime, détection du salaire, SCA (expiration, essais), consentement IA, filtrage des réponses IA, RGPD, limitation |
| core-banking-service | **60** | Virements, idempotence, propriété (anti-IDOR), statuts, devises, grand livre, migrations |
| payment-service | **40** | Plafonds, idempotence, reprise après panne, règlement et remboursement SEPA, événements |
| release-service | **34** | APK réels signés et générés pendant le test : signature non reconnue, APK altéré, `debuggable`, mauvais paquet, `versionCode`, droits d'accès par rôle |
| notification-service | **6** | Écouteurs Kafka, contrôle de l'identité |
| **Total serveur** | **412** | |
| frontend | **63** | Validation (IBAN, montants), garde des routes, carrousel (ARIA, clavier, glissement, défilement automatique), menu burger, page APK, UUID sans `crypto.randomUUID` |
| **Total** | **475** | |

Les tests des services utilisent une **vraie base PostgreSQL** (créée par la CI), et non une base simulée en
mémoire. Un test de bout en bout manuel (37 contrôles, [`TESTS-FONCTIONNELS.md`](TESTS-FONCTIONNELS.md)) a
été déroulé en passant uniquement par le gateway : inscription, connexion, compte, virement, solde,
notification, coach, tableau de bord.

### 13.2 Ce qui se passe à chaque `git push`

```
git push
  │
  ├─► GitHub Actions
  │     ├─ frontend : lint → tests → npm audit → build → image → Trivy
  │     ├─ 7 services en parallèle : tests (PostgreSQL jetable) → image → Trivy
  │     └─ gitleaks : tout l'historique Git
  │        → un seul échec bloque la fusion
  │
  └─► Jenkins (agent dédié)
        compile → tests → frontend → package → Semgrep (SAST) → Trivy (SCA) → archivage des rapports
```

---

## 14. Lancer l'application

### Avec Docker (recommandé)

```bash
cp .env.example .env            # puis renseigner chaque mot de passe
sh infra/generate-keys.sh       # une seule fois : clés RSA de signature des JWT
docker compose up -d --build
docker compose ps               # attendre que tout soit "healthy"
```

| Adresse | Contenu |
|---|---|
| http://localhost:3000 | Application web |
| http://localhost:8080 | API (Postman, curl). **Pas de page web** : un 401 à la racine est normal |
| http://localhost:8080/healthz | Santé du gateway |
| http://127.0.0.1:8085 | Kafka UI (local uniquement) |

### Sans Docker (Windows)

Voir [`README2.md`](README2.md) et [`infra/local/README.md`](infra/local/README.md). En résumé :

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1   # une fois
powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1
cd frontend; npm run dev          # http://localhost:5173
npm run dev:lan                   # accès depuis un téléphone du même réseau
```

### Créer le premier administrateur

1. S'inscrire normalement sur `/register`.
2. `sh infra/make-admin.sh <email>` (Docker) ou `infra\local\make-admin-local.ps1` (local).
3. Se déconnecter puis se reconnecter : le rôle est inscrit dans le jeton à la connexion.

### Activer les fonctions externes

| Fonction | Variable dans `.env` |
|---|---|
| Analyse IA | `GROQ_API_KEY` (ou toute API compatible OpenAI, `AI_BASE_URL`) |
| Envoi d'APK | `RELEASE_TRUSTED_SIGNER_SHA256` = empreinte SHA-256 du certificat de signature (`keytool -list -v -keystore ...`) |

---

## 15. Scénario de démonstration (15 minutes)

| Min | Démonstration | Point à souligner |
|---|---|---|
| 0-1 | Vitrine, carrousel, menu burger en réduisant la fenêtre | Accessibilité, responsive |
| 1-3 | Inscription d'Alice et de Bob ; passage d'un compte admin | Aucun admin par l'interface |
| 3-5 | Admin : ouverture de deux comptes EUR (IBAN généré), dépôt de 2 000 € pour Alice | Grand livre, routes admin protégées |
| 5-7 | Alice envoie un KYC, l'admin le prévisualise et le valide | Contrôle du contenu réel, pièce jointe + nosniff |
| 7-9 | Alice vire 100 € à Bob ; notification ; historique ; Bob voit +100 € | Idempotence, verrous, Kafka |
| 9-10 | Alice tente 999 999 € → refus ; l'admin bloque son compte → refus | Règles métier sous verrou |
| 10-11 | Postman : jeton d'Alice sur le compte de Bob → **404** ; jeton client sur une route admin → **403** ; `X-User-Id` falsifié → ignoré | Anti-IDOR, défense en profondeur |
| 11-12 | 11 connexions ratées en une minute → **429** | Anti-brute force |
| 12-13 | Script renommé en `.jpg` envoyé en KYC → refusé ; faux APK → 422 | Validation par le contenu |
| 13-14 | Coach : 50/30/20, coffre, analyse IA sans consentement → 403, puis avec | IA bridée et consentement |
| 14-15 | Une erreur affichée → copie du `traceId` → recherche dans les journaux | Observabilité |

---

## 16. Limites connues et pistes d'amélioration

Une démarche de sécurité honnête dit aussi ce qui n'est pas encore fait.

| Limite | Risque | Piste |
|---|---|---|
| Pas de **double authentification** à la connexion | Un mot de passe volé suffit pour se connecter | TOTP ou SMS ; la SCA existe déjà pour les coffres |
| **Énumération d'e-mail** : l'inscription répond 409 si l'e-mail existe, et une connexion avec un e-mail inconnu répond plus vite (BCrypt n'est pas calculé) | Un attaquant peut tester si une personne est cliente | Réponse d'inscription neutre et confirmation par e-mail ; calcul d'un BCrypt factice pour les e-mails inconnus |
| Pas de **verrouillage de compte** après des échecs | Brute force lent, réparti sur plusieurs IP | Compteur d'échecs par compte avec délai croissant |
| Pas de **jeton de rafraîchissement** | Reconnexion toutes les 15 minutes | Jeton de rafraîchissement rotatif dans un cookie `HttpOnly` |
| Pas de **révocation** immédiate des jetons | Un jeton reste valide jusqu'à son expiration (15 min au plus) | Liste de révocation dans Redis |
| Limitation de débit en **fail-open** | Si Redis tombe, plus de limite | Limite locale de secours en mémoire |
| Événements Kafka **sans outbox** | Kafka en panne au mauvais moment = notification perdue (l'argent, lui, est correct) | Patron *transactional outbox* |
| Pas de **HTTPS** en local, pas d'en-tête HSTS | Trafic en clair sur le réseau local | TLS au niveau d'un reverse proxy ou d'un Ingress, HSTS |
| Pièces KYC **non chiffrées** au repos | Accès au volume = accès aux pièces | Chiffrement applicatif ou stockage objet chiffré (S3 + KMS) |
| Compte bancaire ouvert **à la main** par un admin | Délai pour le client | Ouverture automatique à la validation KYC (point ouvert n°2 de `CONTRAT.md`) |
| SCA et notifications **simulées** en local | Le code SCA et les e-mails ne sont pas réellement envoyés | Brancher un fournisseur (l'interface `ScaProvider` est prête) |
| Pas d'**analyse dynamique** (DAST) automatisée en CI | Failles visibles seulement à l'exécution | OWASP ZAP en CI sur l'environnement de test |
| Pas de **signature des images** ni de SBOM publiés | Image remplacée dans le registre | Cosign et Syft |
| Analyses Jenkins non bloquantes (`--exit-code 0` pour Trivy fs) | Une vulnérabilité ne casse pas le build Jenkins (la CI GitHub, elle, bloque) | Seuil bloquant et liste d'exceptions justifiées |
| La clé Groq était présente dans un ancien `.env` local du Coach (non versionné) | Clé potentiellement exposée sur ce poste | **La révoquer** et en générer une nouvelle (`ETAPES.md`, étape 0) |
| Promesses de la vitrine (carte, « 10 minutes », « un IBAN par devise ») | Le backend ne gère pas encore de carte bancaire | Service « cartes » à créer, ou textes à adapter |

---

## 17. Glossaire

| Terme | Définition |
|---|---|
| **API Gateway** | Point d'entrée unique de l'API : filtre, authentifie et route vers le bon service |
| **APK** | Fichier d'installation d'une application Android |
| **apksig** | Bibliothèque de Google qui vérifie la signature des APK |
| **BCrypt** | Fonction de hachage lente conçue pour les mots de passe |
| **CI/CD** | Intégration et déploiement continus : vérifications automatiques à chaque modification |
| **Coupe-circuit** (*circuit breaker*) | Arrête d'appeler un service en panne pendant un temps, pour ne pas aggraver la situation |
| **CORS** | Règle du navigateur qui définit quels sites peuvent appeler l'API |
| **CSP** | *Content-Security-Policy* : liste des sources autorisées pour les scripts, les styles, etc. |
| **DevSecOps** | Intégrer la sécurité à chaque étape du développement, et non à la fin |
| **DLT** | *Dead letter topic* : file où l'on range les messages impossibles à traiter |
| **Flyway** | Outil de migrations versionnées du schéma de base |
| **Grand livre en partie double** | Chaque mouvement est écrit deux fois, au débit et au crédit : la somme est toujours nulle |
| **IBAN** | Numéro international de compte, avec une clé de contrôle (modulo 97) |
| **IDOR** | Accès aux données d'autrui en changeant un identifiant dans l'URL |
| **Idempotence** | Propriété d'une opération qui produit le même effet qu'elle soit exécutée une ou plusieurs fois |
| **JWKS** | Format standard de publication des clés publiques de vérification des JWT |
| **JWT** | Jeton signé contenant l'identité et le rôle de l'utilisateur |
| **Kafka** | Bus d'événements entre services |
| **KYC** | *Know Your Customer* : vérification de l'identité des clients |
| **Nombres magiques** | Premiers octets d'un fichier qui révèlent son vrai format |
| **RS256** | Signature RSA avec SHA-256 : clé privée pour signer, clé publique pour vérifier |
| **SAST / SCA** | Analyse statique du code / analyse des dépendances |
| **SCA (paiement)** | *Strong Customer Authentication* : code de confirmation pour une opération sensible |
| **SEPA** | Espace européen des paiements en euros |
| **STRIDE** | Méthode de classement des menaces (usurpation, altération, contestation, fuite, déni de service, élévation) |
| **traceId** | Identifiant d'une requête, présent dans tous les journaux qu'elle traverse |

---

## 18. Pour aller plus loin : les autres documents

| Document | Contenu |
|---|---|
| [`CONTRAT.md`](CONTRAT.md) | **Référence technique** : ports, routes, JWT, événements, format d'erreur, variables |
| [`GUIDE-APPLICATION.md`](GUIDE-APPLICATION.md) | Guide de l'interface, page par page |
| [`TESTS-FONCTIONNELS.md`](TESTS-FONCTIONNELS.md) | Scénario de test complet en ligne de commande |
| [`ETAPES.md`](ETAPES.md) | Historique détaillé de la construction du projet |
| [`README2.md`](README2.md) | Installation et lancement sans Docker, sur Windows |
| [`INTEGRATION.md`](INTEGRATION.md) | Intégration entre les services |
| [`README-FRONTEND.md`](README-FRONTEND.md) | Détails du frontend |
| `*/README.md` | Documentation propre à chaque service |
