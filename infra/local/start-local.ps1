<#
.SYNOPSIS
    Démarre toute la plateforme NeoBank SANS Docker : Kafka puis les 6 services, sur cette machine.

.DESCRIPTION
    Équivalent local de "docker compose up" (mêmes variables que docker-compose.yml, mais "localhost" à la place
    des noms de conteneurs). Prérequis : setup-local.ps1 déjà lancé une fois, PostgreSQL démarré, Kafka décompressé.

    1. Kafka (KRaft, sans ZooKeeper) depuis -KafkaHome ; formaté au premier lancement ; ignoré s'il tourne déjà.
    2. Construction des 6 jars (./mvnw package -DskipTests) ; -SkipBuild pour réutiliser les jars existants.
    3. Démarrage dans l'ordre, chacun attendu jusqu'à "prêt" (/actuator/health/readiness, /healthz pour le gateway) :
       Identity -> Core Banking -> Payments, Notification, Coach -> gateway.
    Chaque service tourne en arrière-plan ; journaux dans infra\local\logs\<service>.log.
    Redis (limite de débit du gateway) depuis -RedisHome s'il y est installé : le gateway tourne alors avec
    RATE_LIMIT_ENABLED=true comme sous Docker. Sans Redis (ou avec -NoRedis), RATE_LIMIT_ENABLED=false.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File infra\local\start-local.ps1 -SkipBuild -KafkaHome D:\outils\kafka
#>
param(
    [string]$KafkaHome = 'C:\kafka',
    [switch]$SkipBuild,
    [switch]$NoKafka,           # pour un essai sans Kafka : tout marche sauf les notifications
    [string]$RedisHome = 'C:\redis',
    [switch]$NoRedis,           # sans Redis : pas de limite de débit dans le gateway
    [string]$PgHost = 'localhost',
    [int]$PgPort = 5432,
    [int]$TimeoutSecondes = 180
)
. (Join-Path $PSScriptRoot '_commun.ps1')

$envs = Read-DotEnv
Assert-EnvVars $envs @('IDENTITY_DB_PASSWORD', 'BANKING_DB_PASSWORD', 'PAYMENTS_DB_PASSWORD', 'NOTIF_DB_PASSWORD',
    'COACH_DB_PASSWORD', 'BANKING_ADMIN_PASSWORD', 'BANKING_OPERATOR_PASSWORD', 'PAYMENT_SERVICE_PASSWORD')
New-Item -ItemType Directory -Force -Path $Logs, (Join-Path $Donnees 'kyc'), (Join-Path $Donnees 'kafka') | Out-Null

# ------------------------------------------------------------------ vérifications de départ
Write-Etape "Vérifications"
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw "java introuvable : installez un JDK 21 (Temurin)." }
$clePrivee = Join-Path $Racine 'infra\keys\jwt-private.pem'
if (-not (Test-Path $clePrivee)) { throw "Clés JWT absentes : lancez d'abord infra\local\setup-local.ps1" }
if (-not (Test-Port $PgPort $PgHost)) { throw "PostgreSQL ne répond pas sur ${PgHost}:$PgPort : démarrez-le (C:\pgsql\bin\pg_ctl -D C:\pgsql\data start)." }
$occupes = @($Services | Where-Object { Test-Port $_.Port })
if ($occupes.Count -gt 0) {
    throw "Ports déjà occupés : $(($occupes | ForEach-Object { "$($_.Nom) ($($_.Port))" }) -join ', '). Plateforme déjà lancée ? -> infra\local\stop-local.ps1"
}
Write-Ok "Java, clés JWT, PostgreSQL, ports libres"

