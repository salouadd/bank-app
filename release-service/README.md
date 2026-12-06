# release-service

Distribution des APK de l'application mobile NeoBank (CONTRAT.md §4.8). Port interne **8087**, base `release_db`.

## Ce que fait le service

- Un **ADMIN** envoie un APK (`POST /releases`). Il est contrôlé puis enregistré en **brouillon** (`DRAFT`).
- L'ADMIN le **publie** (`PATCH /releases/{id}/publish`) ou le **révoque** (`PATCH /releases/{id}/revoke`).
- Les **utilisateurs** voient la dernière version (`GET /releases/latest`) et la téléchargent (`GET /releases/{id}/download`).
- L'**app mobile** demande au démarrage s'il existe une mise à jour (`GET /releases/check-update?versionCode=N`, route publique).

## Contrôles de sécurité à l'envoi (`apk/ApkInspector`)

Tout est lu dans le fichier lui-même, jamais dans son nom ni son `Content-Type` :

1. Le fichier commence par la signature ZIP (`PK\3\4`).
2. Le manifeste binaire Android est lisible et le package vaut `RELEASE_PACKAGE_NAME`.
3. L'APK n'est pas `debuggable`, sauf si `RELEASE_ALLOW_DEBUGGABLE=true` (jamais en production).
4. La signature est valide (bibliothèque **apksig** de Google), avec le schéma **v2 ou plus**, et l'empreinte SHA-256 du certificat figure dans `RELEASE_TRUSTED_SIGNER_SHA256`. Si cette liste est vide, **tout envoi est refusé**.
5. Le `versionCode` est supérieur à tous ceux déjà envoyés, révoqués compris.

Le fichier est rangé sous un nom aléatoire (`apks/<uuid>.apk`) ; son SHA-256 est enregistré et renvoyé aux utilisateurs.

## Configurer le certificat de confiance

```sh
keytool -list -v -keystore release.jks -alias neobank | grep SHA256
# SHA256: AB:CD:...   → copier la valeur (avec ou sans ":") dans RELEASE_TRUSTED_SIGNER_SHA256
```

Plusieurs certificats : séparez les empreintes par des virgules (utile pendant une rotation de clé).

## Lancer et tester

```sh
./mvnw test      # 33 tests, sans base de données (les APK de test sont générés et signés à la volée)
```

Variables : voir le récapitulatif de `CONTRAT.md`.
