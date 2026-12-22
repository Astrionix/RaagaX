param(
    [switch]$SkipSetupExe
)

$ErrorActionPreference = "Stop"
$desktopRoot = $PSScriptRoot
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot"
$distDir = Join-Path $desktopRoot "dist"
New-Item -ItemType Directory -Path $distDir -Force | Out-Null

Push-Location $desktopRoot
try {
    & .\gradlew.bat :desktopApp:packageMsi :desktopApp:createDistributable --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle packaging failed ($LASTEXITCODE)" }

    $msiFiles = Get-ChildItem (Join-Path $desktopRoot "desktopApp\build\compose\binaries\main\msi\*.msi") -ErrorAction SilentlyContinue
    foreach ($f in $msiFiles) {
        Copy-Item $f.FullName (Join-Path $distDir $f.Name) -Force
    }

    if (-not $SkipSetupExe) {
        & (Join-Path $desktopRoot "scripts\build-raaga-setup.ps1") -SkipGradle
    }
} finally {
    Pop-Location
}
