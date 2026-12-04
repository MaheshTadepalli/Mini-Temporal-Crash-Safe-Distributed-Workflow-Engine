param(
  [Parameter(Mandatory = $true)]
  [string]$Backup
)

# Restore into a throwaway database so a recovery drill cannot overwrite the live database.
$backupPath = (Resolve-Path -LiteralPath $Backup).Path
$containerId = docker compose ps -q postgres
if ($LASTEXITCODE -ne 0 -or !$containerId) { throw "PostgreSQL container was not found" }
$drillDb = "restore_drill_$([guid]::NewGuid().ToString('N').Substring(0, 16))"
$containerFile = "mini-temporal-restore-$([guid]::NewGuid().ToString('N')).dump"
$created = $false
try {
  docker cp $backupPath "${containerId}:/tmp/$containerFile"
  if ($LASTEXITCODE -ne 0) { throw "Could not copy backup into PostgreSQL container" }
  docker compose exec -T postgres sh -c 'createdb -U "$POSTGRES_USER" "$1"' sh $drillDb
  if ($LASTEXITCODE -ne 0) { throw "Could not create temporary restore database" }
  $created = $true
  docker compose exec -T postgres sh -c 'pg_restore -U "$POSTGRES_USER" -d "$1" --no-owner --exit-on-error "/tmp/$2"' sh $drillDb $containerFile
  if ($LASTEXITCODE -ne 0) { throw "pg_restore failed" }
  $schemaQuery = "SELECT to_regclass('public.workflows') IS NOT NULL AND to_regclass('public.workflow_events') IS NOT NULL AND to_regclass('public.activities') IS NOT NULL"
  $queryBase64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($schemaQuery))
  $schemaCheck = docker compose exec -T postgres sh -c 'printf ''%s'' "$2" | base64 -d | psql -U "$POSTGRES_USER" -d "$1" -At' sh $drillDb $queryBase64
  if ($LASTEXITCODE -ne 0 -or ($schemaCheck | Out-String).Trim() -ne "t") {
    throw "Restored database did not contain the required Mini-Temporal tables"
  }
  Write-Output "Restore drill succeeded for $backupPath into temporary database $drillDb"
} finally {
  if ($created) {
    docker compose exec -T postgres sh -c 'dropdb -U "$POSTGRES_USER" --if-exists "$1"' sh $drillDb | Out-Null
  }
  docker compose exec -T postgres rm -f "/tmp/$containerFile" | Out-Null
}
