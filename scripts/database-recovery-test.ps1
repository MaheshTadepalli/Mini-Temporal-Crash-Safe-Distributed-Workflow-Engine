param(
  [int]$Workflows = 5,
  [int]$Activities = 2,
  [int]$DatabaseDownSeconds = 5
)

# Start work, interrupt PostgreSQL briefly, restore it, and wait for the same batch to finish.
docker compose up -d --build engine
docker compose up -d --scale worker=4 worker
$started = docker compose run --rm -e ENGINE_HOST=engine engine client start $Workflows $Activities | ConvertFrom-Json
docker compose stop postgres
Start-Sleep -Seconds $DatabaseDownSeconds
docker compose up -d postgres

$deadline = (Get-Date).AddSeconds(45)
do {
  try {
    docker compose run --rm -e ENGINE_HOST=engine engine client stats | Out-Null
    if ($LASTEXITCODE -eq 0) { break }
  } catch { }
  Start-Sleep -Seconds 1
} while ((Get-Date) -lt $deadline)
if ((Get-Date) -ge $deadline) { throw "Engine did not reconnect to PostgreSQL within 45 seconds" }

docker compose run --rm -e ENGINE_HOST=engine engine client wait $started.target_completed
docker compose run --rm -e ENGINE_HOST=engine engine client stats
