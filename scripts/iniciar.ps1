param([string]$Modulo = 'todo')
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$modulos = @('analisis','inventario','prestamos','consultas','administracion','adquisiciones','servicios','repositorio','opac')
if ($args.Count -or ($Modulo -ne 'todo' -and $Modulo -notin $modulos)) {
    Write-Error 'Modulo desconocido. Use todo, analisis, inventario, prestamos, consultas, administracion, adquisiciones, servicios, repositorio u opac.'
    exit 2
}
docker compose version | Out-Null
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
if (-not (Test-Path -LiteralPath .env)) {
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    function New-Secret {
        $bytes = New-Object byte[] 32
        $rng.GetBytes($bytes)
        return [BitConverter]::ToString($bytes).Replace('-','').ToLowerInvariant()
    }
    $destino = Join-Path (Get-Location) '.env'
    $temporal = "$destino.$([Guid]::NewGuid().ToString('N'))"
    try {
        $lineas = @("DB_PASSWORD=$(New-Secret)",'ADMIN_USER=admin',"ADMIN_PASSWORD=$(New-Secret)",'DEMO_DATA=true','BASE_URI=http://localhost:8080/api/public/resources/','APP_TIMEZONE=America/Mexico_City')
        [IO.File]::WriteAllLines($temporal, $lineas, [Text.Encoding]::ASCII)
        try { [IO.File]::Move($temporal,$destino); Write-Host 'Cuenta inicial: admin. Consulte ADMIN_PASSWORD en .env.' }
        catch [IO.IOException] { if (-not [IO.File]::Exists($destino)) { throw } }
    } finally { $rng.Dispose(); if ([IO.File]::Exists($temporal)) { [IO.File]::Delete($temporal) } }
}
if (-not $env:COMPOSE_PARALLEL_LIMIT) { $env:COMPOSE_PARALLEL_LIMIT = '2' }
# Conservar la identidad de imagen en cache cuando solo cambian fechas de attestations.
# --build sigue aplicando los cambios reales de fuentes.
if (-not $env:BUILDX_NO_DEFAULT_ATTESTATIONS) { $env:BUILDX_NO_DEFAULT_ATTESTATIONS = '1' }
$servicios = @()
if ($Modulo -ne 'todo') { $servicios = @($Modulo.ToLowerInvariant()) }
Write-Host 'Comprobando PostgreSQL y Spring. Compose espera sus controles de salud.'
docker compose up -d --build --wait --wait-timeout 300 @servicios
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
for ($i = 0; $i -lt $modulos.Count; $i++) {
    if ($Modulo -eq 'todo' -or $Modulo -eq $modulos[$i]) { Write-Host "$($modulos[$i])  http://localhost:$(4201+$i)" }
}
