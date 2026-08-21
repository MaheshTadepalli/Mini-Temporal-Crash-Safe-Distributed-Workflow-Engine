param(
  [int]$Workflows = 100,
  [int]$Activities = 3
)

docker compose up -d --build postgres engine
docker compose up -d --scale worker=4 worker
docker compose run --rm -e ENGINE_HOST=engine engine client load $Workflows $Activities
