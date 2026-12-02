# README 2 — Tester NeoBank sur votre machine (sans Docker), étape par étape

Ce document contient **tout le parcours**, dans l'ordre : préparation, démarrage, tests de fonctionnement de
chaque microservice, dépannage et arrêt. Il suffit de le suivre de haut en bas.

Toutes les commandes se tapent dans **PowerShell**, depuis le dossier du projet :

```powershell
cd C:\Users\bnsal\Downloads\devsecops
```

| Étape | Quoi | Fréquence |
|---|---|---|
| 1 | Installer les prérequis (Java, PostgreSQL, Kafka, `.env`) | une fois |
| 2 | Préparer les bases et les clés (`setup-local.ps1`) | une fois |
| 3 | Démarrer l'application (`start-local.ps1`) | à chaque séance |
| 4 | Vérifier que tout est prêt (`status-local.ps1`) | à chaque séance |
| 5 | Tester tout le parcours : inscription → connexion → compte → virement → solde → notification → coach → dashboard | à chaque séance |
| 6 | Tests à la main | si besoin |
| 7 | En cas d'échec : journaux et solutions | si besoin |
| 8 | Arrêter | en fin de séance |
| 9 | Tests automatiques de chaque service (`mvnw test`) | si besoin |

---

## 1. Prérequis (une seule fois)

### 1.1 Java 21

Déjà installé (Eclipse Temurin). Vérification :

```powershell
java -version        # doit afficher 21
```

### 1.2 PostgreSQL

Déjà installé dans `C:\pgsql`. Le démarrer (à refaire après chaque redémarrage du PC) :

```powershell
C:\pgsql\bin\pg_ctl -D C:\pgsql\data start
```

Il faut connaître le mot de passe de l'utilisateur `postgres` (celui que vous avez réinitialisé).

### 1.3 Kafka

1. Aller sur <https://kafka.apache.org/downloads> et télécharger le **binaire** `kafka_2.13-4.4.0.tgz`
   (pas la version « Source »).
2. Le décompresser dans `C:\kafka` :

```powershell
cd $HOME\Downloads
tar -xzf kafka_2.13-4.4.0.tgz
Move-Item kafka_2.13-4.4.0 C:\kafka
cd C:\Users\bnsal\Downloads\devsecops
Test-Path C:\kafka\libs        # doit afficher True
```

### 1.4 Fichier `.env`

Il existe déjà et il est rempli. S'il fallait le recréer :

```powershell
Copy-Item .env.example .env
notepad .env          # remplir chaque mot de passe : lettres et chiffres uniquement
```

`GROQ_API_KEY` peut rester vide : tout marche, sauf l'analyse IA du Coach.

### 1.5 Git for Windows

Déjà installé ; sert uniquement à générer les clés JWT si elles n'existent pas.

---

## 2. Préparer les bases et les clés (une seule fois)

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1
```

Le script demande le mot de passe de `postgres`, puis :

- vérifie le `.env` ;
- génère les clés RSA des JWT si elles manquent (`infra\keys\`) ;
- crée les 5 bases et leurs utilisateurs : `identity_db`, `core_banking`, `payments`, `notification_db`, `coach_db` ;
- vérifie que chaque service pourra s'y connecter.

Résultat attendu : une série de `[OK]`, puis `Préparation terminée`. Le script peut être relancé sans risque.

---

## 3. Démarrer l'application (à chaque séance)

PostgreSQL doit être démarré (étape 1.2).

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1
```

Le script :

1. démarre Kafka (et le prépare au premier lancement) ;
2. construit les 6 microservices (2 à 3 minutes la première fois) ;
3. les démarre dans l'ordre, en attendant que chacun soit prêt :
   Identity (8081) → Core Banking (8082) → Payments (8083), Notification (8084), Coach (8086) → gateway (8080).

Résultat attendu : `Plateforme démarrée : http://localhost:8080`.

Les fois suivantes, si vous n'avez pas modifié le code, ajoutez `-SkipBuild` pour démarrer en moins d'une minute :

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1 -SkipBuild
```

---

## 4. Vérifier que tout est prêt

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\status-local.ps1
```

Résultat attendu :

