# Starts workflows, stops workers mid-run, restarts them, and records eventual completion time.
param(
  [int]$Workflows = 40,
  [int]$Activities = 3
)

docker compose up -d --build postgres engine
docker compose up -d --scale worker=2 worker
$started = docker compose run --rm -e ENGINE_HOST=engine engine client start $Workflows $Activities | ConvertFrom-Json
Start-Sleep -Seconds 1
docker compose stop worker
$crashStart = Get-Date
docker compose up -d --scale worker=2 worker
docker compose run --rm -e ENGINE_HOST=engine engine client wait $started.target_completed | Out-Host
$recoveryMs = [int]((Get-Date) - $crashStart).TotalMilliseconds
$stats = docker compose run --rm -e ENGINE_HOST=engine engine client stats
Write-Output (@{ crash_recovery_observed_ms = $recoveryMs; stats = ($stats | ConvertFrom-Json) } | ConvertTo-Json -Depth 8)
