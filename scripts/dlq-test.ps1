# Forces worker failures so activities exercise retry backoff and eventually enter the DLQ.
param(
  [int]$Workflows = 5,
  [int]$Activities = 2
)

docker compose up -d --build postgres engine
$env:FAIL_PERCENT = "100"
docker compose up -d --force-recreate --scale worker=1 worker
docker compose run --rm -e ENGINE_HOST=engine engine client start $Workflows $Activities
Start-Sleep -Seconds 12
docker compose run --rm -e ENGINE_HOST=engine engine client stats
docker compose exec -T postgres psql -U temporal -d temporal -c "SELECT activity_id, attempt, round(EXTRACT(EPOCH FROM (leased_at - lag(leased_at) OVER (PARTITION BY activity_id ORDER BY attempt)))::numeric, 3) AS seconds_since_previous_attempt FROM activity_attempt_events ORDER BY activity_id, attempt LIMIT 20;"
