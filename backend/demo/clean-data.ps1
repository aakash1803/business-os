<#
Deletes all the data in the LOCAL database, leaving it empty apart from your sign-in.
LOCAL ONLY: works on the Docker container from infrastructure/docker-compose.yml, on this
machine's Docker, and nowhere else.

    .\clean-data.ps1          asks before deleting
    .\clean-data.ps1 -Force   does not ask
#>
param(
    [switch]$Force
)
$ErrorActionPreference = 'Stop'
# Fixed on purpose: there is no way to point this at another database.
$Container = 'business-os-postgres'
$Database = 'business_os'
$User = 'business_os'

# Docker itself can be pointed at a remote machine, so check that it is this one.
$endpoint = if ($env:DOCKER_HOST) { $env:DOCKER_HOST } else { docker context inspect --format '{{.Endpoints.docker.Host}}' }
if ($endpoint -notmatch '^(npipe|unix):') {
    throw "Refused: Docker is pointing at '$endpoint', not this machine. This is for local use only."
}

if ((docker ps --format '{{.Names}}') -notcontains $Container) {
    throw "The database container '$Container' is not running. Start it: docker compose up -d (in infrastructure/)."
}

if (-not $Force) {
    Write-Host "This DELETES every business, lead, task and payment in your local '$Database' database. There is no undo." -ForegroundColor Yellow
    if ((Read-Host 'Type DELETE to continue') -cne 'DELETE') {
        Write-Host 'Nothing was changed.'
        exit 1
    }
}

docker cp (Join-Path $PSScriptRoot 'clean-data.sql') "${Container}:/tmp/clean-data.sql" | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not copy the script; your data is unchanged.' }
docker exec -e "PGOPTIONS=-c demo.environment=local" $Container `
    psql -U $User -d $Database -q -v ON_ERROR_STOP=1 -1 -f /tmp/clean-data.sql
if ($LASTEXITCODE -ne 0) { throw 'The script failed; your data is unchanged.' }

Write-Host 'All data deleted. Sign in again to set up your business.' -ForegroundColor Green
