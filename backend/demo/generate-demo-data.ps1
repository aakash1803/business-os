<#
Replaces everything in the LOCAL database with a demo business.
LOCAL ONLY: works on the Docker container from infrastructure/docker-compose.yml, on this
machine's Docker, and nowhere else.

    .\generate-demo-data.ps1                          asks before deleting
    .\generate-demo-data.ps1 -OwnerEmail you@x.com    chooses which sign-in owns the demo
    .\generate-demo-data.ps1 -Force                   does not ask
#>
param(
    [string]$OwnerEmail = '',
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
    throw "Refused: Docker is pointing at '$endpoint', not this machine. Demo data is for local use only."
}

if ((docker ps --format '{{.Names}}') -notcontains $Container) {
    throw "The database container '$Container' is not running. Start it: docker compose up -d (in infrastructure/)."
}

if (-not $Force) {
    Write-Host "This DELETES every business, lead, task and payment in your local '$Database' database." -ForegroundColor Yellow
    if ((Read-Host 'Type DELETE to continue') -cne 'DELETE') {
        Write-Host 'Nothing was changed.'
        exit 1
    }
}

# A copy of what is there now, outside the repository.
$folder = Join-Path $HOME '.business-os\backups'
New-Item -ItemType Directory -Force $folder | Out-Null
$backup = Join-Path $folder ("before-demo-{0}.dump" -f (Get-Date -Format 'yyyyMMdd-HHmmss'))
docker exec $Container pg_dump -U $User -Fc -f /tmp/before-demo.dump $Database
if ($LASTEXITCODE -ne 0) { throw 'Backup failed; nothing was changed.' }
docker cp "${Container}:/tmp/before-demo.dump" $backup | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Backup failed; nothing was changed.' }
Write-Host "Backup saved to $backup"

docker cp (Join-Path $PSScriptRoot 'demo-data.sql') "${Container}:/tmp/demo-data.sql" | Out-Null
docker exec -e "PGOPTIONS=-c demo.environment=local -c demo.owner_email=$OwnerEmail" $Container `
    psql -U $User -d $Database -q -v ON_ERROR_STOP=1 -1 -f /tmp/demo-data.sql
if ($LASTEXITCODE -ne 0) { throw 'The script failed; your data is unchanged.' }

Write-Host 'Demo data created. Refresh the app and open "BrightReach Media (Demo)".' -ForegroundColor Green
Write-Host "To go back:  docker cp `"$backup`" ${Container}:/tmp/restore.dump; docker exec $Container pg_restore -U $User -d $Database --clean --if-exists /tmp/restore.dump"