```text
Composant                 Port   État
kafka                     9092   OK
identity-service          8081   prêt
core-banking-service      8082   prêt
payment-service           8083   prêt
notification-service      8084   prêt
financial-coach-service   8086   prêt
api-gateway               8080   prêt
```

---

## 5. Tester tout le parcours

Copier-coller les blocs suivants **dans l'ordre, dans la même fenêtre PowerShell** : chaque bloc réutilise les
variables des précédents. Chaque contrôle affiche `[OK]` ou `[ECHEC]`. Tous les appels passent par le gateway
(`http://localhost:8080`), comme le ferait l'application cliente.

| Section | Microservices testés |
|---|---|
| 5.2 Inscription | Identity, Kafka (`user.registered`) |
| 5.3 Connexion | Identity (JWT) |
| 5.4 Comptes | Core Banking |
| 5.5 Dépôt | Core Banking |
| 5.6 Virement | Payments → Core Banking, Kafka (`payment.completed`) |
| 5.7 Soldes | Core Banking |
| 5.8 Notifications | Notification (via Kafka) |
| 5.9 Coach | Financial Coach → Core Banking |
| 5.9 bis Analyse IA (facultatif) | Financial Coach → Groq (consentement, analyse, historique) |
| 5.10 Dashboard | gateway → Core Banking + Notification |
| 5.11 Sécurité | gateway et tous les services |

### 5.1. Préparer la session PowerShell (fonctions utilitaires)

Copier-coller ce bloc **en entier**. Il ne fait aucun appel, il définit seulement des fonctions.

```powershell
$GW  = "http://localhost:8080"
$run = Get-Random -Maximum 999999          # suffixe : on peut relancer le guide sans conflit d'e-mail ou de compte
$PWD_TEST = "MotDePasse-Test-2026"         # mot de passe des comptes de test (8 caractères minimum)

# Appel HTTP vers le gateway : renvoie toujours Status, Body (JSON décodé), Raw et Headers, même en cas d'erreur
function Invoke-Api {
    param([string]$Method, [string]$Path, $Body = $null, [string]$Token = $null, [hashtable]$Headers = @{})
    $h = @{} + $Headers
    if ($Token) { $h["Authorization"] = "Bearer $Token" }
    $p = @{ Method = $Method; Uri = "$GW$Path"; Headers = $h; ContentType = "application/json; charset=utf-8"; UseBasicParsing = $true }
    if ($null -ne $Body) { $p.Body = [Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 10)) }
    try {
        $r = Invoke-WebRequest @p
        # Octets décodés en UTF-8 : sans "charset" dans la réponse, PowerShell 5.1 abîmerait les accents
        $status = [int]$r.StatusCode; $raw = [Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray()); $hdr = $r.Headers
    } catch {
        $resp = $_.Exception.Response
        if (-not $resp) { throw }                       # gateway injoignable : vraie erreur
        $status = [int]$resp.StatusCode; $hdr = $resp.Headers
        # Corps de l'erreur lu directement : ErrorDetails reste vide pour une réponse "chunked" (PowerShell 5.1)
        $raw = $null
        try {
            $flux = $resp.GetResponseStream()
            if ($flux.CanSeek) { $flux.Position = 0 }
            $raw = (New-Object IO.StreamReader($flux, [Text.Encoding]::UTF8)).ReadToEnd()
        } catch { }
        if (-not $raw) { $raw = $_.ErrorDetails.Message }
    }
    $json = $null
    if ($raw) { try { $json = $raw | ConvertFrom-Json } catch { } }
    [pscustomobject]@{ Status = $status; Body = $json; Raw = $raw; Headers = $hdr }
}

# Affiche le verdict d'un contrôle
$global:echecs = 0
function Test-Step {
    param([string]$Label, [bool]$Ok, $Detail = $null)
    if ($Ok) { Write-Host "[OK]    $Label" -ForegroundColor Green }
    else     { Write-Host "[ECHEC] $Label" -ForegroundColor Red; if ($Detail) { Write-Host "        $Detail" }; $global:echecs++ }
}

# IBAN français valide (clé de contrôle correcte) et unique : Payments vérifie la clé des IBAN
function New-TestIban {
    $bban  = -join (1..23 | ForEach-Object { Get-Random -Maximum 10 })
    $check = 98 - [int]([System.Numerics.BigInteger]::Parse($bban + "152700") % 97)
    "FR{0:D2}{1}" -f $check, $bban
}

# Nouvelle clé d'idempotence pour chaque mouvement d'argent
function New-Key { [guid]::NewGuid().ToString() }
```

