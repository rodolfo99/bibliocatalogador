$ErrorActionPreference = 'Stop'

function Show-Usage {
    Write-Host @'
Uso: compilar.bat [todo|servidor|clientes|MODULO]

Sin argumento, o con todo, compila el servidor y los nueve clientes.
  servidor   Compila Spring y copia el JAR ejecutable a releases/.
  clientes   Compila los nueve clientes Angular.
  MODULO     Compila un cliente: analisis, inventario, prestamos, consultas,
             administracion, adquisiciones, servicios, repositorio u opac.

Requisitos locales: JDK 21 y Maven para el servidor; Node.js 24 y npm
para los clientes. Las pruebas de integracion requieren PostgreSQL y se
ejecutan por separado con Maven verify. Use -h, --help o ayuda para ayuda.
'@
}

# Leer argumentos sin enlazar parametros: -h y --help llegan como destinos.
$target = 'todo'
if ($args.Count -gt 1) { Show-Usage; exit 2 }
if ($args.Count -eq 1) { $target = [string]$args[0] }
if ($target -cin @('-h', '--help', 'ayuda')) { Show-Usage; exit 0 }
$targets = @('todo', 'servidor', 'clientes', 'analisis', 'inventario', 'prestamos', 'consultas', 'administracion', 'adquisiciones', 'servicios', 'repositorio', 'opac')
if ($target -cnotin $targets) {
    [Console]::Error.WriteLine("Destino desconocido: $target")
    Show-Usage
    exit 2
}

function Find-NativeCommand([string]$Name, [string]$Requirement) {
    # Preferir los lanzadores CMD en Windows para Maven y npm.
    $command = Get-Command "$Name.cmd" -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $command) {
        $command = Get-Command $Name -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    }
    if (-not $command) { throw "No se encontro $Name. $Requirement" }
    return $command.Source
}

function Invoke-Checked([string]$Command, [string[]]$Arguments) {
    & $Command @Arguments
    $code = $LASTEXITCODE
    if ($code -ne 0) {
        [Console]::Error.WriteLine("Fallo la compilacion al ejecutar $Command (codigo $code).")
        exit $code
    }
}

try {
    # Comprobar todos los requisitos del destino antes de iniciar la compilacion.
    if ($target -eq 'todo' -or $target -eq 'servidor') {
        $null = Find-NativeCommand 'java' 'Instale JDK 21 y configure JAVA_HOME/PATH.'
        $null = Find-NativeCommand 'javac' 'Instale JDK 21; un entorno JRE no basta para compilar.'
        $maven = Find-NativeCommand 'mvn' 'Instale Maven y agregue su directorio bin a PATH.'
    }
    if ($target -ne 'servidor') {
        $null = Find-NativeCommand 'node' 'Instale Node.js 24 (incluye npm).'
        $npm = Find-NativeCommand 'npm' 'Instale Node.js 24 (incluye npm).'
    }

    Push-Location (Split-Path $PSScriptRoot -Parent)
    try {
        if ($target -eq 'todo' -or $target -eq 'servidor') {
            [xml]$pom = Get-Content -LiteralPath 'backend/pom.xml' -Raw
            $version = [string]$pom.project.version
            if ($version -notmatch '^[0-9A-Za-z][0-9A-Za-z._+-]*$') {
                throw 'No se pudo leer la version de backend/pom.xml.'
            }
            Write-Host "Compilando el servidor BiblioFrame $version..."
            Invoke-Checked $maven @('-B', '-ntp', '-f', 'backend/pom.xml', 'clean', 'package', '-DskipTests')
            $jar = "backend/server/target/server-$version.jar"
            if (-not (Test-Path -LiteralPath $jar -PathType Leaf) -or (Get-Item -LiteralPath $jar).Length -eq 0) {
                throw "Maven no produjo el JAR esperado: $jar"
            }
            $null = New-Item -ItemType Directory -Path 'releases' -Force
            Copy-Item -LiteralPath $jar -Destination "releases/biblioframe-server-$version.jar" -Force
            Write-Host "Servidor compilado: releases/biblioframe-server-$version.jar"
        }

        if ($target -ne 'servidor') {
            Push-Location 'frontend'
            try {
                Invoke-Checked $npm @('ci', '--no-audit', '--no-fund')
                if ($target -eq 'todo' -or $target -eq 'clientes') {
                    Invoke-Checked $npm @('run', 'build')
                } else {
                    Invoke-Checked $npm @('run', 'build:module', '--', $target)
                }
            } finally { Pop-Location }
            if ($target -eq 'todo' -or $target -eq 'clientes') {
                Write-Host 'Clientes compilados: frontend/dist/<modulo>/browser/'
            } else {
                Write-Host "Cliente compilado: frontend/dist/$target/browser/"
            }
        }
        Write-Host 'Compilacion terminada correctamente.'
    } finally { Pop-Location }
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 1
}
