$portableDir = Join-Path $PSScriptRoot "desktopApp\build\windows-portable\Raaga"
$adoptiumJdk = "C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot"
if (Test-Path (Join-Path $adoptiumJdk "bin\java.exe")) {
    $env:JAVA_HOME = $adoptiumJdk
} elseif (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    $discovered = Get-ChildItem "C:\Program Files\Eclipse Adoptium\jdk-21*" -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if ($discovered -and (Test-Path (Join-Path $discovered.FullName "bin\java.exe"))) {
        $env:JAVA_HOME = $discovered.FullName
    } else {
        $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
    }
}
Start-Process -FilePath (Join-Path $portableDir "Raaga.bat") -WorkingDirectory $portableDir
