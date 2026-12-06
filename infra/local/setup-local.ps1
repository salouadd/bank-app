<#
.SYNOPSIS
    Préparation du mode local (sans Docker), à lancer UNE fois : clés JWT, bases et utilisateurs PostgreSQL.

.DESCRIPTION
    - Vérifie le .env de la racine (mêmes variables que pour Docker).
    - Génère les clés RSA des JWT si elles manquent (infra/keys/, via Git Bash).
    - Crée dans VOTRE PostgreSQL un utilisateur et une base par service, comme infra/postgres/init.sh le fait
      dans Docker. Relançable sans risque : un utilisateur qui existe déjà reçoit le mot de passe du .env,
      une base qui existe déjà est gardée.
    - Une base qui existait AVANT (anciens essais) et dont les tables appartiennent à un autre utilisateur
      (souvent "postgres") ferait échouer Flyway : le script s'arrête et l'indique. -Reinitialiser supprime
      puis recrée UNIQUEMENT ces bases-là, après confirmation au clavier (leurs anciennes données sont perdues).
    Le mot de passe du superutilisateur PostgreSQL est demandé au clavier (ou lu dans $env:PGPASSWORD).

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1 -Reinitialiser
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1 -PgPort 5433 -PgBin 'C:\pgsql\bin'
#>
param(
    [string]$PgHost = 'localhost',
    [int]$PgPort = 5432,
    [string]$PgSuperUser = 'postgres',
    [string]$PgBin,
    [switch]$Reinitialiser
)
. (Join-Path $PSScriptRoot '_commun.ps1')

# Un utilisateur et une base par service (CONTRAT.md §1, comme infra/postgres/init.sh)
$Bases = @(
    @{ User = 'identity'; Base = 'identity_db';     Var = 'IDENTITY_DB_PASSWORD' },
    @{ User = 'banking';  Base = 'core_banking';    Var = 'BANKING_DB_PASSWORD' },
    @{ User = 'payments'; Base = 'payments';        Var = 'PAYMENTS_DB_PASSWORD' },
    @{ User = 'notif';    Base = 'notification_db'; Var = 'NOTIF_DB_PASSWORD' },
    @{ User = 'coach';    Base = 'coach_db';        Var = 'COACH_DB_PASSWORD' },
    @{ User = 'release';  Base = 'release_db';      Var = 'RELEASE_DB_PASSWORD' }
)

Write-Etape "1. Fichier .env"
$envs = Read-DotEnv
Assert-EnvVars $envs (@($Bases | ForEach-Object { $_.Var }) + @('BANKING_ADMIN_PASSWORD', 'BANKING_OPERATOR_PASSWORD', 'PAYMENT_SERVICE_PASSWORD'))
foreach ($b in $Bases) {
    # Le mot de passe est inséré dans du SQL : lettres et chiffres uniquement (règle de .env.example)
    if ($envs[$b.Var] -notmatch '^[A-Za-z0-9]+$') { throw "$($b.Var) : lettres et chiffres uniquement" }
}
Write-Ok ".env complet"
if (-not $envs['GROQ_API_KEY']) { Write-Host "        GROQ_API_KEY vide : tout marche sauf l'analyse IA du Coach." }

Write-Etape "2. Clés RSA des JWT"
if (Test-Path (Join-Path $Racine 'infra\keys\jwt-private.pem')) {
    Write-Ok "déjà présentes dans infra\keys\"
} else {
    $bash = 'C:\Program Files\Git\bin\bash.exe'
    if (-not (Test-Path $bash)) { throw "Git Bash introuvable ($bash) : installez Git for Windows, ou lancez infra/generate-keys.sh à la main." }
    & $bash ((Join-Path $Racine 'infra\generate-keys.sh') -replace '\\', '/')
    if ($LASTEXITCODE -ne 0) { throw "La génération des clés a échoué" }
    Write-Ok "générées dans infra\keys\ (hors Git)"
}

Write-Etape "3. Bases PostgreSQL sur ${PgHost}:$PgPort"
$psql = Find-Psql $PgBin
if (-not (Test-Port $PgPort $PgHost)) {
    throw "PostgreSQL ne répond pas sur ${PgHost}:$PgPort. Démarrez-le, par exemple : C:\pgsql\bin\pg_ctl -D C:\pgsql\data start"
}
if ($env:PGPASSWORD) {
    $motDePasse = $env:PGPASSWORD
} else {
    $saisie = Read-Host "Mot de passe du superutilisateur PostgreSQL '$PgSuperUser'" -AsSecureString
    $motDePasse = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($saisie))
}

function Invoke-Super([string]$Database, [string]$Sql, [string[]]$Extra = @()) {
    Invoke-Psql -Psql $psql -PgHost $PgHost -PgPort $PgPort -User $PgSuperUser -Password $motDePasse -Database $Database -Sql $Sql -Extra $Extra
}

# 3a. Utilisateurs et bases (création si absents)
foreach ($b in $Bases) {
    $u = $b.User; $db = $b.Base; $p = $envs[$b.Var]
    $sql = @"
DO `$`$ BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '$u') THEN
    ALTER ROLE $u WITH LOGIN PASSWORD '$p';
  ELSE
    CREATE ROLE $u WITH LOGIN PASSWORD '$p';
  END IF;
