# Tests de fonctionnement de NeoBank (de bout en bout)

Ce guide vérifie que **toute la plateforme marche ensemble**, en passant uniquement par le gateway
(`http://localhost:8080`), comme le ferait un vrai client :

**inscription → connexion → compte → dépôt → virement → solde → notification → coach → dashboard**

Chaque étape affiche `[OK]` ou `[ECHEC]`. Les commandes sont en **PowerShell** (Windows) et se lancent
**dans la même fenêtre, dans l'ordre** : chaque étape réutilise les variables des précédentes.

> Les tests unitaires de chaque service (`./mvnw test`) ne remplacent pas ce guide : eux testent un service
> isolé ; ici, on teste le réseau Docker, le JWT entre services, Kafka et l'ordre de démarrage.

---

## 0. Démarrer la plateforme

> **Sans Docker ?** Suivre [`infra/local/README.md`](infra/local/README.md) : `infra\local\setup-local.ps1` (une fois) puis
> `infra\local\start-local.ps1` remplacent ce bloc. Le reste du guide est identique, sauf les deux commandes signalées « mode local ».

Prérequis : Docker Desktop lancé, Git Bash installé (pour les scripts `.sh`).

```powershell
cd C:\Users\bnsal\Downloads\devsecops
Copy-Item .env.example .env        # une seule fois, puis remplir CHAQUE mot de passe dans .env (lettres et chiffres)
bash infra/generate-keys.sh        # une seule fois : clés RSA des JWT dans infra/keys/
docker compose up -d --build       # 5 à 10 minutes la première fois
docker compose ps                  # attendre : les 6 services en "(healthy)"
```

Si un service n'est pas *healthy* au bout de 3 minutes : `docker compose logs <nom-du-service> --tail 80`.

---

## 1. Préparer la session PowerShell (fonctions utilitaires)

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

---

## 2. Inscription (Identity + événement Kafka `user.registered`)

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
bash infra/make-admin.sh $adminEmail
```

Mode local (sans Docker) : `powershell -ExecutionPolicy Bypass -File infra\local\make-admin-local.ps1 -Email $adminEmail`

---

## 3. Connexion (JWT RS256 émis par Identity)

```powershell
function Get-Token($email) {
    $r = Invoke-Api POST "/api/users/login" @{ email = $email; password = $PWD_TEST }
    if ($r.Status -ne 200) { Write-Host "Connexion de $email : $($r.Status) $($r.Raw)" }
    $r.Body.accessToken
}
$aliceToken = Get-Token $aliceEmail
$bobToken   = Get-Token $bobEmail
$adminToken = Get-Token $adminEmail       # APRÈS make-admin.sh : le rôle est lu à la connexion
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
Test-Step "L'administrateur a bien le rôle ADMIN" ($r.Body.role -match "ADMIN") "role=$($r.Body.role) : relancer make-admin.sh puis Get-Token"
```

---

## 4. Ouverture des comptes (Core Banking, par l'administrateur)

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

---

## 5. Dépôt initial (Core Banking, par l'administrateur)

```powershell
$r = Invoke-Api POST "/api/accounts/$aliceAccount/deposit" @{ amount = 2000.00; description = "Dépôt initial (test)" } -Token $adminToken -Headers @{ "Idempotency-Key" = (New-Key) }
Test-Step "Dépôt de 2000 EUR sur le compte d'Alice" ($r.Status -in 200,201) $r.Raw
```

---

## 6. Virement (Payments → Core Banking, événement Kafka `payment.completed`)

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

---

## 7. Soldes (Core Banking)

```powershell
$r = Invoke-Api GET "/api/accounts/$aliceAccount/balance" -Token $aliceToken
Test-Step "Solde d'Alice = 1850.00 (2000 - 150)" ([decimal]$r.Body.balance -eq 1850) $r.Raw

$r = Invoke-Api GET "/api/accounts/$bobAccount/balance" -Token $bobToken
Test-Step "Solde de Bob = 150.00" ([decimal]$r.Body.balance -eq 150) $r.Raw

$r = Invoke-Api GET "/api/accounts/$aliceAccount/balance" -Token $bobToken
Test-Step "Bob ne voit pas le solde d'Alice (404)" ($r.Status -eq 404 -and $r.Body.code -eq "NOT_FOUND") $r.Raw
```

---

## 8. Notifications (Kafka → Notification)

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

Si Alice n'a qu'**une** notification ou aucune : `docker compose logs payment-service notification-service --tail 60`
(Kafka démarre parfois plus lentement ; refaire ce bloc après 30 secondes).

---

## 9. Financial Coach (Coach → Core Banking)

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

---

## 10. Dashboard (agrégation par le gateway)

Un seul appel réunit le solde, les dernières opérations et les notifications.

```powershell
$r = Invoke-Api GET "/api/dashboard/$aliceAccount" -Token $aliceToken
Test-Step "Dashboard = 200" ($r.Status -eq 200) $r.Raw
Test-Step "Dashboard : aucune partie dégradée (degraded vide)" (@($r.Body.degraded).Count -eq 0) "degraded = $($r.Body.degraded -join ', ')"
Test-Step "Dashboard : solde = 1850.00" ([decimal]$r.Body.balance.balance -eq 1850) $r.Raw
```

---

## 11. Contrôles de sécurité transverses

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
docker compose logs --no-log-prefix 2>$null | Select-String "test-e2e-$run" | Select-Object -First 10
```

Mode local : `Select-String -Path infra\local\logs\*.log -Pattern "test-e2e-$run" | Select-Object -First 10`

---

## 12. Bilan

```powershell
if ($global:echecs -eq 0) { Write-Host "`nTOUT EST OK : la plateforme fonctionne de bout en bout." -ForegroundColor Green }
else { Write-Host "`n$($global:echecs) contrôle(s) en échec : voir les lignes [ECHEC] ci-dessus." -ForegroundColor Red }
```

---

## En cas d'échec : où regarder

| Symptôme | Cause probable | Commande |
|---|---|---|
| `/healthz` injoignable | gateway pas démarré ou pas *healthy* | `docker compose ps` puis `docker compose logs api-gateway --tail 80` |
| Inscription en 503 | Identity pas prêt (base, clés RSA) | `docker compose logs identity-service --tail 80` ; clés présentes dans `infra/keys/` ? |
| Tous les appels avec JWT en 401 | clés régénérées après le démarrage, ou horloge | `docker compose restart identity-service` puis se reconnecter |
| Admin en 403 sur `/api/accounts` | `make-admin.sh` lancé après la connexion | refaire `$adminToken = Get-Token $adminEmail` |
| Virement en 502 / 503 | Payments n'atteint pas Core Banking | `docker compose logs payment-service core-banking-service --tail 80` |
| Pas de notification | Kafka lent ou consommateur arrêté | `docker compose logs kafka notification-service --tail 80` |
| Dashboard avec `degraded` non vide | une des trois parties a échoué | le nom de la partie indique le service à regarder |

Pour retrouver une requête précise : prendre le `traceId` de la réponse d'erreur et le chercher dans
`docker compose logs`.

## Remettre à zéro

```powershell
docker compose down        # arrête tout, garde les données
docker compose down -v     # arrête tout ET efface les bases (on repart de zéro)
```
