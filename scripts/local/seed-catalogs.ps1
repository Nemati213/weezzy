$ErrorActionPreference = 'Stop'

$container = if ($env:POSTGRES_CONTAINER) { $env:POSTGRES_CONTAINER } else { 'weezzy-postgres' }
$database = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { 'weezzy' }
$user = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { 'weezzy' }
$sql = Join-Path $PSScriptRoot 'seed-catalogs.sql'
$OutputEncoding = New-Object System.Text.UTF8Encoding $false

Get-Content -Raw -Encoding UTF8 $sql |
    docker exec -i $container psql -v ON_ERROR_STOP=1 -U $user -d $database
if ($LASTEXITCODE -ne 0) { throw "psql exited with code $LASTEXITCODE" }
