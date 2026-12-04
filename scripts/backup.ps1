param(
  [string]$Output = "mini-temporal-$(Get-Date -Format 'yyyyMMdd-HHmmss').dump"
)

# Ask PostgreSQL to write a binary custom-format dump inside its own container, then copy bytes safely.
$containerPath = "/tmp/mini-temporal-backup-$([guid]::NewGuid().ToString('N')).dump"
$postgresContainer = docker compose ps -q postgres
if ($LASTEXITCODE -ne 0 -or !$postgresContainer) { throw "PostgreSQL container was not found" }
try {
  docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -f "$1"' sh $containerPath
  if ($LASTEXITCODE -ne 0) { throw "pg_dump failed; backup was not completed" }
  docker cp "${postgresContainer}:$containerPath" $Output
  if ($LASTEXITCODE -ne 0) { throw "Could not copy the database backup to $Output" }
  Write-Output "Backup written to $Output"
} finally {
  docker compose exec -T postgres rm -f $containerPath | Out-Null
}
