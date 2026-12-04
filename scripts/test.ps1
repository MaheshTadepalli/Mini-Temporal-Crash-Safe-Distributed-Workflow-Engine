# Stop runtime services so their scheduler or workers cannot race the isolated integration tests.
docker compose stop worker engine
if ($LASTEXITCODE -ne 0) { throw "Could not stop runtime services before tests" }
try {
  docker compose --profile test run --rm tests
  if ($LASTEXITCODE -ne 0) { throw "Maven verification failed" }
} finally {
  docker compose up -d --scale worker=4 engine worker
}
