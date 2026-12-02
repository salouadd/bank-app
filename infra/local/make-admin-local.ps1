<#
.SYNOPSIS
    Donne le rôle ADMIN à un utilisateur DÉJÀ inscrit (équivalent local de infra/make-admin.sh).
.DESCRIPTION
    Se connecte à identity_db avec l'utilisateur "identity" (mot de passe IDENTITY_DB_PASSWORD du .env).
    Ensuite, l'utilisateur doit se RECONNECTER : le rôle est lu à la connexion.
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\make-admin-local.ps1 -Email admin@example.com
#>
param(
    [Parameter(Mandatory = $true)][string]$Email,
    [string]$PgHost = 'localhost',
    [int]$PgPort = 5432,
    [string]$PgBin
)
. (Join-Path $PSScriptRoot '_commun.ps1')

$envs = Read-DotEnv
Assert-EnvVars $envs @('IDENTITY_DB_PASSWORD')
$psql = Find-Psql $PgBin

# :'email' est échappé par psql : pas d'injection SQL possible via l'argument
$sortie = Invoke-Psql -Psql $psql -PgHost $PgHost -PgPort $PgPort -User 'identity' -Password $envs['IDENTITY_DB_PASSWORD'] `
    -Database 'identity_db' -Extra @('-t', '-A', '-v', "email=$Email") `
    -Sql "UPDATE users SET role = 'ROLE_ADMIN', updated_at = now() WHERE email = lower(trim(:'email')) RETURNING email;"

if (@($sortie | Where-Object { "$_".Trim() -ne '' }).Count -gt 0) {
    Write-Ok "$Email est ADMIN. Reconnectez-vous pour obtenir un JWT avec ce rôle."
} else {
    Write-Host "[ECHEC] Aucun utilisateur inscrit avec l'e-mail $Email" -ForegroundColor Red
    exit 1
}
