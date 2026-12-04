<#
.SYNOPSIS
    Arrête tout ce que start-local.ps1 a lancé (les 6 services, Kafka et Redis). Les données restent
    (bases PostgreSQL, infra\local\data\). PostgreSQL lui-même n'est pas arrêté.
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\stop-local.ps1
#>
. (Join-Path $PSScriptRoot '_commun.ps1')
$ErrorActionPreference = 'Continue'

if (Test-Path $FichierPids) {
    # Ordre inverse du démarrage : le gateway d'abord, Kafka en dernier
    $lignes = @(Get-Content $FichierPids | Where-Object { $_ -match '^\S+ \d+$' })
    [array]::Reverse($lignes)
    foreach ($ligne in $lignes) {
        $nom, $id = $ligne -split ' '
        if (Get-Process -Id $id -ErrorAction SilentlyContinue) {
            # /T : arrête aussi les processus enfants (Kafka est lancé par un .bat qui démarre java)
            taskkill.exe /PID $id /T /F 2>&1 | Out-Null
            Write-Ok "$nom arrêté"
        } else {
            Write-Host "        $nom : déjà arrêté"
        }
    }
    Remove-Item $FichierPids -Force
} else {
    Write-Host "Aucun service lancé par start-local.ps1 (fichier infra\local\pids.txt absent)."
}

Start-Sleep -Seconds 1
$encore = @($Services | Where-Object { Test-Port $_.Port })
if (Test-Port 9092) { $encore += @{ Nom = 'kafka'; Port = 9092 } }
if (Test-Port 6379) { $encore += @{ Nom = 'redis'; Port = 6379 } }
if ($encore.Count -gt 0) {
    Write-Host "`nPorts encore occupés (processus lancés autrement ?) : $(($encore | ForEach-Object { "$($_.Nom) ($($_.Port))" }) -join ', ')" -ForegroundColor Yellow
    Write-Host "Pour trouver le processus : netstat -ano | findstr :<port>   puis   taskkill /PID <pid> /F"
}
