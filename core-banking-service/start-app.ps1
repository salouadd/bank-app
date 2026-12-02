# Script pour démarrer PostgreSQL et l'application Core Banking
$ErrorActionPreference = "Stop"

# 1. Vérifier si PostgreSQL tourne déjà
$tcp = Test-NetConnection -ComputerName 127.0.0.1 -Port 5432 -InformationLevel Quiet
if (-not $tcp) {
    Write-Host "[1/3] Nettoyage et démarrage de PostgreSQL..."
    Remove-Item "$env:LOCALAPPDATA\CoreBanking\postgres-data\postmaster.pid" -Force -ErrorAction SilentlyContinue
    $pg = Start-Process -FilePath "$env:LOCALAPPDATA\Programs\PostgreSQL\17.11\pgsql\bin\postgres.exe" `
        -ArgumentList "-D `"$env:LOCALAPPDATA\CoreBanking\postgres-data`" -h 127.0.0.1 -p 5432" `
        -PassThru
    Start-Sleep -Seconds 2
} else {
    Write-Host "[1/3] PostgreSQL tourne déjà sur le port 5432."
}

# 2. Configurer les variables d'environnement requises
Write-Host "[2/3] Configuration des variables d'environnement..."
$env:BANKING_ADMIN_PASSWORD = "admin"
$env:BANKING_OPERATOR_PASSWORD = "operator"
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/core_banking"
$env:SPRING_DATASOURCE_USERNAME = "banking"
$env:SPRING_DATASOURCE_PASSWORD = "banking"

# 3. Lancer Spring Boot
Write-Host "[3/3] Démarrage de CoreBankingApplication (Spring Boot)..."
mvn spring-boot:run
