param(
    [string]$Version = "",
    [switch]$SkipGradle
)

$ErrorActionPreference = "Stop"

$desktopRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$repoGradle = Join-Path $desktopRoot "gradlew.bat"
$buildGradle = Join-Path $desktopRoot "desktopApp\build.gradle.kts"
$setupCs = Join-Path $desktopRoot "installer\RaagaSetup.cs"
$manifestPath = Join-Path $desktopRoot "installer\app.manifest"
$iconPath = Join-Path $desktopRoot "desktopApp\packaging\icons\AppIcon.ico"
$distDir = Join-Path $desktopRoot "dist"
$workDir = Join-Path $desktopRoot "desktopApp\build\raaga-setup-work"

if ([string]::IsNullOrWhiteSpace($Version)) {
    $raw = Get-Content $buildGradle -Raw
    $m = [regex]::Match($raw, '(?:val\s+appVersion\b[\s\S]*?\?:\s*"([^"]+)"|version\s*=\s*"([^"]+)")')
    $Version = if ($m.Success) {
        if ($m.Groups[1].Success) { $m.Groups[1].Value } else { $m.Groups[2].Value }
    } else {
        "2.1.7"
    }
}

if (-not $env:JAVA_HOME) {
    $jdk = "C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot"
    if (Test-Path $jdk) { $env:JAVA_HOME = $jdk }
}

if (-not $SkipGradle) {
    Write-Host "Building Raaga Desktop distributable image..."
    Push-Location $desktopRoot
    try {
        & $repoGradle :desktopApp:createDistributable --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Gradle :desktopApp:createDistributable failed with exit $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
}

$appImageDir = Join-Path $desktopRoot "desktopApp\build\compose\binaries\main\app\Raaga"
if (-not (Test-Path (Join-Path $appImageDir "Raaga.exe"))) {
    throw "Raaga distributable image not found at $appImageDir"
}

$csc = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
$wpfDir = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\WPF"
if (-not (Test-Path $csc)) { throw "csc.exe not found at $csc" }
if (-not (Test-Path $wpfDir)) { throw "WPF reference directory not found at $wpfDir" }

if (Test-Path $workDir) { Remove-Item $workDir -Recurse -Force }
New-Item -ItemType Directory -Path $workDir -Force | Out-Null
New-Item -ItemType Directory -Path $distDir -Force | Out-Null

$assemblyInfoCs = Join-Path $workDir "AssemblyVersion.cs"
@"
using System.Reflection;
[assembly: AssemblyTitle("Raaga Desktop Setup")]
[assembly: AssemblyProduct("Raaga")]
[assembly: AssemblyCompany("Astrionix")]
[assembly: AssemblyVersion("$Version.0")]
[assembly: AssemblyFileVersion("$Version.0")]
[assembly: AssemblyInformationalVersion("$Version")]
"@ | Set-Content -Path $assemblyInfoCs -Encoding UTF8

$payloadZip = Join-Path $workDir "payload.zip"
Write-Host "Packing application image into payload.zip..."
Add-Type -AssemblyName System.IO.Compression.FileSystem
[System.IO.Compression.ZipFile]::CreateFromDirectory($appImageDir, $payloadZip, [System.IO.Compression.CompressionLevel]::Optimal, $false)

$wpfRefs = @(
    "/reference:$wpfDir\PresentationFramework.dll",
    "/reference:$wpfDir\PresentationCore.dll",
    "/reference:$wpfDir\WindowsBase.dll",
    "/reference:System.Xaml.dll",
    "/reference:System.IO.Compression.dll",
    "/reference:System.IO.Compression.FileSystem.dll"
)
$iconFlag = if (Test-Path $iconPath) { "/win32icon:$iconPath" } else { "" }

$uninstallerExe = Join-Path $workDir "Uninstall Raaga.exe"
Write-Host "Compiling Uninstall Raaga.exe..."
$uninstArgs = @("/nologo", "/target:winexe", "/platform:x64", "/optimize+", "/define:UNINSTALLER", "/out:$uninstallerExe", "/win32manifest:$manifestPath") +
    $(if ($iconFlag) { @($iconFlag) } else { @() }) +
    $wpfRefs + @($setupCs, $assemblyInfoCs)
& $csc @uninstArgs
if ($LASTEXITCODE -ne 0) { throw "Failed compiling Uninstall Raaga.exe ($LASTEXITCODE)" }

$setupExe = Join-Path $distDir "Raaga-Setup-$Version.exe"
Write-Host "Compiling $setupExe..."
$instArgs = @("/nologo", "/target:winexe", "/platform:x64", "/optimize+", "/out:$setupExe", "/win32manifest:$manifestPath",
    "/resource:$payloadZip,payload.zip", "/resource:$uninstallerExe,Uninstall Raaga.exe") +
    $(if ($iconFlag) { @($iconFlag) } else { @() }) +
    $wpfRefs + @($setupCs, $assemblyInfoCs)
& $csc @instArgs
if ($LASTEXITCODE -ne 0) { throw "Failed compiling $setupExe ($LASTEXITCODE)" }

Write-Host "Built custom installer: $setupExe ($([Math]::Round((Get-Item $setupExe).Length / 1MB, 2)) MB)"
