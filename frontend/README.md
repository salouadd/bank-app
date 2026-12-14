# Tadbir Frontend

> Explication complète (fonctionnement, sécurité, questions du jury) : [README-SOUTENANCE.md](README-SOUTENANCE.md).

Application React unique pour Tadbir. Le navigateur appelle exclusivement l’`api-gateway`, avec
des chemins relatifs `/api/...` ; aucun microservice n’est exposé directement au frontend.

## Développement local

- Node.js 20 LTS (20.19 ou plus récent) et npm.
- Gateway disponible sur `http://localhost:8080`.

```sh
npm ci
npm run dev
```

Vite démarre sur `http://localhost:5173` et relaie `/api` et `/healthz` vers le gateway. Les appels
restent relatifs à l’origine du frontend.

## Scripts

| Commande                       | Usage                                                  |
| ------------------------------ | ------------------------------------------------------ |
| `npm run dev`                  | Serveur Vite avec rechargement à chaud                 |
| `npm run lint`                 | Vérification ESLint                                    |
| `npm run format`               | Formater avec Prettier                                 |
| `npm run format:check`         | Vérifier le formatage                                  |
| `npm run test -- --run`        | Tests Vitest                                           |
| `npm run build`                | Vérification TypeScript stricte et build de production |
| `npm audit --audit-level=high` | Audit des dépendances                                  |

`package-lock.json` est versionné ; utiliser `npm ci` pour installer les versions verrouillées.

## Fonctionnalités

- Authentification et inscription, jeton conservé en mémoire et `sessionStorage`, déconnexion
  automatique à l’expiration et avertissement une minute avant.
- Client Axios unique : Bearer, `X-Trace-Id`, normalisation des erreurs et gestion des sessions 401.
- Dashboard agrégé, comptes, soldes et historique V2 filtré et paginé.
- Bénéficiaires, virements avec écran de confirmation et clé d’idempotence conservée lors d’un
  nouvel essai, notifications et documents KYC.
- Coach financier : profil budgétaire, répartition, coffres avec SCA, recommandations, consentement,
  analyse IA et export/effacement des données.
- Interfaces ADMIN pour la gestion des comptes et la vérification KYC.

L’organisation suit `src/features/` par domaine/service. Les contrats et champs des requêtes sont
alignés sur `CONTRAT.md` et les DTO backend. Le rôle décodé du JWT ne sert qu’au contrôle de
navigation côté client ; le gateway et les services restent l’autorité de sécurité.

## Configuration et sécurité

Aucune URL de microservice, clé ou autre secret ne doit être intégrée au bundle. `.env.example` ne
contient aucune valeur secrète ; en développement, le proxy Vite cible le gateway local. Le build
désactive les source maps de production.

## Docker

Depuis la racine du dépôt :

```sh
docker compose up -d --build
```

Le frontend est accessible sur `http://localhost:3000`. Nginx non-root sert les fichiers statiques,
relaye `/api/` et `/healthz` vers `api-gateway:8080`, et applique les en-têtes de sécurité. Le
conteneur est read-only, avec ses fichiers temporaires sous `/tmp`.

Le port `8080` du gateway reste publié pour les tests et Postman ; la cible finale est de ne publier
que le port du frontend.
