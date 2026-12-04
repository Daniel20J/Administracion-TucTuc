param(
    [string]$ProjectName = 'tuctuc-phase0',
    [string]$OutputDirectory = 'backups'
)

$ErrorActionPreference = 'Stop'
$workspaceRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$backupDirectory = [IO.Path]::GetFullPath((Join-Path $workspaceRoot $OutputDirectory))
$workspacePrefix = $workspaceRoot.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
if (-not $backupDirectory.StartsWith($workspacePrefix, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'El destino de respaldo debe estar dentro del proyecto.'
}
New-Item -ItemType Directory -Path $backupDirectory -Force | Out-Null
$filename = 'tuctuc-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 8) + '.dump'
$containerPath = '/tmp/' + $filename
$destination = Join-Path $backupDirectory $filename

Push-Location $workspaceRoot
try {
    # La contraseña se lee dentro del contenedor; no se coloca en argumentos ni salida.
    & docker compose -p $ProjectName exec -T postgres sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom --file="$1"' sh $containerPath
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump no completó el respaldo.' }
    & docker compose -p $ProjectName cp "postgres:$containerPath" $destination
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo copiar el respaldo al destino.' }
    if ((Get-Item -LiteralPath $destination).Length -eq 0) { throw 'El respaldo generado está vacío.' }
    Write-Output $destination
} finally {
    Pop-Location
}