# ------------------------------------------------------------------ démarrage d'un processus en arrière-plan
function Start-EnFond {
    param([string]$Nom, [string]$Fichier, [string[]]$Arguments, [string]$Dossier, [hashtable]$Vars = @{})
    # Les variables ne sont posées que le temps du lancement : chaque service ne reçoit que les siennes
    $sauvegarde = @{}
    foreach ($k in $Vars.Keys) {
        $sauvegarde[$k] = [Environment]::GetEnvironmentVariable($k, 'Process')
        [Environment]::SetEnvironmentVariable($k, [string]$Vars[$k], 'Process')
    }
    try {
        $p = Start-Process -FilePath $Fichier -ArgumentList $Arguments -WorkingDirectory $Dossier -WindowStyle Hidden -PassThru `
            -RedirectStandardOutput (Join-Path $Logs "$Nom.log") -RedirectStandardError (Join-Path $Logs "$Nom.err.log")
    } finally {
        foreach ($k in $Vars.Keys) { [Environment]::SetEnvironmentVariable($k, $sauvegarde[$k], 'Process') }
    }
    Add-Content -Path $FichierPids -Value "$Nom $($p.Id)"
    $p
}

# Attend qu'une URL réponde 200 ; s'arrête tout de suite si le processus meurt
function Wait-Pret {
    param([string]$Nom, [string]$Url, $Processus)
    $fin = (Get-Date).AddSeconds($TimeoutSecondes)
    while ((Get-Date) -lt $fin) {
        if ($Processus.HasExited) { break }
        if ((Get-HttpStatus $Url) -eq 200) { Write-Ok "$Nom prêt"; return }
        Start-Sleep -Seconds 2
    }
    Write-Host "[ECHEC] $Nom n'est pas prêt ($Url). Dernières lignes de infra\local\logs\$Nom.log :" -ForegroundColor Red
    Get-Content (Join-Path $Logs "$Nom.log") -Tail 25 -ErrorAction SilentlyContinue | Out-Host
    Get-Content (Join-Path $Logs "$Nom.err.log") -Tail 10 -ErrorAction SilentlyContinue | Out-Host
    throw "Démarrage interrompu ($Nom). Les services déjà lancés tournent encore : infra\local\stop-local.ps1"
}

# ------------------------------------------------------------------ 1. Kafka
$kafka = '127.0.0.1:9092'
if ($NoKafka) {
    Write-Etape "Kafka : ignoré (-NoKafka) ; les notifications ne marcheront pas"
} elseif (Test-Port 9092) {
    Write-Etape "Kafka"
    Write-Ok "déjà lancé sur le port 9092"
} else {
    Write-Etape "Kafka ($KafkaHome)"
    if (-not (Test-Path (Join-Path $KafkaHome 'libs\kafka-clients-*.jar'))) {
        throw "Kafka introuvable dans $KafkaHome (pas de libs\kafka-clients-*.jar). Téléchargez le binaire (kafka_2.13-4.x.tgz) sur https://kafka.apache.org/downloads, décompressez-le en C:\kafka, ou passez -KafkaHome."
    }
    # Kafka est lancé directement avec java plutôt qu'avec bin\windows\*.bat : ces scripts échouent
    # ("La ligne entrée est trop longue") dès que le dossier de Kafka a un chemin un peu long.
    $classpath = Join-Path $KafkaHome 'libs\*'
    $log4jOutils = 'file:' + ((Join-Path $KafkaHome 'config\tools-log4j2.yaml') -replace '\\', '/')
    $log4jServeur = 'file:' + ((Join-Path $KafkaHome 'config\log4j2.yaml') -replace '\\', '/')
    $dossierKafka = Join-Path $Donnees 'kafka'
    $conf = Join-Path $PSScriptRoot 'kafka-server.properties'
    # Même rôle que le service "kafka" du Compose : un seul nœud broker + contrôleur, sans ZooKeeper
    @(
        '# Généré par start-local.ps1 : ne pas modifier à la main',
        'process.roles=broker,controller',
        'node.id=1',
        'controller.quorum.voters=1@127.0.0.1:9093',
        'listeners=PLAINTEXT://127.0.0.1:9092,CONTROLLER://127.0.0.1:9093',
        'advertised.listeners=PLAINTEXT://127.0.0.1:9092',
        'controller.listener.names=CONTROLLER',
        'listener.security.protocol.map=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT',
        'inter.broker.listener.name=PLAINTEXT',
        "log.dirs=$($dossierKafka -replace '\\', '/')",
        'num.partitions=1',
        'offsets.topic.replication.factor=1',
        'transaction.state.log.replication.factor=1',
        'transaction.state.log.min.isr=1',
        'group.initial.rebalance.delay.ms=0',
        'auto.create.topics.enable=true'
    ) | Set-Content -Path $conf -Encoding ASCII

    if (-not (Test-Path (Join-Path $dossierKafka 'meta.properties'))) {
        # Premier lancement : formatage du stockage KRaft
        $ErrorActionPreference = 'Continue'
        $idCluster = "$(& java "-Dlog4j2.configurationFile=$log4jOutils" -cp $classpath kafka.tools.StorageTool random-uuid 2>$null | Select-Object -Last 1)".Trim()
        $code = $LASTEXITCODE
        if ($code -eq 0 -and $idCluster) {
            & java "-Dlog4j2.configurationFile=$log4jOutils" -cp $classpath kafka.tools.StorageTool format -t $idCluster -c $conf 2>&1 | Out-Host
            $code = $LASTEXITCODE
        }
        $ErrorActionPreference = 'Stop'
        if ($code -ne 0 -or -not $idCluster) { throw "Formatage du stockage Kafka impossible (voir ci-dessus)" }
    }
    $pk = Start-EnFond -Nom 'kafka' -Fichier 'java' -Dossier $KafkaHome -Arguments @(
        '-Xms512M', '-Xmx1G', "-Dlog4j2.configurationFile=$log4jServeur",
        "-Dkafka.logs.dir=`"$(Join-Path $Logs 'kafka-interne')`"", '-cp', "`"$classpath`"", 'kafka.Kafka', "`"$conf`"")
    $fin = (Get-Date).AddSeconds(90)
    while (-not (Test-Port 9092) -and (Get-Date) -lt $fin -and -not $pk.HasExited) { Start-Sleep -Seconds 2 }
    if (-not (Test-Port 9092)) {
        Get-Content (Join-Path $Logs 'kafka.log') -Tail 25 -ErrorAction SilentlyContinue | Out-Host
        throw "Kafka n'a pas démarré (journal : infra\local\logs\kafka.log)"
    }
    Write-Ok "Kafka prêt sur $kafka"
}

# ------------------------------------------------------------------ 1 bis. Redis (limite de débit du gateway)
$redisServeur = Join-Path $RedisHome 'redis-server.exe'
$rateLimit = 'false'
if ($NoRedis) {
    Write-Etape "Redis : ignoré (-NoRedis) ; pas de limite de débit"
} elseif (Test-Port 6379) {
    Write-Etape "Redis"
    Write-Ok "Redis tourne déjà sur 127.0.0.1:6379"
    $rateLimit = 'true'
} elseif (-not (Test-Path $redisServeur)) {
    Write-Etape "Redis : absent de $RedisHome ; pas de limite de débit (voir infra\local\README.md)"
} else {
    Write-Etape "Redis ($RedisHome)"
    $dossierRedis = Join-Path $Donnees 'redis'
    New-Item -ItemType Directory -Force -Path $dossierRedis | Out-Null
    # Même rôle que le service "redis" du Compose : compteurs éphémères, joignable seulement depuis cette machine
    $confRedis = Join-Path $dossierRedis 'redis.conf'
    @(
        'bind 127.0.0.1',
        'port 6379',
        'protected-mode yes',
        'save ""',
        'appendonly no'
    ) | Set-Content -Path $confRedis -Encoding ASCII
    # Chemin relatif : ce Redis (compilé avec msys2) ne lit pas les chemins Windows absolus ; il tourne dans
    # son dossier de données, qui est aussi son répertoire de travail ("dir" par défaut)
    $pr = Start-EnFond -Nom 'redis' -Fichier $redisServeur -Dossier $dossierRedis -Arguments @('redis.conf')
    $fin = (Get-Date).AddSeconds(20)
    while (-not (Test-Port 6379) -and (Get-Date) -lt $fin -and -not $pr.HasExited) { Start-Sleep -Milliseconds 500 }
    if (-not (Test-Port 6379)) {
        Get-Content (Join-Path $Logs 'redis.log') -Tail 25 -ErrorAction SilentlyContinue | Out-Host
        throw "Redis n'a pas démarré (journal : infra\local\logs\redis.log)"
    }
    Write-Ok "Redis prêt sur 127.0.0.1:6379"
    $rateLimit = 'true'
}

# ------------------------------------------------------------------ 2. Construction
if ($SkipBuild) {
    Write-Etape "Construction : ignorée (-SkipBuild)"
} else {
    Write-Etape "Construction des 6 services (quelques minutes la première fois)"
    foreach ($s in $Services) {
        Push-Location (Join-Path $Racine $s.Nom)
        try {
            $ErrorActionPreference = 'Continue'
            & .\mvnw.cmd -q -B package -DskipTests 2>&1 | Out-File (Join-Path $Logs "build-$($s.Nom).log") -Encoding UTF8
            $code = $LASTEXITCODE
            $ErrorActionPreference = 'Stop'
            if ($code -ne 0) {
                Get-Content (Join-Path $Logs "build-$($s.Nom).log") -Tail 20 | Out-Host
                throw "Échec de la construction de $($s.Nom) (journal : infra\local\logs\build-$($s.Nom).log)"
            }
        } finally { Pop-Location }
        Write-Ok "$($s.Nom) construit"
    }
}

function Get-Jar([string]$Service) {
    $jar = Get-ChildItem (Join-Path $Racine "$Service\target") -Filter '*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch 'plain|sources|javadoc' } | Select-Object -First 1
    if (-not $jar) { throw "Aucun jar dans $Service\target : relancez sans -SkipBuild" }
    $jar.FullName
}

# ------------------------------------------------------------------ 3. Variables (équivalent local du Compose)
$jdbc = "jdbc:postgresql://${PgHost}:$PgPort"
$cle = { param($nom) 'file:' + ((Join-Path $Racine "infra\keys\$nom") -replace '\\', '/') }
$jwt = @{
    JWKS_URI     = 'http://localhost:8081/.well-known/jwks.json'
    JWT_ISSUER   = 'identity-service'
    JWT_AUDIENCE = 'neobank-api'
}
$groq = $envs['GROQ_API_KEY']
if (-not $groq) { $groq = 'mock-key-for-dev' }

$config = [ordered]@{
    'identity-service' = @{
        SPRING_PROFILES_ACTIVE             = 'local'
        SPRING_DATASOURCE_URL              = "$jdbc/identity_db"
        SPRING_DATASOURCE_USERNAME         = 'identity'
        SPRING_DATASOURCE_PASSWORD         = $envs['IDENTITY_DB_PASSWORD']
        IDENTITY_JWT_ISSUER                = 'identity-service'
        IDENTITY_JWT_AUDIENCE              = 'neobank-api'
        IDENTITY_JWT_ALLOW_EPHEMERAL_KEYS  = 'false'
        IDENTITY_JWT_PRIVATE_KEY_LOCATION  = (& $cle 'jwt-private.pem')
        IDENTITY_JWT_PUBLIC_KEY_LOCATION   = (& $cle 'jwt-public.pem')
        IDENTITY_KYC_STORAGE_PROVIDER      = 'local'
        IDENTITY_KYC_STORAGE_ROOT          = (Join-Path $Donnees 'kyc')
        SPRING_KAFKA_BOOTSTRAP_SERVERS     = $kafka
    }
    'core-banking-service' = $jwt + @{
        PORT                       = '8082'
        SPRING_DATASOURCE_URL      = "$jdbc/core_banking"
        SPRING_DATASOURCE_USERNAME = 'banking'
        SPRING_DATASOURCE_PASSWORD = $envs['BANKING_DB_PASSWORD']
        BANKING_ADMIN_PASSWORD     = $envs['BANKING_ADMIN_PASSWORD']
        BANKING_OPERATOR_PASSWORD  = $envs['BANKING_OPERATOR_PASSWORD']
        PAYMENT_SERVICE_PASSWORD   = $envs['PAYMENT_SERVICE_PASSWORD']
    }
    'payment-service' = $jwt + @{
        SPRING_PROFILES_ACTIVE         = 'prod'            # comme l'image Docker
        SERVER_PORT                    = '8083'
        SPRING_DATASOURCE_URL          = "$jdbc/payments"
        SPRING_DATASOURCE_USERNAME     = 'payments'
        SPRING_DATASOURCE_PASSWORD     = $envs['PAYMENTS_DB_PASSWORD']
        CORE_BANKING_URL               = 'http://localhost:8082'
        CORE_BANKING_SERVICE_PASSWORD  = $envs['PAYMENT_SERVICE_PASSWORD']
        SEPA_OUTGOING_ACCOUNT_NUMBER   = 'NEOBANK-SEPA-OUT'
        SPRING_KAFKA_BOOTSTRAP_SERVERS = $kafka
    }
    'notification-service' = $jwt + @{
        SERVER_PORT                = '8084'
        SPRING_DATASOURCE_URL      = "$jdbc/notification_db"
        SPRING_DATASOURCE_USERNAME = 'notif'
        SPRING_DATASOURCE_PASSWORD = $envs['NOTIF_DB_PASSWORD']
        KAFKA_BOOTSTRAP            = $kafka
    }
    'financial-coach-service' = $jwt + @{
        SERVER_PORT                           = '8086'
        SPRING_DATASOURCE_URL                 = "$jdbc/coach_db"
        SPRING_DATASOURCE_USERNAME            = 'coach'
        SPRING_DATASOURCE_PASSWORD            = $envs['COACH_DB_PASSWORD']
        SERVICES_TRANSACTION_SERVICE_BASE_URL = 'http://localhost:8082'
        GROQ_API_KEY                          = $groq
        SCA_PROVIDER_ENABLED                  = 'false'
    }
    'release-service' = $jwt + @{
        SERVER_PORT                   = '8087'
        SPRING_DATASOURCE_URL         = "$jdbc/release_db"
        SPRING_DATASOURCE_USERNAME    = 'release'
        SPRING_DATASOURCE_PASSWORD    = $envs['RELEASE_DB_PASSWORD']
        RELEASE_STORAGE_ROOT          = 'data'          # release-service/data (ignoré par git)
        RELEASE_TRUSTED_SIGNER_SHA256 = $(if ($envs['RELEASE_TRUSTED_SIGNER_SHA256']) { $envs['RELEASE_TRUSTED_SIGNER_SHA256'] } else { '' })
    }
    'api-gateway' = $jwt + @{
        SERVER_PORT                 = '8080'
        IDENTITY_SERVICE_URL        = 'http://localhost:8081'
        CORE_BANKING_SERVICE_URL    = 'http://localhost:8082'
        PAYMENT_SERVICE_URL         = 'http://localhost:8083'
        NOTIFICATION_SERVICE_URL    = 'http://localhost:8084'
        FINANCIAL_COACH_SERVICE_URL = 'http://localhost:8086'
        RELEASE_SERVICE_URL         = 'http://localhost:8087'
        RATE_LIMIT_ENABLED          = $rateLimit           # 'true' seulement si Redis répond
        REDIS_HOST                  = '127.0.0.1'
        REDIS_PORT                  = '6379'
        ADMIN_PATHS                 = '/api/accounts,/api/accounts/*/status,/api/accounts/*/deposit,/api/accounts/*/withdraw,/api/users/admin,/api/users/admin/**'
        CORS_ALLOWED_ORIGINS        = 'http://localhost:3000,http://localhost:5173'
    }
}

# ------------------------------------------------------------------ 4. Démarrage dans l'ordre
function Start-Neo([string]$Nom) {
    $s = $Services | Where-Object { $_.Nom -eq $Nom }
    $p = Start-EnFond -Nom $Nom -Fichier 'java' -Arguments @('-jar', "`"$(Get-Jar $Nom)`"") -Dossier (Join-Path $Racine $Nom) -Vars $config[$Nom]
    @{ Nom = $Nom; Processus = $p; Url = $(if ($Nom -eq 'api-gateway') { "http://localhost:$($s.Port)/healthz" } else { "http://localhost:$($s.Port)/actuator/health/readiness" }) }
}

Write-Etape "Démarrage des services"
foreach ($groupe in @(@('identity-service'), @('core-banking-service'),
                      @('payment-service', 'notification-service', 'financial-coach-service', 'release-service'), @('api-gateway'))) {
    $lances = @($groupe | ForEach-Object { Start-Neo $_ })     # un groupe démarre en parallèle
    foreach ($l in $lances) { Wait-Pret -Nom $l.Nom -Url $l.Url -Processus $l.Processus }
}

Write-Host "`nPlateforme démarrée : http://localhost:8080" -ForegroundColor Green
Write-Host "  Tests de fonctionnement : README2.md, section 5"
Write-Host "  Journaux                : infra\local\logs\<service>.log"
Write-Host "  État / arrêt            : infra\local\status-local.ps1  /  infra\local\stop-local.ps1"
