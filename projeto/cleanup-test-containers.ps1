[CmdletBinding()]
param(
    [switch] $Remove
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$allowedImages = @(
    'pgvector/pgvector:0.8.2-pg18',
    'postgres:18'
)

& docker info --format '{{.ServerVersion}}' 1>$null 2>$null
if ($LASTEXITCODE -ne 0) {
    throw 'Docker indisponível. Inicie o Docker Desktop antes da inspeção.'
}

$containerLines = @(
    docker ps -a `
        --filter 'label=io.quarkus.devservice.launch-mode=TEST' `
        --filter 'label=org.testcontainers=true' `
        --format '{{.ID}}|{{.Image}}|{{.Status}}|{{.Names}}'
)
if ($LASTEXITCODE -ne 0) {
    throw "Falha ao consultar os contêineres Docker; código $LASTEXITCODE."
}

$candidates = @(
    $containerLines |
        ForEach-Object {
            $parts = $_ -split '\|', 4
            [pscustomobject]@{
                Id = $parts[0]
                Image = $parts[1]
                Status = $parts[2]
                Name = $parts[3]
            }
        } |
        Where-Object {
            $_.Status -like 'Exited*' -and $_.Image -in $allowedImages
        }
)

if ($candidates.Count -eq 0) {
    Write-Host 'Nenhum contêiner de teste parado elegível para limpeza.'
    exit 0
}

$candidates | Format-Table Id, Name, Image, Status -AutoSize

if (-not $Remove) {
    Write-Host 'Inspeção concluída. Execute novamente com -Remove para excluir somente os candidatos listados.'
    exit 0
}

$validatedIds = @(
    foreach ($candidate in $candidates) {
        $inspectionJson = docker inspect $candidate.Id
        if ($LASTEXITCODE -ne 0) {
            throw "Falha ao reinspecionar o contêiner $($candidate.Id). Nenhum contêiner foi removido."
        }

        $inspection = @($inspectionJson | ConvertFrom-Json)
        if (
            $inspection.Count -ne 1 -or
            $inspection[0].Id -notlike "$($candidate.Id)*" -or
            $inspection[0].Config.Image -notin $allowedImages -or
            $inspection[0].State.Status -ne 'exited' -or
            $inspection[0].Config.Labels.'io.quarkus.devservice.launch-mode' -ne 'TEST' -or
            $inspection[0].Config.Labels.'org.testcontainers' -ne 'true'
        ) {
            throw "O contêiner $($candidate.Id) mudou ou está fora do escopo. Nenhum contêiner foi removido."
        }

        $candidate.Id
    }
)

docker rm -v @validatedIds
if ($LASTEXITCODE -ne 0) {
    throw "docker rm falhou com código $LASTEXITCODE."
}

Write-Host "$($validatedIds.Count) contêiner(es) de teste removido(s)."
