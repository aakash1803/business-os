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
    Write-Host "This DELETES every business, lead, task and payment in your local '$Database' database. There is no undo." -ForegroundColor Yellow
    if ((Read-Host 'Type DELETE to continue') -cne 'DELETE') {
        Write-Host 'Nothing was changed.'
        exit 1
    }
}

# The demo script takes the wipe from clean-data.sql, so there is one definition of "clean".
$clean = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'clean-data.sql'))
$demo = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'demo-data.sql'))
if (-not $demo.Contains('-- @clean-data')) { throw 'demo-data.sql has lost its @clean-data line; nothing was changed.' }
$combined = New-TemporaryFile
try {
    [IO.File]::WriteAllText($combined.FullName, $demo.Replace('-- @clean-data', $clean))
    docker cp $combined.FullName "${Container}:/tmp/demo-data.sql" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Could not copy the script; your data is unchanged.' }
}
finally {
    Remove-Item $combined.FullName
}
docker exec -e "PGOPTIONS=-c demo.environment=local -c demo.owner_email=$OwnerEmail" $Container `
    psql -U $User -d $Database -q -v ON_ERROR_STOP=1 -1 -f /tmp/demo-data.sql
if ($LASTEXITCODE -ne 0) { throw 'The script failed; your data is unchanged.' }

Write-Host 'Demo data created. Refresh the app and open "BrightReach Media (Demo)".' -ForegroundColor Green
