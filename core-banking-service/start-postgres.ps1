# Script pour démarrer PostgreSQL pour IntelliJ ou l'application
$tcp = Test-NetConnection -ComputerName 127.0.0.1 -Port 5432 -InformationLevel Quiet
if (-not $tcp) {
    Write-Host "Démarrage de PostgreSQL sur le port 5432..."
    Remove-Item "$env:LOCALAPPDATA\CoreBanking\postgres-data\postmaster.pid" -Force -ErrorAction SilentlyContinue
    Start-Process -FilePath "$env:LOCALAPPDATA\Programs\PostgreSQL\17.11\pgsql\bin\postgres.exe" `
        -ArgumentList "-D `"$env:LOCALAPPDATA\CoreBanking\postgres-data`" -h 127.0.0.1 -p 5432" `
        -WindowStyle Hidden
    Start-Sleep -Seconds 2
    Write-Host "PostgreSQL est prêt sur 127.0.0.1:5432."
} else {
    Write-Host "PostgreSQL tourne déjà sur 127.0.0.1:5432."
}
