# Frontend NeoBank : prompt de génération

Ce fichier contient un **prompt prêt à copier** dans l'assistant IA de VS Code (Claude Code, GitHub Copilot Chat en mode agent, Cursor...), **depuis la racine du dépôt** `devsecops/`.
Il demande de créer le dossier `frontend/` : une application **unique** pour tous les microservices, qui ne parle **qu'à l'api-gateway**.

## Avant de lancer le prompt

1. Installer **Node.js 20 LTS** (https://nodejs.org), puis vérifier : `node -v` et `npm -v`.
2. Extensions VS Code conseillées : **ESLint**, **Prettier**, **Docker**, **Tailwind CSS IntelliSense**.
3. Lancer le backend : `docker compose up -d --build` (le gateway répond sur http://localhost:8080/healthz).
4. Créer un premier admin si besoin : s'inscrire, puis `sh infra/make-admin.sh <email>` et se reconnecter.
5. Ouvrir le dossier `devsecops/` dans VS Code, ouvrir le chat de l'assistant et coller le prompt ci-dessous.

> Conseil : demandez à l'assistant de travailler **étape par étape** (section 10 du prompt) et vérifiez chaque étape avant de passer à la suivante.

---

## Le prompt (à copier en entier)

````text
Tu es un développeur frontend senior, attentif à la sécurité (contexte DevSecOps, application bancaire).
Crée le frontend de la plateforme NeoBank dans un nouveau dossier `frontend/` à la racine de ce dépôt.

==================================================================
0. AVANT D'ÉCRIRE DU CODE : LIS CES FICHIERS
==================================================================
- `CONTRAT.md` : la référence absolue (routes, JWT, en-têtes, format des données, erreurs). En cas de doute, c'est lui qui a raison.
- `docker-compose.yml` (racine) : réseau `backend`, seul `api-gateway` publie un port (8080), règles de durcissement des conteneurs.
- `api-gateway/src/main/java/com/neobank/gateway/config/RoutesConfig.java` et `api-gateway/src/main/resources/application.yml` : routes, CORS, rate limiting.
- Les DTO des services pour connaître les champs exacts des corps JSON. N'invente AUCUN champ :
  - `identity-service/src/main/java/com/neobank/identityservice/dto/`
  - `core-banking-service/src/main/java/com/banking/corebanking/**/*Response.java`
  - `payment-service/src/main/java/com/digitalbank/payments/**/` (TransferDtos, bénéficiaires)
  - `notification-service/src/main/java/**/` (entité/DTO Notification)
  - `financial-coach-service/src/main/java/com/neobank/coachservice/dto/*DTOs.java` et ses `controller/`
Si un champ n'est pas clair, écris-le dans un commentaire `// TODO vérifier` plutôt que de deviner.

==================================================================
1. PRINCIPES D'ARCHITECTURE (NON NÉGOCIABLES)
==================================================================
- UNE seule application frontend pour tous les microservices (pas de micro-frontends).
- Le frontend appelle UNIQUEMENT l'api-gateway, toujours avec des chemins relatifs `/api/...`. Jamais `identity-service:8081`, `localhost:8082`, etc.
- Le code est organisé par domaine métier, un dossier par microservice dans `src/features/`.
- Aucun secret dans le frontend (tout ce qui est dans le bundle est public). Pas de fichier `.env` versionné ; seulement un `.env.example`.

==================================================================
2. STACK TECHNIQUE
==================================================================
- Vite + React 18 + TypeScript (mode `strict: true`).
- React Router v6 (routes protégées + routes ADMIN).
- TanStack Query (React Query) pour les appels API, le cache et les états de chargement.
- Axios (une seule instance) pour le client HTTP.
- React Hook Form + Zod pour les formulaires et leur validation.
- Tailwind CSS pour le style (interface sobre et professionnelle de banque, responsive mobile/desktop).
- ESLint + Prettier.
- Tests : Vitest + React Testing Library (au minimum : client API, garde de routes, formulaire de virement, utilitaires de format).
- Dépendances : versions stables récentes, aucun paquet abandonné. Pas de bibliothèque inutile.

==================================================================
3. ARBORESCENCE ATTENDUE
==================================================================
frontend/
├── src/
│   ├── api/
│   │   ├── client.ts          # instance axios : baseURL "", ajout du Bearer, X-Trace-Id, gestion 401
│   │   ├── errors.ts          # type ApiError + parse de { code, message, traceId, fields? }
│   │   └── idempotency.ts     # génération de Idempotency-Key (crypto.randomUUID())
│   ├── auth/
│   │   ├── AuthContext.tsx    # token en mémoire, utilisateur courant, login/logout
│   │   ├── jwt.ts             # décodage du payload (userId, role, exp) SANS vérification de signature (le serveur vérifie)
│   │   ├── ProtectedRoute.tsx
│   │   └── AdminRoute.tsx
│   ├── features/
│   │   ├── auth/              # identity-service : login, inscription, profil
│   │   ├── kyc/               # identity-service : envoi et suivi des pièces, validation ADMIN
│   │   ├── accounts/          # core-banking-service : comptes, solde, historique
│   │   ├── payments/          # payment-service : bénéficiaires, virements
│   │   ├── notifications/     # notification-service
│   │   ├── coach/             # financial-coach-service
│   │   ├── dashboard/         # /api/dashboard/{accountId} (agrégé par le gateway)
│   │   └── admin/             # écrans ROLE_ADMIN
│   │   (chaque feature : api.ts, types.ts, hooks.ts, composants, pages)
│   ├── components/            # UI commune : Button, Input, Card, Table, Modal, Toast, Spinner, ErrorBanner
│   ├── layouts/               # AppLayout (menu latéral + en-tête), AuthLayout
│   ├── lib/                   # format.ts (montants, IBAN, dates), constants.ts
│   ├── App.tsx
│   └── main.tsx
├── public/
├── Dockerfile
├── nginx.conf
├── .dockerignore
├── .env.example
├── index.html
├── package.json
├── tsconfig.json
├── vite.config.ts
└── README.md

==================================================================
4. CLIENT HTTP ET AUTHENTIFICATION
==================================================================
JWT (CONTRAT.md §2) :
- `POST /api/users/login` {email, password} → {accessToken, tokenType, expiresIn}.
- Claims utiles : `userId` (UUID, LE vrai identifiant partout), `role` (ROLE_USER | ROLE_ADMIN), `exp`. Le claim `sub` (email) est informatif : ne jamais l'utiliser comme identifiant.
- Durée de vie : 15 minutes, et IL N'Y A PAS DE REFRESH TOKEN. À l'expiration, l'utilisateur doit se reconnecter.

Règles de stockage et de session :
- Garder le token en mémoire (state React) avec une copie en `sessionStorage` pour survivre à un rafraîchissement de page. JAMAIS en `localStorage`, jamais dans un cookie non HttpOnly créé côté JS.
- Programmer une déconnexion automatique à `exp`, avec un avertissement 1 minute avant (« Votre session expire, reconnectez-vous »).
- Au logout : effacer le token, vider le cache React Query et rediriger vers /login.

Instance axios (`src/api/client.ts`) :
- baseURL = "" (chemins relatifs `/api/...`). En dev, le proxy Vite redirige vers le gateway ; en prod, c'est Nginx.
- Intercepteur requête : `Authorization: Bearer <token>` si connecté, et `X-Trace-Id` = UUID sans accolades (format `^[A-Za-z0-9-]{8,64}$`).
- NE JAMAIS envoyer `X-User-Id` ni `X-User-Role` : le gateway les pose lui-même à partir du JWT.
- Intercepteur réponse :
  - 401 → logout + redirection vers /login avec le message « Session expirée ».
  - Toutes les erreurs → objet `ApiError { status, code, message, traceId, fields? }`.
- Timeout client : 10 s par défaut, 35 s pour `POST /api/v1/coach/analyze-budget` (IA : 30 s au gateway).

==================================================================
5. GESTION DES ERREURS (CONTRAT.md §8)
==================================================================
Forme commune : { "code": "...", "message": "...", "traceId": "...", "fields"?: { champ: message } }.
- Le comportement de l'UI dépend du champ `code`, JAMAIS du texte de `message`.
- `VALIDATION_ERROR` + `fields` → afficher chaque message sous le bon champ du formulaire.
- Messages en français par code : INSUFFICIENT_FUNDS (« Solde insuffisant »), ACCOUNT_NOT_ACTIVE, CURRENCY_MISMATCH, EMAIL_ALREADY_EXISTS, IDEMPOTENCY_CONFLICT, BUSINESS_RULE (plafond dépassé), NOT_FOUND, FORBIDDEN, AI_CONSENT_REQUIRED (rediriger vers la page consentement du coach), TOO_MANY_REQUESTS (« Trop de tentatives, réessayez dans une minute »), SERVICE_UNAVAILABLE / BAD_GATEWAY (« Service momentanément indisponible »), INTERNAL_ERROR, SCA_CHALLENGE_EXPIRED, SCA_VERIFICATION_FAILED, SCA_ATTEMPTS_EXCEEDED, DATA_ERASURE_BLOCKED.
- Toujours afficher le `traceId` en petit (« Référence : xxxx », copiable) pour le support.
- Ne jamais afficher de trace technique ni d'objet brut dans l'UI ; pas de `console.log` de token ou de données personnelles.

==================================================================
6. ÉCRANS ET ROUTES API (CONTRAT.md §4)
==================================================================
Pages publiques :
- /login : `POST /api/users/login`.
- /register : `POST /api/users/register` {email, password (8 à 72 caractères), firstName, lastName, dateOfBirth? (YYYY-MM-DD), address?, phoneNumber?}. Validation Zod identique aux contraintes du backend. Après l'inscription → page de connexion avec un message de succès.

Pages ROLE_USER (protégées) :
- /dashboard :
  - `GET /api/users/me` → {id, email, role, status, firstName, lastName, createdAt}
  - `GET /api/accounts/me` → liste de comptes {id, accountNumber (= IBAN), customerId, balance, createdAt}
  - `GET /api/dashboard/{accountId}` → {accountId, balance, transactions, notifications, degraded[]}.
    Si `degraded` n'est pas vide, afficher la page quand même avec un bandeau « Certaines informations sont indisponibles » pour les parties concernées.
  - Si l'utilisateur n'a aucun compte : message « Votre compte bancaire est en cours d'ouverture par un conseiller ».
- /accounts/:id :
  - `GET /api/accounts/{id}/balance` → {accountId, balance, currency}
  - `GET /api/v2/accounts/{id}/transactions?page&size&type&from&to` : historique paginé avec filtres (type, dates). Ne PAS utiliser l'ancienne route V1 dépréciée.
- /beneficiaries : `GET` et `POST /api/payments/beneficiaries` {name, iban, bic?}. IBAN : majuscules, espaces supprimés avant l'envoi, contrôle du format et de la clé (modulo 97) côté client.
- /transfers/new : un formulaire avec 3 types :
  - Interne : `POST /api/payments/transfers/internal` {sourceIban, destinationIban, amount, reference?}
  - SEPA (≤ 10 000 €) : `POST /api/payments/transfers/sepa` {sourceIban, beneficiaryId, amount, reference?}
  - Instantané (≤ 5 000 €) : `POST /api/payments/transfers/instant` (mêmes champs que SEPA)
  Règles OBLIGATOIRES :
  - En-tête `Idempotency-Key` = `crypto.randomUUID()`, générée UNE fois à l'ouverture de l'écran de confirmation, et RÉUTILISÉE telle quelle si l'utilisateur réessaie après un 503 ou une erreur réseau (aucun double débit). Nouvelle clé seulement pour un nouveau virement.
  - Étape de confirmation récapitulative avant l'envoi ; bouton désactivé pendant l'envoi (pas de double clic).
  - Montant : nombre positif, 2 décimales maximum, plafonds affichés et vérifiés côté client (le serveur reste l'autorité : 422 BUSINESS_RULE).
  - Réponses : 201 → page de détail du virement ; 404 → compte ou bénéficiaire introuvable ; 409 → fonds insuffisants ou compte inactif ; 422 → plafond ; 503 → bouton « Réessayer » avec la même clé.
- /transfers et /transfers/:id : `GET /api/payments/transfers`, `GET /api/payments/transfers/{id}` → {id, status (PENDING | COMPLETED | FAILED), type (INTERNAL | SEPA | INSTANT), sourceIban, destinationIban, amount, currency, reference, failureReason, createdAt}. Badge de couleur par statut ; un SEPA reste PENDING jusqu'au règlement (rafraîchissement périodique de la page de détail tant que PENDING, toutes les 10 s maximum).
- /notifications : `GET /api/notifications/{userId}` avec le `userId` du JWT (jamais une valeur saisie). Compteur dans l'en-tête de l'application.
- /kyc : `POST /api/kyc/upload` (multipart, 10 Mo maximum, vérifier taille et type côté client : PDF, JPEG, PNG) et `GET /api/kyc/documents` (statut de chaque pièce).
- /coach (financial-coach-service, champs exacts à lire dans `coachservice/dto/`) :
  - Profil budgétaire : `GET` et `PUT /api/v1/coach/profile`
  - Répartition : `POST /api/v1/coach/allocate`
  - Détection du salaire : `GET /api/v1/coach/salary/detect`
  - Recommandations : `GET /api/v1/coach/recommendations`
  - Coffres (vaults) : `GET` et `POST /api/v1/coach/vaults`, `PATCH` et `DELETE /api/v1/coach/vaults/{vaultId}`, verrouillage `POST .../{vaultId}/lock-intent` puis `.../lock-confirm` (défi SCA)
  - Analyse IA : `POST /api/v1/coach/analyze-budget`, AVEC consentement préalable (sinon 403 AI_CONSENT_REQUIRED) ; indicateur de chargement long (jusqu'à 30 s)
  - Vie privée (RGPD) : `GET` et `PUT /api/v1/coach/me/consent`, `GET /api/v1/coach/me/export` (télécharger le JSON), `DELETE /api/v1/coach/me/data` (avec une confirmation forte)
- /profile : informations de `GET /api/users/me`.

Pages ROLE_ADMIN (AdminRoute : `role === "ROLE_ADMIN"`, sinon page 403) :
- /admin/accounts : `GET /api/accounts` (tous), `POST /api/accounts` (création, `customerId` = userId du client), `PATCH /api/accounts/{id}/status`, `POST /api/accounts/{id}/deposit` et `/withdraw` (champs exacts dans les DTO de Core Banking).
- /admin/kyc : `GET /api/kyc/admin/pending`, `PUT /api/kyc/admin/documents/{id}/verify`, `PUT .../reject`, aperçu du fichier via `GET /api/kyc/admin/documents/{id}/file` (récupéré en blob avec le Bearer, puis affiché via `URL.createObjectURL`, révoqué ensuite).
Important : masquer les menus ADMIN côté client n'est qu'un confort visuel ; la vraie sécurité est faite par le gateway et les services.

==================================================================
7. FORMAT DES DONNÉES (CONTRAT.md §7)
==================================================================
- Montants : affichage `Intl.NumberFormat('fr-FR', { style: 'currency', currency })`. En envoi : nombre JSON à 2 décimales, toujours positif ; le sens (débit/crédit) vient du type de transaction (couleur rouge/vert).
- IBAN : affichage par groupes de 4 caractères, envoi en majuscules sans espaces. Masquer partiellement dans les listes (FR76 •••• •••• 1234).
- Dates : reçues en ISO 8601 UTC, affichées en heure locale `fr-FR`. Dates seules envoyées en `YYYY-MM-DD`.
- Identifiants : UUID en chaîne.

==================================================================
8. SÉCURITÉ FRONTEND (DevSecOps)
==================================================================
- Aucun `dangerouslySetInnerHTML`. Aucun `eval`. Aucun script tiers ni CDN (tout est empaqueté par Vite).
- Le token n'apparaît jamais dans une URL, un log ou un message d'erreur.
- En-têtes de sécurité posés par Nginx (voir section 9) : Content-Security-Policy stricte, X-Content-Type-Options, X-Frame-Options DENY, Referrer-Policy, Permissions-Policy.
- `npm audit --audit-level=high` doit passer ; fichier `package-lock.json` versionné, installation par `npm ci`.
- Pas de source maps en production (`build.sourcemap: false`).
- Le rate limiting du gateway s'applique (connexion : 10 essais par minute) : gérer le 429 proprement.

==================================================================
9. DÉVELOPPEMENT LOCAL ET DOCKERISATION
==================================================================
Développement (`npm run dev`, port 5173) — `vite.config.ts` :
  server: { port: 5173, proxy: { '/api': 'http://localhost:8080', '/healthz': 'http://localhost:8080' } }
(Le gateway autorise déjà l'origine http://localhost:5173 en CORS, mais avec le proxy les appels restent sur la même origine.)

Dockerfile multi-stage :
- Étape build : `node:24-alpine`, `npm ci`, `npm run build`.
- Étape finale : `nginxinc/nginx-unprivileged:1.30-alpine` (utilisateur non root), on copie `dist/` et `nginx.conf`, `EXPOSE 8080`.
- `HEALTHCHECK` (wget sur http://127.0.0.1:8080/).
- `.dockerignore` : node_modules, dist, .env*, .git, coverage.

`nginx.conf` :
- `listen 8080;` et `server_tokens off;`
- `location /api/` et `location = /healthz` → `proxy_pass http://api-gateway:8080;` avec `proxy_set_header Host $host;`, `X-Real-IP $remote_addr;`, `X-Forwarded-For $proxy_add_x_forwarded_for;`, `X-Forwarded-Proto $scheme;`.
- `client_max_body_size 10m;` (envoi KYC), `proxy_read_timeout 35s;` (analyse IA).
- `location /` → `try_files $uri /index.html;` (React Router).
- Cache long (`immutable`) pour `/assets/` (fichiers hachés par Vite), `no-cache` pour `index.html`.
- En-têtes de sécurité sur toutes les réponses, notamment :
  `Content-Security-Policy: default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'`
- gzip activé pour js/css/json/svg.

Ajouter dans le `docker-compose.yml` RACINE (sans casser l'existant, en reprenant l'ancre `*service` et les règles de durcissement) :
  frontend:
    <<: *service
    build: ./frontend
    ports:
      - "3000:8080"
    read_only: true
    tmpfs:
      - /tmp
    cap_drop: [ALL]
    security_opt: ["no-new-privileges:true"]
    depends_on:
      api-gateway: { condition: service_healthy }
Et dans le service `api-gateway`, ajouter `RATE_LIMIT_TRUSTED_PROXIES: "1"` : sinon, derrière Nginx, toutes les requêtes semblent venir de la même IP et la limite de débit par IP est partagée par tous les utilisateurs.
Garder pour l'instant le port 8080 du gateway publié (tests, Postman). Indique dans le README du frontend que la cible finale est de ne publier que le port du frontend.
Vérifier aussi que les fichiers temporaires de nginx-unprivileged (pid, cache) vont bien dans /tmp, pour fonctionner en `read_only`.

CI (`.github/workflows/ci.yml`) : ajouter un job `frontend` sur le modèle des autres : `npm ci`, `npm run lint`, `npm run test -- --run`, `npm audit --audit-level=high`, `npm run build`, construction de l'image Docker, scan Trivy de l'image.

==================================================================
10. ORDRE DE TRAVAIL (une étape à la fois, et vérification après chacune)
==================================================================
1. Initialiser Vite + React + TS, Tailwind, ESLint/Prettier, le proxy Vite. Vérifier : `npm run dev` affiche la page.
2. Client API, gestion des erreurs, AuthContext, pages login/register, routes protégées. Vérifier : inscription puis connexion contre le vrai backend.
3. Layout (menu, en-tête, déconnexion, compteur de notifications) + dashboard + comptes + historique.
4. Bénéficiaires + virements (idempotence, confirmation, gestion de chaque code d'erreur).
5. Notifications + KYC.
6. Coach financier (profil, coffres, consentement, analyse IA, RGPD).
7. Écrans ADMIN.
8. Tests Vitest.
9. Dockerfile, nginx.conf, ajout au docker-compose racine. Vérifier : `docker compose up -d --build` puis http://localhost:3000.
10. Job CI + `frontend/README.md` (installation, scripts, variables, architecture, dockerisation).

À la fin de chaque étape, résume ce qui a été fait, les commandes pour vérifier, et ce qui reste à faire.
Ne modifie AUCUN fichier des microservices Java, sauf `docker-compose.yml` et `.github/workflows/ci.yml` comme indiqué ci-dessus.
````

---

## Après la génération : vérification rapide

| Vérification | Commande ou action |
|---|---|
| Le frontend démarre en dev | `cd frontend && npm install && npm run dev` puis http://localhost:5173 |
| Les tests passent | `npm run test -- --run` |
| Aucune vulnérabilité haute | `npm audit --audit-level=high` |
| Le build de prod passe | `npm run build` |
| Tout fonctionne en conteneurs | `docker compose up -d --build` (depuis la racine) puis http://localhost:3000 |
| Les en-têtes de sécurité sont présents | `curl -I http://localhost:3000` (CSP, X-Frame-Options...) |
| Le proxy vers le gateway marche | `curl http://localhost:3000/healthz` |
| Pas de double débit | Lancer un virement, couper `payment-service`, réessayer : la même `Idempotency-Key` doit être envoyée (onglet Réseau du navigateur) |
