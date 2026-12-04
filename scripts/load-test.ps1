# Starts the local stack with four workers, then measures a workflow batch.
param(
  [int]$Workflows = 100,
  [int]$Activities = 3
)

docker compose up -d --build --force-recreate engine
docker compose up -d --build --force-recreate --scale worker=4 worker
docker compose run --rm -e ENGINE_HOST=engine engine client load $Workflows $Activities