END `$`$;
SELECT 'CREATE DATABASE $db OWNER $u' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = '$db')\gexec
ALTER DATABASE $db OWNER TO $u;
REVOKE ALL ON DATABASE $db FROM PUBLIC;
"@
    Invoke-Super 'postgres' $sql | Out-Null
}

# 3b. Contrôle de chaque base : le service doit pouvoir créer ses tables dans "public" et ne doit pas trouver
#     de tables appartenant à quelqu'un d'autre (reste d'anciens essais lancés avec l'utilisateur "postgres")
$aReinitialiser = @()
foreach ($b in $Bases) {
    $u = $b.User; $db = $b.Base
    # Réparation sans perte : le schéma public appartient au service (comme dans une base neuve)
    Invoke-Super $db "DO `$`$ BEGIN IF EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = 'public') THEN ALTER SCHEMA public OWNER TO $u; ELSE CREATE SCHEMA public AUTHORIZATION $u; END IF; END `$`$;" | Out-Null
    # SQL en ASCII uniquement (PowerShell 5.1 l'envoie à psql en ASCII) : les messages sont mis en forme ici
    $lignes = @(Invoke-Super $db @"
SELECT 'T', schemaname || '.' || tablename, tableowner
  FROM pg_tables WHERE schemaname NOT IN ('pg_catalog', 'information_schema') AND tableowner <> '$u'
UNION ALL
SELECT 'S', nspname, ''
  FROM pg_namespace WHERE nspname NOT IN ('public', 'information_schema') AND nspname NOT LIKE 'pg\_%';
"@ @('-t', '-A', '-F', '|') | Where-Object { "$_".Trim() -ne '' })
    $constat = @($lignes | ForEach-Object {
        $type, $nom, $proprietaire = "$_" -split '\|', 3
        if ($type -eq 'T') { "table $nom (propriétaire : $proprietaire)" } else { "schéma inattendu « $nom »" }
    })
    if ($constat.Count -gt 0) {
        $aReinitialiser += @{ Base = $db; User = $u; Constat = $constat }
    }
}

if ($aReinitialiser.Count -gt 0) {
    Write-Host "`nCes bases existaient déjà et contiennent des restes d'anciens essais : Flyway ne pourra pas les migrer." -ForegroundColor Yellow
    foreach ($r in $aReinitialiser) {
        Write-Host "  $($r.Base) :" -ForegroundColor Yellow
        $r.Constat | Select-Object -First 8 | ForEach-Object { Write-Host "      - $_" }
        if ($r.Constat.Count -gt 8) { Write-Host "      - ... ($($r.Constat.Count) au total)" }
    }
    if (-not $Reinitialiser) {
        Write-Host "`nSolution : relancer avec -Reinitialiser pour supprimer puis recréer CES bases seulement" -ForegroundColor Yellow
        Write-Host "(leurs anciennes données de test seront perdues ; les autres bases ne sont pas touchées) :"
        Write-Host "  powershell -ExecutionPolicy Bypass -File infra\local\setup-local.ps1 -Reinitialiser"
        throw "Préparation interrompue : bases à réinitialiser ($(($aReinitialiser | ForEach-Object { $_.Base }) -join ', '))"
    }
    $noms = ($aReinitialiser | ForEach-Object { $_.Base }) -join ', '
    $reponse = Read-Host "`nSUPPRIMER DÉFINITIVEMENT $noms et toutes leurs données ? Tapez OUI pour confirmer"
    if ("$reponse".Trim() -ne 'OUI') { throw "Annulé : aucune base supprimée (réponse attendue : OUI)." }   # oui / OUI acceptés
    foreach ($r in $aReinitialiser) {
        $sql = @"
DROP DATABASE $($r.Base) WITH (FORCE);
CREATE DATABASE $($r.Base) OWNER $($r.User);
REVOKE ALL ON DATABASE $($r.Base) FROM PUBLIC;
"@
        Invoke-Super 'postgres' $sql | Out-Null
        Write-Ok "$($r.Base) supprimée puis recréée (vide)"
    }
} elseif ($Reinitialiser) {
    Write-Host "        -Reinitialiser : rien à faire, aucune base ne contient de restes d'anciens essais."
}

# 3c. Contrôle final, avec l'utilisateur de chaque service : connexion et droit de créer ses tables
foreach ($b in $Bases) {
    $u = $b.User; $db = $b.Base; $p = $envs[$b.Var]
    $droit = "$(Invoke-Psql -Psql $psql -PgHost $PgHost -PgPort $PgPort -User $u -Password $p -Database $db -Extra @('-t', '-A') -Sql "SELECT has_schema_privilege('public', 'CREATE');")".Trim()
    if ($droit -ne 't') { throw "L'utilisateur $u ne peut pas créer de tables dans $db (schéma public)" }
    Write-Ok "base $db, utilisateur $u (connexion et droits vérifiés)"
}

Write-Etape "4. Dossiers de travail"
foreach ($d in @($Logs, (Join-Path $Donnees 'kyc'), (Join-Path $Donnees 'kafka'))) {
    New-Item -ItemType Directory -Force -Path $d | Out-Null
}
Write-Ok "infra\local\logs et infra\local\data (hors Git)"

Write-Host "`nPréparation terminée. Étape suivante : powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1" -ForegroundColor Green
