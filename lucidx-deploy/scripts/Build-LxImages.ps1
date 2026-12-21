[CmdletBinding()]
param(
    [string] $Version,
    [string] $Registry = 'lucidx',
    [string] $Maven,
    [switch] $Plan
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'LxBuild.ps1')
$deployRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $deployRoot
$services = @('lucidx-auth', 'lucidx-system', 'lucidx-bff', 'lucidx-gateway')
$projectVersion = Get-LxProjectVersion -Root $repoRoot
if (-not $Version) { $Version = $projectVersion }
$executable = Resolve-LxMaven -Explicit $Maven

Push-Location $repoRoot
try {
    if (-not $Plan) {
        & $executable -B -ntp package
        if ($LASTEXITCODE -ne 0) { throw "Maven package failed with exit code $LASTEXITCODE" }
    }
    foreach ($service in $services) {
        $jar = "lucidx-services/$service/target/$service-$projectVersion.jar"
        $tag = "$Registry/$service`:$Version"
        if ($Plan) {
            Write-Output "$jar -> $tag"
            continue
        }
        if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) { throw "Jar not found: $jar" }
        & docker build --file (Join-Path $deployRoot 'docker/Dockerfile.service') `
            --build-arg "JAR_FILE=$jar" --tag $tag $repoRoot
        if ($LASTEXITCODE -ne 0) { throw "Docker build failed for $service" }
        Write-Host "Built $tag"
    }
}
finally { Pop-Location }
