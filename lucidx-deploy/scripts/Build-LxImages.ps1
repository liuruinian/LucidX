[CmdletBinding()]
param(
    [string] $Version = 'latest',
    [string] $Registry = 'lucidx',
    [string] $Maven = 'D:\apache-maven-3.9.16\bin\mvn.cmd',
    [switch] $SkipTests
)

$ErrorActionPreference = 'Stop'
$deployRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $deployRoot
$services = @('lucidx-auth', 'lucidx-system', 'lucidx-bff', 'lucidx-gateway')

Push-Location $repoRoot
try {
    $mavenArgs = @('-B', '-ntp')
    if ($SkipTests) { $mavenArgs += '-DskipTests' }
    $mavenArgs += 'package'
    & $Maven @mavenArgs
    if ($LASTEXITCODE -ne 0) { throw "Maven package failed with exit code $LASTEXITCODE" }

    foreach ($service in $services) {
        $jar = Join-Path $repoRoot "lucidx-services\$service\target\$service-0.1.0-SNAPSHOT.jar"
        if (-not (Test-Path $jar)) { throw "Jar not found: $jar" }
        $tag = "$Registry/$service`:$Version"
        & docker build --file (Join-Path $deployRoot 'docker\Dockerfile.service') `
            --build-arg "JAR_FILE=lucidx-services/$service/target/$service-0.1.0-SNAPSHOT.jar" `
            --tag $tag $repoRoot
        if ($LASTEXITCODE -ne 0) { throw "Docker build failed for $service" }
        Write-Host "Built $tag"
    }
}
finally { Pop-Location }
