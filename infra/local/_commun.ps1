# Fonctions communes aux scripts du mode local (sans Docker). Chargé par les autres scripts, ne pas lancer seul.
$ErrorActionPreference = 'Stop'

$Racine      = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$Logs        = Join-Path $PSScriptRoot 'logs'
$Donnees     = Join-Path $PSScriptRoot 'data'
$FichierPids = Join-Path $PSScriptRoot 'pids.txt'

# Les 7 services, dans l'ordre de démarrage
$Services = @(
    @{ Nom = 'identity-service';        Port = 8081 },
    @{ Nom = 'core-banking-service';    Port = 8082 },
    @{ Nom = 'payment-service';         Port = 8083 },
    @{ Nom = 'notification-service';    Port = 8084 },
    @{ Nom = 'financial-coach-service'; Port = 8086 },
    @{ Nom = 'release-service';         Port = 8087 },
    @{ Nom = 'api-gateway';             Port = 8080 }
)

# Lit le .env de la racine (CLE=valeur). Les valeurs ne sont jamais affichées.
function Read-DotEnv {
    $fichier = Join-Path $Racine '.env'
    if (-not (Test-Path $fichier)) {
        throw "Fichier .env absent : copiez .env.example en .env (à la racine) et remplissez les mots de passe."
    }
    $vars = @{}
    foreach ($ligne in Get-Content $fichier -Encoding UTF8) {
        if ($ligne -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') {
            $vars[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
        }
    }
    $vars
}

function Assert-EnvVars {
    param([hashtable]$Vars, [string[]]$Noms)
    $manquants = @($Noms | Where-Object { -not $Vars[$_] })
    if ($manquants.Count -gt 0) {
        throw "Variables vides ou absentes dans .env : $($manquants -join ', ')"
    }
}

# psql.exe : dossier donné, sinon PATH, sinon emplacements habituels
function Find-Psql {
    param([string]$PgBin)
    if ($PgBin) {
        $p = Join-Path $PgBin 'psql.exe'
        if (Test-Path $p) { return $p }
        throw "psql.exe introuvable dans $PgBin"
    }
    $commande = Get-Command psql.exe -ErrorAction SilentlyContinue
    if ($commande) { return $commande.Source }
    $candidats = @('C:\pgsql\bin\psql.exe') + @(Get-ChildItem 'C:\Program Files\PostgreSQL\*\bin\psql.exe' -ErrorAction SilentlyContinue | ForEach-Object FullName)
    foreach ($p in $candidats) { if (Test-Path $p) { return $p } }
    throw "psql.exe introuvable : relancez avec -PgBin 'C:\chemin\vers\postgresql\bin'"
}

# Vrai si quelque chose écoute sur ce port
function Test-Port {
    param([int]$Port, [string]$HostName = '127.0.0.1')
    $client = New-Object Net.Sockets.TcpClient
    try {
        $essai = $client.BeginConnect($HostName, $Port, $null, $null)
        if (-not $essai.AsyncWaitHandle.WaitOne(500)) { return $false }
        $client.EndConnect($essai)
        return $true
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

# Code HTTP d'une URL (0 si injoignable)
function Get-HttpStatus {
    param([string]$Url)
    try {
        return [int](Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 3).StatusCode
    } catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
        return 0
    }
}

# Exécute du SQL avec psql (le mot de passe passe par PGPASSWORD, jamais par la ligne de commande)
function Invoke-Psql {
    param([string]$Psql, [string]$PgHost, [int]$PgPort, [string]$User, [string]$Password, [string]$Database,
          [string]$Sql, [string[]]$Extra = @())
    $ancien = $env:PGPASSWORD
    $env:PGPASSWORD = $Password
    # PowerShell 5.1 : sans cela, un simple NOTICE de psql sur stderr deviendrait une erreur bloquante
    $ErrorActionPreference = 'Continue'
    try {
        $sortie = $Sql | & $Psql -h $PgHost -p $PgPort -U $User -d $Database -X -q -v ON_ERROR_STOP=1 @Extra 2>&1
        if ($LASTEXITCODE -ne 0) { throw "psql ($User@$Database) : $($sortie -join ' ')" }
        return $sortie
    } finally {
        $env:PGPASSWORD = $ancien
    }
}

function Write-Ok([string]$Texte)    { Write-Host "[OK]    $Texte" -ForegroundColor Green }
function Write-Etape([string]$Texte) { Write-Host "`n== $Texte" -ForegroundColor Cyan }
