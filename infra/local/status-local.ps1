<#
.SYNOPSIS
    Affiche l'état de la plateforme locale : Kafka, Redis et chaque service (prêt ou non).
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\status-local.ps1
#>
. (Join-Path $PSScriptRoot '_commun.ps1')

$etat = { param($ok) if ($ok) { 'OK' } else { '--' } }
Write-Host ("{0,-25} {1,-6} {2}" -f 'Composant', 'Port', 'État')
Write-Host ("{0,-25} {1,-6} {2}" -f 'kafka', 9092, (& $etat (Test-Port 9092)))
Write-Host ("{0,-25} {1,-6} {2}" -f 'redis', 6379, (& $etat (Test-Port 6379)))
foreach ($s in $Services) {
    if ($s.Nom -eq 'api-gateway') { $url = "http://localhost:$($s.Port)/healthz" }
    else { $url = "http://localhost:$($s.Port)/actuator/health/readiness" }
    $code = Get-HttpStatus $url
    if ($code -eq 200) { $texte = 'prêt' } elseif ($code -eq 0) { $texte = 'arrêté' } else { $texte = "pas prêt (HTTP $code)" }
    $couleur = if ($code -eq 200) { 'Green' } else { 'Red' }
    Write-Host ("{0,-25} {1,-6} {2}" -f $s.Nom, $s.Port, $texte) -ForegroundColor $couleur
}