Contrôle de départ :

```powershell
$r = Invoke-Api GET "/healthz"
Test-Step "Gateway joignable (/healthz = 200)" ($r.Status -eq 200) $r.Raw
```


### 5.2. Inscription (Identity + événement Kafka `user.registered`)

On crée trois utilisateurs : **Alice** (qui envoie l'argent), **Bob** (qui le reçoit) et un **administrateur**
(qui ouvre les comptes, comme le ferait le back-office).

```powershell
$aliceEmail = "alice.$run@example.com"
$bobEmail   = "bob.$run@example.com"
$adminEmail = "admin.$run@example.com"

foreach ($u in @(@($aliceEmail,"Alice","Martin"), @($bobEmail,"Bob","Durand"), @($adminEmail,"Admin","Banque"))) {
    $r = Invoke-Api POST "/api/users/register" @{ email = $u[0]; password = $PWD_TEST; firstName = $u[1]; lastName = $u[2] }
    Test-Step "Inscription de $($u[0]) (201)" ($r.Status -eq 201) "$($r.Status) $($r.Raw)"
}

# Un e-mail déjà inscrit est refusé
$r = Invoke-Api POST "/api/users/register" @{ email = $aliceEmail; password = $PWD_TEST; firstName = "A"; lastName = "M" }
Test-Step "E-mail en double refusé (409 EMAIL_ALREADY_EXISTS)" ($r.Status -eq 409 -and $r.Body.code -eq "EMAIL_ALREADY_EXISTS") $r.Raw
```

**Donner le rôle ADMIN** au troisième compte (aucune route publique ne le permet, c'est voulu) :

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\make-admin-local.ps1 -Email $adminEmail
```


### 5.3. Connexion (JWT RS256 émis par Identity)

```powershell
function Get-Token($email) {
    $r = Invoke-Api POST "/api/users/login" @{ email = $email; password = $PWD_TEST }
    if ($r.Status -ne 200) { Write-Host "Connexion de $email : $($r.Status) $($r.Raw)" }
    $r.Body.accessToken
}
$aliceToken = Get-Token $aliceEmail
$bobToken   = Get-Token $bobEmail
$adminToken = Get-Token $adminEmail       # APRÈS make-admin-local.ps1 : le rôle est lu à la connexion
Test-Step "Trois JWT obtenus" ([bool]$aliceToken -and [bool]$bobToken -and [bool]$adminToken)

# Mauvais mot de passe
$r = Invoke-Api POST "/api/users/login" @{ email = $aliceEmail; password = "mauvais-mot-de-passe" }
Test-Step "Mauvais mot de passe refusé (401 UNAUTHORIZED)" ($r.Status -eq 401 -and $r.Body.code -eq "UNAUTHORIZED") $r.Raw

# Identifiants (claim userId) : servent pour les comptes et les notifications
$aliceId = (Invoke-Api GET "/api/users/me" -Token $aliceToken).Body.id
$bobId   = (Invoke-Api GET "/api/users/me" -Token $bobToken).Body.id
Test-Step "Profils lus (/api/users/me)" ([bool]$aliceId -and [bool]$bobId) "alice=$aliceId bob=$bobId"

# Contenu du JWT d'Alice (lecture seule, pour contrôle : iss, aud, userId, role)
$part = $aliceToken.Split('.')[1].Replace('-','+').Replace('_','/'); $part += '=' * ((4 - $part.Length % 4) % 4)
$claims = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($part)) | ConvertFrom-Json
Test-Step "JWT : iss=identity-service, aud=neobank-api, userId présent" ($claims.iss -eq "identity-service" -and @($claims.aud) -contains "neobank-api" -and $claims.userId -eq $aliceId) ($claims | ConvertTo-Json -Compress)
$r = Invoke-Api GET "/api/users/me" -Token $adminToken
Test-Step "L'administrateur a bien le rôle ADMIN" ($r.Body.role -match "ADMIN") "role=$($r.Body.role) : relancer make-admin-local.ps1 puis Get-Token"
```


### 5.4. Ouverture des comptes (Core Banking, par l'administrateur)

Un nouvel utilisateur n'a pas encore de compte : l'administrateur le crée avec `customerId` = `userId`
(point ouvert n°2 de `CONTRAT.md`).

```powershell
$aliceIban = New-TestIban
$bobIban   = New-TestIban

$r = Invoke-Api POST "/api/accounts" @{ accountNumber = $aliceIban; customerId = $aliceId; accountType = "CHECKING"; currency = "EUR" } -Token $adminToken
Test-Step "Compte d'Alice créé (201)" ($r.Status -eq 201) $r.Raw
$aliceAccount = $r.Body.id

$r = Invoke-Api POST "/api/accounts" @{ accountNumber = $bobIban; customerId = $bobId; accountType = "CHECKING"; currency = "EUR" } -Token $adminToken
Test-Step "Compte de Bob créé (201)" ($r.Status -eq 201) $r.Raw
$bobAccount = $r.Body.id

# Un client ne peut pas ouvrir de compte lui-même
$r = Invoke-Api POST "/api/accounts" @{ accountNumber = (New-TestIban); customerId = $aliceId; accountType = "CHECKING"; currency = "EUR" } -Token $aliceToken
Test-Step "Ouverture par un client refusée (403)" ($r.Status -eq 403) $r.Raw

# Alice voit son compte
$r = Invoke-Api GET "/api/accounts/me" -Token $aliceToken
Test-Step "Alice voit son compte (/api/accounts/me)" ($r.Status -eq 200 -and @($r.Body).id -contains $aliceAccount) $r.Raw
```


### 5.5. Dépôt initial (Core Banking, par l'administrateur)

```powershell
$r = Invoke-Api POST "/api/accounts/$aliceAccount/deposit" @{ amount = 2000.00; description = "Dépôt initial (test)" } -Token $adminToken -Headers @{ "Idempotency-Key" = (New-Key) }
Test-Step "Dépôt de 2000 EUR sur le compte d'Alice" ($r.Status -in 200,201) $r.Raw
```


### 5.6. Virement (Payments → Core Banking, événement Kafka `payment.completed`)

Alice envoie 150 EUR à Bob. Payments vérifie que le compte source est à Alice, puis Core Banking exécute
le virement (seule source de vérité des soldes).

```powershell
$cle = New-Key
$virement = @{ sourceIban = $aliceIban; destinationIban = $bobIban; amount = 150.00; reference = "Test de bout en bout" }

$r = Invoke-Api POST "/api/payments/transfers/internal" $virement -Token $aliceToken -Headers @{ "Idempotency-Key" = $cle }
Test-Step "Virement de 150 EUR créé (201, COMPLETED)" ($r.Status -eq 201 -and $r.Body.status -eq "COMPLETED") $r.Raw
$transferId = $r.Body.id

# Même clé + même corps = même virement, rien n'est débité deux fois
$r = Invoke-Api POST "/api/payments/transfers/internal" $virement -Token $aliceToken -Headers @{ "Idempotency-Key" = $cle }
Test-Step "Rejeu avec la même Idempotency-Key = même virement" ($r.Body.id -eq $transferId) $r.Raw

# Sans Idempotency-Key
$r = Invoke-Api POST "/api/payments/transfers/internal" $virement -Token $aliceToken
Test-Step "Sans Idempotency-Key = 400" ($r.Status -eq 400) $r.Raw

# Solde insuffisant
$r = Invoke-Api POST "/api/payments/transfers/internal" @{ sourceIban = $aliceIban; destinationIban = $bobIban; amount = 999999.00 } -Token $aliceToken -Headers @{ "Idempotency-Key" = (New-Key) }
Test-Step "Solde insuffisant = 409 INSUFFICIENT_FUNDS" ($r.Status -eq 409 -and $r.Body.code -eq "INSUFFICIENT_FUNDS") $r.Raw

# Bob ne peut pas vider le compte d'Alice
$r = Invoke-Api POST "/api/payments/transfers/internal" @{ sourceIban = $aliceIban; destinationIban = $bobIban; amount = 10.00 } -Token $bobToken -Headers @{ "Idempotency-Key" = (New-Key) }
Test-Step "Virement depuis le compte d'un autre = 404 (on ne révèle pas qu'il existe)" ($r.Status -eq 404) $r.Raw

# Historique des virements d'Alice
$r = Invoke-Api GET "/api/payments/transfers" -Token $aliceToken
Test-Step "Historique : le virement apparaît" (@($r.Body).id -contains $transferId) $r.Raw
```


### 5.7. Soldes (Core Banking)

```powershell
$r = Invoke-Api GET "/api/accounts/$aliceAccount/balance" -Token $aliceToken
Test-Step "Solde d'Alice = 1850.00 (2000 - 150)" ([decimal]$r.Body.balance -eq 1850) $r.Raw

$r = Invoke-Api GET "/api/accounts/$bobAccount/balance" -Token $bobToken
Test-Step "Solde de Bob = 150.00" ([decimal]$r.Body.balance -eq 150) $r.Raw

$r = Invoke-Api GET "/api/accounts/$aliceAccount/balance" -Token $bobToken
Test-Step "Bob ne voit pas le solde d'Alice (404)" ($r.Status -eq 404 -and $r.Body.code -eq "NOT_FOUND") $r.Raw
```


### 5.8. Notifications (Kafka → Notification)

Les événements passent par Kafka : on laisse quelques secondes au consommateur.

```powershell
Start-Sleep -Seconds 5
$r = Invoke-Api GET "/api/notifications/$aliceId" -Token $aliceToken
$nb = @($r.Body).Count
Test-Step "Alice a au moins 2 notifications (inscription + virement)" ($r.Status -eq 200 -and $nb -ge 2) "$nb notification(s) : $($r.Raw)"
@($r.Body) | Select-Object createdAt, channel, status, content | Format-Table -AutoSize

$r = Invoke-Api GET "/api/notifications/$aliceId" -Token $bobToken
Test-Step "Bob ne lit pas les notifications d'Alice (403)" ($r.Status -eq 403) $r.Raw
```

Si Alice n'a qu'**une** notification ou aucune : regarder `infra\local\logs\payment-service.log` et
`infra\local\logs\notification-service.log` (Kafka démarre parfois plus lentement ; refaire ce bloc après 30 secondes).


### 5.9. Financial Coach (Coach → Core Banking)

La détection du salaire lit les entrées d'argent d'Alice dans Core Banking. Elle exige **au moins deux
crédits de 1500 ou plus, espacés de 25 à 35 jours** : avec un seul dépôt aujourd'hui, la réponse attendue
est donc « pas de salaire détecté », ce qui prouve quand même que le Coach a bien interrogé Core Banking.

```powershell
$r = Invoke-Api GET "/api/v1/coach/salary/detect" -Token $aliceToken
Test-Step "Détection du salaire : 200, réponse du Coach" ($r.Status -eq 200 -and $null -ne $r.Body.salaryDetected) $r.Raw
Write-Host "        salaryDetected=$($r.Body.salaryDetected) : $($r.Body.message)"

$r = Invoke-Api POST "/api/v1/coach/allocate" @{ netMonthlyIncome = 10000 } -Token $aliceToken
Test-Step "Allocation budgétaire 50/30/20 (200)" ($r.Status -eq 200) $r.Raw

$r = Invoke-Api POST "/api/v1/coach/analyze-budget" @{ categorizedExpenses = @{ LOGEMENT = 800 }; userFinancialGoal = "Epargner" } -Token $aliceToken
Test-Step "Analyse IA refusée sans consentement (403 AI_CONSENT_REQUIRED)" ($r.Status -eq 403 -and $r.Body.code -eq "AI_CONSENT_REQUIRED") $r.Raw
```


### 5.9 bis. Analyse IA des dépenses (Coach → Groq)

**Facultatif** : il faut une clé `GROQ_API_KEY` dans `.env`, présente **au démarrage** de la plateforme (après avoir
ajouté ou changé la clé : `stop-local.ps1` puis `start-local.ps1 -SkipBuild`). Sans clé, ce bloc échoue, c'est normal.

L'analyse exige d'abord le **consentement** de l'utilisateur au traitement de ses données par l'IA (RGPD) ; le
bloc 5.9 a vérifié qu'elle est refusée sans lui. La réponse de Groq peut prendre plusieurs secondes : le gateway
accorde 30 s à cette route (3 s pour les autres).

```powershell
# 1. Alice donne son consentement
$r = Invoke-Api PUT "/api/v1/coach/me/consent" @{ consented = $true; policyVersion = "1.0" } -Token $aliceToken
Test-Step "Consentement IA donné" ($r.Status -eq 200 -and $r.Body.consented) $r.Raw

# 2. Analyse de ses dépenses (catégories reconnues : LOGEMENT, ALIMENTATION, TRANSPORT, LOISIRS,
#    RESTAURATION_LIVRAISONS, STREAMING_ABONNEMENTS, SHOPPING, SANTE ; toute autre devient AUTRE)
$depenses = @{ LOGEMENT = 3000; ALIMENTATION = 1800; TRANSPORT = 600; STREAMING_ABONNEMENTS = 250; RESTAURATION_LIVRAISONS = 400 }
$r = Invoke-Api POST "/api/v1/coach/analyze-budget" @{ categorizedExpenses = $depenses; userFinancialGoal = "Constituer une epargne de secours" } -Token $aliceToken
Test-Step "Analyse IA (200)" ($r.Status -eq 200) $r.Raw

# 3. Vraie réponse de l'IA, ou réponse de secours ? (secours = aucun conseil, 0 d'économie)
Test-Step "Conseils produits par l'IA (pas la réponse de secours)" (@($r.Body.verifiedAdvices).Count -gt 0) $r.Body.coachSummary
Test-Step "Économies proposées <= dépenses réelles (vérifié par le Coach)" ((@($r.Body.verifiedAdvices) | Where-Object { [decimal]$_.potentialSavings -gt [decimal]$_.currentSpending }).Count -eq 0)
Write-Host "        Économies potentielles : $($r.Body.potentialMonthlySavings) par mois"
@($r.Body.verifiedAdvices) | Select-Object category, adviceType, currentSpending, potentialSavings | Format-Table -AutoSize

# 4. Les recommandations sont historisées
$r = Invoke-Api GET "/api/v1/coach/recommendations?page=0&size=10" -Token $aliceToken
Test-Step "Historique des recommandations (200)" ($r.Status -eq 200) $r.Raw
```

À savoir sur le résultat :

- Les phrases des conseils sont des **textes fixes** (un par type de conseil) : c'est voulu. L'IA choisit
  seulement la catégorie, le type de conseil et le montant, et le Coach vérifie chaque montant. Son texte libre
  n'est jamais affiché (protection contre les hallucinations et les injections).
- L'IA ne donne pas forcément un conseil pour chaque catégorie.
- Au plus **5 analyses par minute** et par utilisateur : au-delà, `429 TOO_MANY_REQUESTS`.

| Résultat | Cause | Que faire |
|---|---|---|
| `Conseils produits par l'IA` en échec, message « L'analyse IA est indisponible » | appel à Groq refusé ou en erreur (clé absente, invalide, révoquée, quota) | `Select-String -Path infra\local\logs\financial-coach-service.log -Pattern "fournisseur IA"`, vérifier `GROQ_API_KEY`, redémarrer |
| `503 SERVICE_UNAVAILABLE` | gateway construit avant la correction du délai (3 s) | `stop-local.ps1` puis `start-local.ps1` **sans** `-SkipBuild` |
| `403 AI_CONSENT_REQUIRED` | consentement non enregistré | refaire l'étape 1 du bloc |


### 5.10. Dashboard (agrégation par le gateway)

Un seul appel réunit le solde, les dernières opérations et les notifications.

```powershell
$r = Invoke-Api GET "/api/dashboard/$aliceAccount" -Token $aliceToken
Test-Step "Dashboard = 200" ($r.Status -eq 200) $r.Raw
Test-Step "Dashboard : aucune partie dégradée (degraded vide)" (@($r.Body.degraded).Count -eq 0) "degraded = $($r.Body.degraded -join ', ')"
Test-Step "Dashboard : solde = 1850.00" ([decimal]$r.Body.balance.balance -eq 1850) $r.Raw
```


### 5.11. Contrôles de sécurité transverses

```powershell
$r = Invoke-Api GET "/api/accounts/me"
Test-Step "Sans JWT = 401 au format {code, message, traceId}" ($r.Status -eq 401 -and $r.Body.code -eq "UNAUTHORIZED" -and $r.Body.traceId) $r.Raw

$r = Invoke-Api GET "/api/accounts/me" -Token ($aliceToken.Substring(0, $aliceToken.Length - 3) + "abc")
Test-Step "JWT altéré = 401" ($r.Status -eq 401) $r.Raw

$r = Invoke-Api POST "/api/v2/transfers" @{} -Token $adminToken
Test-Step "Virement Core Banking direct interdit, même à l'ADMIN (403)" ($r.Status -eq 403) $r.Raw

$r = Invoke-Api GET "/api/accounts/me" -Token $aliceToken -Headers @{ "X-Trace-Id" = "test-e2e-$run" }
Test-Step "X-Trace-Id renvoyé tel quel" ("$($r.Headers['X-Trace-Id'])" -eq "test-e2e-$run") "reçu : $($r.Headers['X-Trace-Id'])"

$r = Invoke-Api GET "/api/accounts/me" -Token $aliceToken -Headers @{ "X-User-Id" = $bobId }
Test-Step "X-User-Id envoyé par le client ignoré (Alice voit SES comptes)" (@($r.Body).customerId -notcontains $bobId) $r.Raw
```

Le `traceId` se retrouve dans les logs : le gateway journalise chaque requête ; un service n'écrit une ligne
(avec ce `traceId`) que lorsqu'il a quelque chose à journaliser (erreur, opération), pas pour une simple lecture réussie :

```powershell
Select-String -Path infra\local\logs\*.log -Pattern "test-e2e-$run" | Select-Object -First 10
```


### 5.12. Bilan

```powershell
if ($global:echecs -eq 0) { Write-Host "`nTOUT EST OK : la plateforme fonctionne de bout en bout." -ForegroundColor Green }
else { Write-Host "`n$($global:echecs) contrôle(s) en échec : voir les lignes [ECHEC] ci-dessus." -ForegroundColor Red }
```



---

## 6. Tests à la main

Dans la même fenêtre (après la section 5), les variables `$aliceToken`, `$bobToken`, `$adminToken`, `$aliceId`,
`$aliceAccount`, `$aliceIban`, `$bobIban`... existent déjà. Exemples :

```powershell
(Invoke-Api GET "/api/accounts/me" -Token $aliceToken).Body                      # comptes d'Alice
(Invoke-Api GET "/api/accounts/$aliceAccount/balance" -Token $aliceToken).Body   # solde
(Invoke-Api GET "/api/payments/transfers" -Token $aliceToken).Body               # virements
(Invoke-Api GET "/api/notifications/$aliceId" -Token $aliceToken).Body           # notifications
(Invoke-Api GET "/api/v1/coach/profile" -Token $aliceToken).Body                 # profil budgétaire (50/30/20 par défaut)

# Nouveau virement de 25 EUR d'Alice vers Bob
(Invoke-Api POST "/api/payments/transfers/internal" @{ sourceIban = $aliceIban; destinationIban = $bobIban; amount = 25.00; reference = "Essai" } -Token $aliceToken -Headers @{ "Idempotency-Key" = (New-Key) }).Body
```

Avec Postman ou Insomnia : appeler `http://localhost:8080/...` avec l'en-tête
`Authorization: Bearer <accessToken>` (jeton obtenu par `POST /api/users/login`).

Routes principales (détail : `CONTRAT.md` §4) :

| Service | Routes via le gateway |
|---|---|
| Identity | `POST /api/users/register`, `POST /api/users/login`, `GET /api/users/me`, `/api/kyc/**` |
| Core Banking | `/api/accounts/**` (ADMIN : création, dépôt, retrait, statut), `/api/v2/accounts/{id}/transactions` |
| Payments | `POST /api/payments/transfers/internal` (`Idempotency-Key` obligatoire), `GET /api/payments/transfers` |
| Notification | `GET /api/notifications/{userId}` |
| Financial Coach | `/api/v1/coach/**` |
| Gateway | `GET /api/dashboard/{accountId}`, `GET /healthz` |

---

## 7. En cas d'échec

Chaque ligne `[ECHEC]` affiche la réponse du serveur, qui contient un `traceId`.

**Journaux** : `infra\local\logs\<service>.log`

```powershell
# Suivre un service en direct
Get-Content infra\local\logs\payment-service.log -Tail 50 -Wait

# Retrouver une requête par son traceId, dans tous les services
Select-String -Path infra\local\logs\*.log -Pattern "<traceId>"
```

| Symptôme | Cause probable | Solution |
|---|---|---|
| `setup-local.ps1` : « PostgreSQL ne répond pas » | PostgreSQL arrêté | `C:\pgsql\bin\pg_ctl -D C:\pgsql\data start` |
| `setup-local.ps1` : échec d'authentification | mauvais mot de passe `postgres` | relancer et saisir le bon mot de passe |
| `start-local.ps1` : « Kafka introuvable » | Kafka pas dans `C:\kafka` | étape 1.3, ou option `-KafkaHome <dossier>` |
| `start-local.ps1` : « Ports déjà occupés » | la plateforme tourne déjà | `stop-local.ps1`, puis relancer |
| un service « n'est pas prêt » | erreur au démarrage | le script affiche la fin de son journal ; voir `infra\local\logs\<service>.log` |
| Flyway : « aucun schéma n'a été sélectionné pour cette création » ou « must be owner of table » ; ou `setup-local.ps1` signale « des restes d'anciens essais » | la base existait avant (anciens essais) avec des tables appartenant à `postgres` | `stop-local.ps1`, puis `setup-local.ps1 -Reinitialiser` (recrée seulement ces bases, après confirmation `OUI`), puis `start-local.ps1 -SkipBuild` |
| `/healthz` injoignable | gateway arrêté | `status-local.ps1`, puis journal `api-gateway.log` |
| admin en 403 sur `/api/accounts` | `make-admin-local.ps1` lancé après la connexion | refaire `$adminToken = Get-Token $adminEmail` |
| virement en 502 / 503 | Payments n'atteint pas Core Banking | journaux `payment-service.log` et `core-banking-service.log` |
| pas de notification | Kafka lent ou arrêté | attendre 30 s et refaire 5.8 ; journaux `kafka.log` et `notification-service.log` |
| dashboard avec `degraded` non vide | une partie a échoué | le nom de la partie indique le service à regarder |
| Kafka ne redémarre plus | données Kafka abîmées | `stop-local.ps1`, supprimer `infra\local\data\kafka\`, relancer |

---

## 8. Arrêter

```powershell
powershell -ExecutionPolicy Bypass -File infra\local\stop-local.ps1
```

Arrête les 6 services et Kafka. Les données restent dans les bases PostgreSQL. PostgreSQL continue de tourner ;
pour l'arrêter aussi :

```powershell
C:\pgsql\bin\pg_ctl -D C:\pgsql\data stop
```

**Repartir de zéro** (efface utilisateurs, comptes, virements...) : arrêter, supprimer les 5 bases en tant que
`postgres` et le dossier `infra\local\data\`, puis refaire l'étape 2.

---

## 9. Tests automatiques de chaque service

Ils testent un microservice seul, sans les autres. Dans le dossier du service :

```powershell
cd core-banking-service
.\mvnw.cmd test
cd ..
```

Les tests qui démarrent l'application complète ont besoin d'une base PostgreSQL. Avant de lancer `mvnw`,
indiquer laquelle (exemple avec la base de Core Banking créée à l'étape 2) :

```powershell
$env:SPRING_DATASOURCE_URL      = "jdbc:postgresql://localhost:5432/core_banking"
$env:SPRING_DATASOURCE_USERNAME = "banking"
$env:SPRING_DATASOURCE_PASSWORD = "<valeur de BANKING_DB_PASSWORD dans .env>"
```

Résultats de référence (2026-12-02) : Identity 60, Core Banking 60, Payments 40, Coach 61, Notification 6 et
gateway 134 tests, tous réussis.

---

## Différences avec la version Docker

| | Docker (`docker compose up`) | Local (ce document) |
|---|---|---|
| Ports | seul 8080 publié | 8080 à 8086 joignables sur la machine |
| Limite de débit du gateway | oui (Redis) | non (pas de Redis) |
| Logs | JSON | texte, dans `infra\local\logs\` |
| Premier admin | `sh infra/make-admin.sh <email>` | `infra\local\make-admin-local.ps1 -Email <email>` |

Version Docker : `TESTS-FONCTIONNELS.md`. Détail des scripts locaux : `infra/local/README.md`.
