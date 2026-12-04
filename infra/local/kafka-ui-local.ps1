<#
.SYNOPSIS
    Démarre Kafbat UI (interface web de Kafka) sur http://localhost:8090, branché sur le Kafka local.

.DESCRIPTION
    Outil de développement uniquement : on y voit les topics (user.registered, payment.completed...), leurs
    messages, et le groupe de consommateurs "notification-service" avec son retard.
    Même outil que le service "kafka-ui" de notification-service/docker-compose.yml, mais lancé en .jar.
    Écoute seulement sur 127.0.0.1, sans authentification : à ne jamais exposer sur le réseau.
    Prérequis : Kafka lancé (start-local.ps1) et le jar dans -KafkaUiHome (api-vX.jar de
    https://github.com/kafbat/kafka-ui/releases, renommé kafka-ui.jar). La version 1.5 exige Java 25 : JRE
    portable Temurin 25 décompressé dans <KafkaUiHome>\jre (le Java 21 des services n'est pas touché).
    Arrêt : stop-local.ps1 (le processus est noté dans pids.txt).

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\kafka-ui-local.ps1
#>
param(
    [string]$KafkaUiHome = 'C:\kafka-ui',
    [int]$Port = 8090
)
. (Join-Path $PSScriptRoot '_commun.ps1')

$jar = Join-Path $KafkaUiHome 'kafka-ui.jar'
if (-not (Test-Path $jar)) { throw "Kafbat UI introuvable : $jar (voir infra\local\README.md)" }
if (-not (Test-Port 9092)) { throw "Kafka ne répond pas sur 9092 : lancez d'abord infra\local\start-local.ps1" }
if (Test-Port $Port) { Write-Ok "Kafbat UI tourne déjà : http://localhost:$Port"; return }
# Kafbat UI 1.5+ exige Java 25 : on prend le JRE portable posé à côté du jar, sinon le java du PATH
$javaUi = Join-Path $KafkaUiHome 'jre\bin\java.exe'
if (-not (Test-Path $javaUi)) { $javaUi = 'java' }
New-Item -ItemType Directory -Force -Path $Logs | Out-Null

Write-Etape "Kafbat UI"
$vars = @{
    SERVER_ADDRESS                     = '127.0.0.1'
    SERVER_PORT                        = "$Port"
    KAFKA_CLUSTERS_0_NAME              = 'tadbir-local'
    KAFKA_CLUSTERS_0_BOOTSTRAPSERVERS  = '127.0.0.1:9092'
    DYNAMIC_CONFIG_ENABLED             = 'false'
}
$sauvegarde = @{}
foreach ($k in $vars.Keys) {
    $sauvegarde[$k] = [Environment]::GetEnvironmentVariable($k, 'Process')
    [Environment]::SetEnvironmentVariable($k, $vars[$k], 'Process')
}
try {
    $p = Start-Process -FilePath $javaUi -ArgumentList @('-jar', "`"$jar`"") -WorkingDirectory $KafkaUiHome -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $Logs 'kafka-ui.log') -RedirectStandardError (Join-Path $Logs 'kafka-ui.err.log')
} finally {
    foreach ($k in $vars.Keys) { [Environment]::SetEnvironmentVariable($k, $sauvegarde[$k], 'Process') }
}
Add-Content -Path $FichierPids -Value "kafka-ui $($p.Id)"

$fin = (Get-Date).AddSeconds(90)
while (-not (Test-Port $Port) -and (Get-Date) -lt $fin -and -not $p.HasExited) { Start-Sleep -Seconds 2 }
if (-not (Test-Port $Port)) {
    Get-Content (Join-Path $Logs 'kafka-ui.log') -Tail 25 -ErrorAction SilentlyContinue | Out-Host
    throw "Kafbat UI n'a pas démarré (journal : infra\local\logs\kafka-ui.log)"
}
Write-Ok "Kafbat UI prête : http://localhost:$Port"
